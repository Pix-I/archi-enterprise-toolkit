package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.InvalidRemoteException;
import org.eclipse.jgit.diff.RawText;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ProgressMonitor;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;

/**
 * Reads one file from a git repository over http(s), signing in with a username and
 * password (or personal access token). Uses the JGit library that comes with Archi.
 * <p>
 * The branch (or tag) is looked up on the server first, which also checks the sign-in;
 * then only its last commit is fetched (a shallow, bare clone of that one branch) into a
 * temporary folder, the file is read from it, and the folder is deleted. Nothing is checked
 * out, and the password is never kept.
 */
public final class GitFile {

    /** Files larger than this are not read. */
    static final int MAX_SIZE = 20 * 1024 * 1024;
    /** At most this many names are listed when the file is not found. */
    private static final int MAX_LISTED = 40;

    /** What to read: branch may be empty (the repository's default branch); password may be empty. */
    public record Request(String url, String branch, String path, String username, char[] password) {
    }

    /** The file read: text is null for a binary file. ref is the full branch or tag name. */
    public record Loaded(String url, String ref, String path, String commit, byte[] bytes, String text) {

        public String shortCommit() {
            return commit.substring(0, Math.min(8, commit.length()));
        }

        /** The branch or tag, without refs/heads/ or refs/tags/. */
        public String shortRef() {
            return Repository.shortenRefName(ref);
        }
    }

    /** A reading that went wrong, with a message meant for the user. */
    public static final class GitFileException extends Exception {
        private static final long serialVersionUID = 1L;
        private final boolean authentication;

        GitFileException(String message) {
            super(message);
            this.authentication = false;
        }

        GitFileException(String message, Throwable cause) {
            super(message, cause);
            this.authentication = cause != null && refusedSignIn(cause);
        }

        /**
         * Whether the server refused the sign-in (401: wrong, expired or changed password or
         * token, or none given), so asking for it again may help.
         */
        public boolean authentication() {
            return authentication;
        }
    }

    /** Whether JGit's error says the server refused (or wanted) the sign-in. */
    static boolean refusedSignIn(Throwable error) {
        StringBuilder all = new StringBuilder();
        for(Throwable cause = error; cause != null; cause = cause.getCause()) {
            all.append(' ').append(cause.getMessage());
        }
        String text = all.toString().toLowerCase(Locale.ROOT);
        return text.contains("not authorized") || text.contains("authentication is required") || text.contains(" 401")
                || text.contains("no credentialsprovider");
    }

    /** A file address copied from a git host's web page, split into repository, branch and path. */
    public record WebAddress(String url, String branch, String path) {
    }

    // GitHub, GitLab (/-/blob/), Gitea and Forgejo (/src/branch/)
    private static final Pattern WEB_BLOB = Pattern.compile("^(https?://[^?#]+?)/(?:-/)?(?:blob|src/branch)/([^/?#]+)/([^?#]+)$");
    // Azure DevOps: .../_git/repo?path=/folder/file.yaml&version=GBmain
    private static final Pattern AZURE = Pattern.compile("^(https?://[^?#]+/_git/[^/?#]+)\\?(.*)$");

    private GitFile() {
    }

    /**
     * If url is the address of a file as shown in a git host's web pages (GitHub, GitLab, Gitea
     * or Azure DevOps), the repository URL, branch and path it names; otherwise null.
     */
    public static WebAddress webAddress(String url) {
        String text = url == null ? "" : url.strip();
        Matcher blob = WEB_BLOB.matcher(text);
        if(blob.matches()) {
            return new WebAddress(blob.group(1), decode(blob.group(2)), decode(blob.group(3)));
        }
        Matcher azure = AZURE.matcher(text);
        if(azure.matches()) {
            String path = null;
            String branch = "";
            for(String pair : azure.group(2).split("&")) {
                int equals = pair.indexOf('=');
                String key = equals < 0 ? pair : pair.substring(0, equals);
                String value = equals < 0 ? "" : decode(pair.substring(equals + 1));
                if(key.equals("path")) {
                    path = value;
                }
                else if(key.equals("version") && (value.startsWith("GB") || value.startsWith("GT"))) {
                    branch = value.substring(2);
                }
            }
            if(path != null && !path.isBlank()) {
                return new WebAddress(azure.group(1), branch, path);
            }
        }
        return null;
    }

    private static String decode(String text) {
        return URLDecoder.decode(text.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    /** The path as git stores it: forward slashes, no leading or trailing slash. */
    static String normalPath(String path) {
        String normal = path == null ? "" : path.strip().replace('\\', '/');
        while(normal.startsWith("/") || normal.startsWith("./")) {
            normal = normal.substring(normal.startsWith("/") ? 1 : 2);
        }
        while(normal.endsWith("/")) {
            normal = normal.substring(0, normal.length() - 1);
        }
        return normal;
    }

    /**
     * Reads the file. progress receives what is being done; cancelled is asked now and then
     * (when it says yes, the reading stops with a GitFileException).
     */
    public static Loaded load(Request request, Consumer<String> progress, BooleanSupplier cancelled) throws GitFileException {
        String url = request.url() == null ? "" : request.url().strip();
        String path = normalPath(request.path());
        String branch = request.branch() == null ? "" : request.branch().strip();
        checkUrl(url);
        if(path.isEmpty()) {
            throw new GitFileException("Give the path of the file in the repository, e.g. catalog/catalog-info.yaml.");
        }
        CredentialsProvider credentials = credentials(request.username(), request.password());
        Path folder = null;
        try {
            progress.accept("Looking up " + (branch.isEmpty() ? "the default branch" : "\"" + branch + "\"") + " on " + url + " ...");
            Map<String, Ref> refs = Git.lsRemoteRepository().setRemote(url).setCredentialsProvider(credentials)
                    .setHeads(false).setTags(false).setTimeout(60).callAsMap();
            Ref ref = chooseRef(refs, branch);
            ObjectId id = ref.getPeeledObjectId() != null ? ref.getPeeledObjectId() : ref.getObjectId();
            ObjectId peeled = refs.containsKey(ref.getName() + "^{}") ? refs.get(ref.getName() + "^{}").getObjectId() : null;
            if(cancelled.getAsBoolean()) {
                throw new GitFileException("Cancelled.");
            }

            progress.accept("Fetching the last commit of " + Repository.shortenRefName(ref.getName()) + " ...");
            folder = Files.createTempDirectory("archi-git-");
            try(Git git = Git.cloneRepository().setURI(url).setDirectory(folder.toFile()).setBare(true).setNoCheckout(true)
                    .setCloneAllBranches(false).setBranchesToClone(List.of(ref.getName())).setBranch(ref.getName())
                    .setDepth(1).setCredentialsProvider(credentials).setTimeout(60)
                    .setProgressMonitor(new Monitor(progress, cancelled)).call()) {
                Repository repository = git.getRepository();
                ObjectId start = peeled != null ? peeled : id;
                if(start == null || !repository.getObjectDatabase().has(start)) {
                    start = repository.resolve(ref.getName());
                }
                if(start == null) {
                    throw new GitFileException("The server sent no commit for " + Repository.shortenRefName(ref.getName()) + ".");
                }
                try(RevWalk walk = new RevWalk(repository)) {
                    RevCommit commit = walk.parseCommit(start);
                    return read(repository, url, ref.getName(), path, commit);
                }
            }
        }
        catch(GitFileException ex) {
            throw ex;
        }
        catch(Exception ex) {
            if(cancelled.getAsBoolean()) {
                throw new GitFileException("Cancelled.", ex);
            }
            throw new GitFileException(explain(url, ex), ex);
        }
        finally {
            if(credentials instanceof UsernamePasswordCredentialsProvider provider) {
                provider.clear();
            }
            delete(folder);
        }
    }

    /** The files of a folder on a branch, and the commit they were read from. */
    public record Folder(String url, String ref, String commit, Map<String, byte[]> files) {
    }

    /**
     * The id of the last commit of the branch (or tag) on the server, without fetching
     * anything: what tells whether something changed since the last download.
     */
    public static String head(String url, String branch, String username, char[] password) throws GitFileException {
        String address = url == null ? "" : url.strip();
        checkUrl(address);
        CredentialsProvider credentials = credentials(username, password);
        try {
            Map<String, Ref> refs = Git.lsRemoteRepository().setRemote(address).setCredentialsProvider(credentials)
                    .setHeads(false).setTags(false).setTimeout(60).callAsMap();
            Ref ref = chooseRef(refs, branch == null ? "" : branch.strip());
            Ref peeled = refs.get(ref.getName() + "^{}");
            ObjectId id = peeled != null ? peeled.getObjectId() : ref.getPeeledObjectId() != null ? ref.getPeeledObjectId() : ref.getObjectId();
            return id == null ? "" : id.getName();
        }
        catch(GitFileException ex) {
            throw ex;
        }
        catch(Exception ex) {
            throw new GitFileException(explain(address, ex), ex);
        }
        finally {
            if(credentials instanceof UsernamePasswordCredentialsProvider provider) {
                provider.clear();
            }
        }
    }

    /**
     * Reads every file of a folder (and its sub-folders) on the branch, by path relative to the
     * folder (with /); an empty folder means the whole repository. Only the branch's last commit
     * is fetched, into a temporary folder that is then deleted. A folder missing on the branch
     * gives no files. Files larger than {@value #MAX_SIZE} bytes fail the reading.
     */
    public static Folder loadFolder(String url, String branch, String folder, String username, char[] password,
            Consumer<String> progress, BooleanSupplier cancelled) throws GitFileException {
        return loadFolder(url, branch, folder, username, password, progress, cancelled, true);
    }

    /** As above; checkAddress false allows a local repository (tests). */
    static Folder loadFolder(String url, String branch, String folder, String username, char[] password,
            Consumer<String> progress, BooleanSupplier cancelled, boolean checkAddress) throws GitFileException {
        return loadFolder(url, branch, folder, path -> true, username, password, progress, cancelled, checkAddress);
    }

    /** As above, reading only the files whose path (relative to the folder) is wanted. */
    static Folder loadFolder(String url, String branch, String folder, Predicate<String> wantedFile, String username, char[] password,
            Consumer<String> progress, BooleanSupplier cancelled, boolean checkAddress) throws GitFileException {
        String address = url == null ? "" : url.strip();
        String base = normalPath(folder == null ? "" : folder);
        String wanted = branch == null ? "" : branch.strip();
        if(checkAddress) {
            checkUrl(address);
        }
        CredentialsProvider credentials = credentials(username, password);
        Path temp = null;
        try {
            progress.accept("Looking up " + (wanted.isEmpty() ? "the default branch" : "\"" + wanted + "\"") + " on " + address + " ...");
            Map<String, Ref> refs = Git.lsRemoteRepository().setRemote(address).setCredentialsProvider(credentials)
                    .setHeads(false).setTags(false).setTimeout(60).callAsMap();
            Ref ref = chooseRef(refs, wanted);
            if(cancelled.getAsBoolean()) {
                throw new GitFileException("Cancelled.");
            }
            progress.accept("Fetching the last commit of " + Repository.shortenRefName(ref.getName()) + " ...");
            temp = Files.createTempDirectory("archi-git-");
            try(Git git = Git.cloneRepository().setURI(address).setDirectory(temp.toFile()).setBare(true).setNoCheckout(true)
                    .setCloneAllBranches(false).setBranchesToClone(List.of(ref.getName())).setBranch(ref.getName())
                    .setDepth(1).setCredentialsProvider(credentials).setTimeout(60)
                    .setProgressMonitor(new Monitor(progress, cancelled)).call()) {
                Repository repository = git.getRepository();
                ObjectId start = repository.resolve(ref.getName());
                if(start == null) {
                    throw new GitFileException("The server sent no commit for " + Repository.shortenRefName(ref.getName()) + ".");
                }
                try(RevWalk walk = new RevWalk(repository)) {
                    RevCommit commit = walk.parseCommit(start);
                    Map<String, byte[]> files = new java.util.LinkedHashMap<>();
                    ObjectId root = commit.getTree();
                    if(!base.isEmpty()) {
                        try(TreeWalk find = TreeWalk.forPath(repository, base, commit.getTree())) {
                            root = find == null || find.getFileMode(0) != FileMode.TREE ? null : find.getObjectId(0);
                        }
                    }
                    if(root != null) {
                        try(TreeWalk tree = new TreeWalk(repository)) {
                            tree.addTree(root);
                            tree.setRecursive(true);
                            while(tree.next()) {
                                if(tree.getFileMode(0) == FileMode.GITLINK || !wantedFile.test(tree.getPathString())) {
                                    continue;
                                }
                                ObjectLoader loader = repository.open(tree.getObjectId(0));
                                if(loader.getSize() > MAX_SIZE) {
                                    throw new GitFileException("\"" + (base.isEmpty() ? "" : base + "/") + tree.getPathString() + "\" is more than "
                                            + MAX_SIZE / (1024 * 1024) + " MB.");
                                }
                                files.put(tree.getPathString(), loader.getBytes());
                            }
                        }
                    }
                    return new Folder(address, ref.getName(), commit.getName(), files);
                }
            }
        }
        catch(GitFileException ex) {
            throw ex;
        }
        catch(Exception ex) {
            if(cancelled.getAsBoolean()) {
                throw new GitFileException("Cancelled.", ex);
            }
            throw new GitFileException(explain(address, ex), ex);
        }
        finally {
            if(credentials instanceof UsernamePasswordCredentialsProvider provider) {
                provider.clear();
            }
            delete(temp);
        }
    }

    /** Files to commit on a new branch: paths (with /) to their bytes. */
    public record Push(String url, String baseBranch, String branch, Map<String, byte[]> files, String message,
            String author, String email, String username, char[] password) {
    }

    /**
     * Creates the branch from the base branch (the repository's default one when empty) with
     * the files added in one commit, and pushes it. Only the base branch's last commit is
     * fetched, into a temporary folder that is then deleted; the password is never kept.
     * Returns the commit id. Fails when the branch already exists on the server.
     */
    public static String push(Push push, Consumer<String> progress, BooleanSupplier cancelled) throws GitFileException {
        return push(push, progress, cancelled, true);
    }

    /** Why the server refused a pushed branch, in words; protected branches (hooks, rules) said plainly. */
    static String refusedPush(String branch, String status, String message) {
        String detail = message == null ? "" : message.strip();
        String lower = detail.toLowerCase(java.util.Locale.ROOT);
        if(lower.contains("protected") || lower.contains("hook declined") || lower.contains("permission") || lower.contains("not allowed")
                || lower.contains("rule")) {
            return "The server does not let you push the branch \"" + branch + "\": it is protected, or your account may not create "
                    + "or change branches there" + (detail.isEmpty() ? "" : " (" + detail + ")") + ". Ask the repository's owners which "
                    + "branches you may push.";
        }
        return "The server refused the branch \"" + branch + "\": " + status + (detail.isEmpty() ? "" : " (" + detail + ")") + ".";
    }

    /** As {@link #push(Push, Consumer, BooleanSupplier)}; checkAddress false allows a local repository (tests). */
    static String push(Push push, Consumer<String> progress, BooleanSupplier cancelled, boolean checkAddress) throws GitFileException {
        String url = push.url() == null ? "" : push.url().strip();
        if(checkAddress) {
            checkUrl(url);
        }
        CredentialsProvider credentials = credentials(push.username(), push.password());
        Path folder = null;
        try {
            progress.accept("Looking up the branches of " + url + " ...");
            Map<String, Ref> refs = Git.lsRemoteRepository().setRemote(url).setCredentialsProvider(credentials)
                    .setHeads(false).setTags(false).setTimeout(60).callAsMap();
            if(refs.containsKey(Constants.R_HEADS + push.branch())) {
                throw new GitFileException("The branch \"" + push.branch() + "\" already exists on " + url + ".");
            }
            Ref base = chooseRef(refs, push.baseBranch() == null ? "" : push.baseBranch().strip());
            if(cancelled.getAsBoolean()) {
                throw new GitFileException("Cancelled.");
            }
            progress.accept("Fetching the last commit of " + Repository.shortenRefName(base.getName()) + " ...");
            folder = Files.createTempDirectory("archi-git-push-");
            try(Git git = Git.cloneRepository().setURI(url).setDirectory(folder.toFile())
                    .setCloneAllBranches(false).setBranchesToClone(List.of(base.getName())).setBranch(base.getName())
                    .setDepth(1).setCredentialsProvider(credentials).setTimeout(60)
                    .setProgressMonitor(new Monitor(progress, cancelled)).call()) {
                git.checkout().setCreateBranch(true).setName(push.branch()).call();
                for(Map.Entry<String, byte[]> file : push.files().entrySet()) {
                    String path = normalPath(file.getKey());
                    Path target = folder.resolve(path).normalize();
                    if(!target.startsWith(folder)) {
                        throw new GitFileException("\"" + file.getKey() + "\" is outside the repository.");
                    }
                    Files.createDirectories(target.getParent());
                    Files.write(target, file.getValue());
                    git.add().addFilepattern(path).call();
                }
                String author = push.author() == null || push.author().isBlank() ? "Archi" : push.author().strip();
                RevCommit commit = git.commit().setMessage(push.message()).setAuthor(author, push.email() == null ? "" : push.email().strip())
                        .setCommitter(author, push.email() == null ? "" : push.email().strip()).call();
                if(cancelled.getAsBoolean()) {
                    throw new GitFileException("Cancelled.");
                }
                progress.accept("Pushing " + push.branch() + " ...");
                String spec = Constants.R_HEADS + push.branch();
                for(var result : git.push().setRemote("origin").setRefSpecs(new org.eclipse.jgit.transport.RefSpec(spec + ":" + spec))
                        .setCredentialsProvider(credentials).setTimeout(60).call()) {
                    var update = result.getRemoteUpdate(spec);
                    if(update != null && update.getStatus() != org.eclipse.jgit.transport.RemoteRefUpdate.Status.OK
                            && update.getStatus() != org.eclipse.jgit.transport.RemoteRefUpdate.Status.UP_TO_DATE) {
                        throw new GitFileException(refusedPush(push.branch(), update.getStatus().toString(), update.getMessage()));
                    }
                }
                return commit.getName();
            }
        }
        catch(GitFileException ex) {
            throw ex;
        }
        catch(Exception ex) {
            if(cancelled.getAsBoolean()) {
                throw new GitFileException("Cancelled.", ex);
            }
            throw new GitFileException(explain(url, ex), ex);
        }
        finally {
            if(credentials instanceof UsernamePasswordCredentialsProvider provider) {
                provider.clear();
            }
            delete(folder);
        }
    }

    /** A commit on a branch that may exist already (it is created when missing). */
    public record Update(String url, String branch, String message, String author, String username, char[] password) {
    }

    /** Reads a file of the branch as it is now (null when missing). */
    @FunctionalInterface
    public interface Current {
        byte[] read(String path) throws IOException;
    }

    /** The files to write (paths with / to their bytes), from what the branch holds now. */
    @FunctionalInterface
    public interface Change {
        Map<String, byte[]> files(Current current) throws GitFileException, IOException;
    }

    /**
     * Commits the change's files on top of the branch and pushes it, never overwriting what others
     * pushed: when the branch moved meanwhile, it is fetched again and change is asked again. A
     * missing branch is created with these files alone. Nothing is pushed when the files are
     * already so. checkAddress false allows a local repository (tests).
     */
    static void update(Update update, Change change, Consumer<String> progress, BooleanSupplier cancelled, boolean checkAddress)
            throws GitFileException {
        String url = update.url() == null ? "" : update.url().strip();
        if(checkAddress) {
            checkUrl(url);
        }
        CredentialsProvider credentials = credentials(update.username(), update.password());
        try {
            for(int attempt = 1; !updateOnce(url, update, change, credentials, progress, cancelled); attempt++) {
                if(attempt == 3) {
                    throw new GitFileException("Others keep pushing to the branch \"" + update.branch() + "\" of " + url + ". Try again.");
                }
            }
        }
        catch(GitFileException ex) {
            throw ex;
        }
        catch(Exception ex) {
            if(cancelled.getAsBoolean()) {
                throw new GitFileException("Cancelled.", ex);
            }
            throw new GitFileException(explain(url, ex), ex);
        }
        finally {
            if(credentials instanceof UsernamePasswordCredentialsProvider provider) {
                provider.clear();
            }
        }
    }

    /** One try of {@link #update}: false when the branch moved between the fetch and the push. */
    private static boolean updateOnce(String url, Update update, Change change, CredentialsProvider credentials, Consumer<String> progress,
            BooleanSupplier cancelled) throws Exception {
        String ref = Constants.R_HEADS + update.branch();
        progress.accept("Looking up \"" + update.branch() + "\" on " + url + " ...");
        boolean exists = Git.lsRemoteRepository().setRemote(url).setCredentialsProvider(credentials)
                .setHeads(true).setTags(false).setTimeout(60).callAsMap().containsKey(ref);
        if(cancelled.getAsBoolean()) {
            throw new GitFileException("Cancelled.");
        }
        Path folder = Files.createTempDirectory("archi-git-update-");
        try(Git git = exists
                ? Git.cloneRepository().setURI(url).setDirectory(folder.toFile()).setCloneAllBranches(false).setBranchesToClone(List.of(ref))
                        .setBranch(ref).setDepth(1).setCredentialsProvider(credentials).setTimeout(60)
                        .setProgressMonitor(new Monitor(progress, cancelled)).call()
                : Git.init().setDirectory(folder.toFile()).setInitialBranch(update.branch()).call()) {
            if(!exists) {
                git.remoteAdd().setName("origin").setUri(new org.eclipse.jgit.transport.URIish(url)).call();
            }
            Map<String, byte[]> files = change.files(path -> {
                Path file = inside(folder, path);
                return Files.isRegularFile(file) ? Files.readAllBytes(file) : null;
            });
            for(Map.Entry<String, byte[]> file : files.entrySet()) {
                Path target = inside(folder, file.getKey());
                Files.createDirectories(target.getParent());
                Files.write(target, file.getValue());
                git.add().addFilepattern(normalPath(file.getKey())).call();
            }
            if(git.status().call().isClean()) {
                return true;
            }
            String author = update.author() == null || update.author().isBlank() ? "Archi" : update.author().strip();
            git.commit().setMessage(update.message()).setAuthor(author, "").setCommitter(author, "").setSign(Boolean.FALSE).call();
            if(cancelled.getAsBoolean()) {
                throw new GitFileException("Cancelled.");
            }
            progress.accept("Pushing " + update.branch() + " ...");
            for(var result : git.push().setRemote("origin").setRefSpecs(new org.eclipse.jgit.transport.RefSpec(ref + ":" + ref))
                    .setCredentialsProvider(credentials).setTimeout(60).call()) {
                var pushed = result.getRemoteUpdate(ref);
                if(pushed == null) {
                    continue;
                }
                switch(pushed.getStatus()) {
                    case OK, UP_TO_DATE -> { }
                    case REJECTED_NONFASTFORWARD, REJECTED_REMOTE_CHANGED -> {
                        return false;
                    }
                    default -> throw new GitFileException(refusedPush(update.branch(), pushed.getStatus().toString(), pushed.getMessage()));
                }
            }
            return true;
        }
        finally {
            delete(folder);
        }
    }

    /** The path in the working folder; one that leads out of it, or into .git, is refused. */
    private static Path inside(Path folder, String path) throws IOException {
        Path target = folder.resolve(normalPath(path)).normalize();
        if(!target.startsWith(folder) || target.equals(folder) || target.startsWith(folder.resolve(".git"))) {
            throw new IOException("\"" + path + "\" is outside the repository.");
        }
        return target;
    }

    /** The short names of the server's branches starting with the prefix, sorted. */
    public static List<String> branches(String url, String prefix, String username, char[] password) throws GitFileException {
        String address = url == null ? "" : url.strip();
        checkUrl(address);
        CredentialsProvider credentials = credentials(username, password);
        try {
            List<String> result = new ArrayList<>();
            for(Ref ref : Git.lsRemoteRepository().setRemote(address).setCredentialsProvider(credentials)
                    .setHeads(true).setTags(false).setTimeout(60).call()) {
                String name = Repository.shortenRefName(ref.getName());
                if(ref.getName().startsWith(Constants.R_HEADS) && name.startsWith(prefix == null ? "" : prefix)) {
                    result.add(name);
                }
            }
            result.sort(Comparator.naturalOrder());
            return result;
        }
        catch(Exception ex) {
            throw new GitFileException(explain(address, ex), ex);
        }
        finally {
            if(credentials instanceof UsernamePasswordCredentialsProvider provider) {
                provider.clear();
            }
        }
    }

    private static void checkUrl(String url) throws GitFileException {
        if(url.isEmpty()) {
            throw new GitFileException("Give the repository's URL, e.g. https://github.com/my-org/my-repo.git.");
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if(lower.startsWith("git@") || lower.startsWith("ssh://") || lower.startsWith("git://")) {
            throw new GitFileException("\"" + url + "\" is an SSH or git:// address. Use the repository's https:// address "
                    + "(the one for cloning over HTTPS), which signs in with a username and password.");
        }
        if(!lower.startsWith("https://") && !lower.startsWith("http://")) {
            throw new GitFileException("\"" + url + "\" is not an http(s) address. Use the repository's https:// address, "
                    + "e.g. https://github.com/my-org/my-repo.git.");
        }
        try {
            URI uri = URI.create(url);
            if(uri.getHost() == null) {
                throw new GitFileException("\"" + url + "\" has no host name.");
            }
            if(uri.getUserInfo() != null && uri.getUserInfo().contains(":")) {
                throw new GitFileException("Leave the password out of the URL: type it in the Password field.");
            }
        }
        catch(IllegalArgumentException ex) {
            throw new GitFileException("\"" + url + "\" is not a valid address: " + ex.getMessage());
        }
    }

    /** Anonymous when both are empty; a token alone is sent with a stand-in username (hosts ignore it). */
    private static CredentialsProvider credentials(String username, char[] password) {
        String user = username == null ? "" : username.strip();
        boolean hasPassword = password != null && password.length > 0;
        if(user.isEmpty() && !hasPassword) {
            return null;
        }
        return new UsernamePasswordCredentialsProvider(user.isEmpty() ? "token" : user,
                hasPassword ? Arrays.copyOf(password, password.length) : new char[0]);
    }

    /** The branch or tag asked for (by short or full name), or the one the repository's HEAD points to. */
    private static Ref chooseRef(Map<String, Ref> refs, String branch) throws GitFileException {
        if(branch.isEmpty()) {
            Ref head = refs.get(Constants.HEAD);
            if(head != null && head.isSymbolic()) {
                Ref target = refs.get(head.getTarget().getName());
                return target != null ? target : head.getTarget();
            }
            if(head != null && head.getObjectId() != null) {
                for(String name : List.of("refs/heads/main", "refs/heads/master")) {
                    Ref candidate = refs.get(name);
                    if(candidate != null && head.getObjectId().equals(candidate.getObjectId())) {
                        return candidate;
                    }
                }
                for(Ref candidate : refs.values()) {
                    if(candidate.getName().startsWith(Constants.R_HEADS) && head.getObjectId().equals(candidate.getObjectId())) {
                        return candidate;
                    }
                }
            }
            for(String name : List.of("refs/heads/main", "refs/heads/master")) {
                if(refs.containsKey(name)) {
                    return refs.get(name);
                }
            }
            throw new GitFileException("The repository has no default branch (it may be empty). Type a branch name.");
        }
        for(String name : List.of(branch, Constants.R_HEADS + branch, Constants.R_TAGS + branch)) {
            Ref ref = refs.get(name);
            if(ref != null && (name.startsWith(Constants.R_HEADS) || name.startsWith(Constants.R_TAGS))) {
                return ref;
            }
        }
        List<String> branches = refs.keySet().stream().filter(name -> name.startsWith(Constants.R_HEADS))
                .map(Repository::shortenRefName).sorted().limit(MAX_LISTED).toList();
        throw new GitFileException("No branch or tag \"" + branch + "\" in the repository."
                + (branches.isEmpty() ? "" : " Its branches: " + String.join(", ", branches) + "."));
    }

    private static Loaded read(Repository repository, String url, String ref, String path, RevCommit commit)
            throws IOException, GitFileException {
        RevTree tree = commit.getTree();
        try(TreeWalk walk = TreeWalk.forPath(repository, path, tree)) {
            if(walk == null) {
                throw new GitFileException(notFound(repository, tree, path, ref));
            }
            FileMode mode = walk.getFileMode(0);
            if(mode == FileMode.TREE) {
                List<String> names = entries(repository, tree, path);
                throw new GitFileException("\"" + path + "\" is a folder, not a file."
                        + (names.isEmpty() ? "" : " It holds: " + String.join(", ", names) + "."));
            }
            if(mode == FileMode.GITLINK) {
                throw new GitFileException("\"" + path + "\" is a submodule (another repository), not a file.");
            }
            ObjectLoader loader = repository.open(walk.getObjectId(0));
            if(loader.getSize() > MAX_SIZE) {
                throw new GitFileException("\"" + path + "\" is " + loader.getSize() / (1024 * 1024) + " MB, more than the "
                        + MAX_SIZE / (1024 * 1024) + " MB that can be shown.");
            }
            byte[] bytes = loader.getBytes();
            String text = RawText.isBinary(bytes) ? null : text(bytes);
            return new Loaded(url, ref, path, commit.getName(), bytes, text);
        }
    }

    /** UTF-8 text, without a byte order mark. */
    private static String text(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        return text.startsWith("﻿") ? text.substring(1) : text;
    }

    /** Says the file is missing, naming what its folder (or the closest existing folder) does hold. */
    private static String notFound(Repository repository, RevTree tree, String path, String ref) throws IOException {
        String message = "No file \"" + path + "\" on " + Repository.shortenRefName(ref) + ".";
        String folder = path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
        while(true) {
            boolean exists = folder.isEmpty();
            if(!exists) {
                try(TreeWalk walk = TreeWalk.forPath(repository, folder, tree)) {
                    exists = walk != null && walk.getFileMode(0) == FileMode.TREE;
                }
            }
            if(exists) {
                List<String> names = entries(repository, tree, folder);
                return message + (names.isEmpty() ? "" : " " + (folder.isEmpty() ? "The repository's top folder" : "\"" + folder + "\"")
                        + " holds: " + String.join(", ", names) + ".");
            }
            folder = folder.contains("/") ? folder.substring(0, folder.lastIndexOf('/')) : "";
        }
    }

    /** The names in a folder of the tree (sub-folders end with /), at most MAX_LISTED. */
    private static List<String> entries(Repository repository, RevTree tree, String folder) throws IOException {
        List<String> names = new ArrayList<>();
        try(TreeWalk walk = new TreeWalk(repository)) {
            if(folder.isEmpty()) {
                walk.addTree(tree);
            }
            else {
                try(TreeWalk find = TreeWalk.forPath(repository, folder, tree)) {
                    if(find == null) {
                        return names;
                    }
                    walk.addTree(find.getObjectId(0));
                }
            }
            walk.setRecursive(false);
            while(walk.next()) {
                if(names.size() == MAX_LISTED) {
                    names.add("...");
                    break;
                }
                names.add(walk.getNameString() + (walk.isSubtree() ? "/" : ""));
            }
        }
        names.sort(Comparator.comparing(name -> name.equals("...") ? "￿" : name.toLowerCase(Locale.ROOT)));
        return names;
    }

    /** A message for the user, from what JGit reported. */
    static String explain(String url, Throwable error) {
        StringBuilder all = new StringBuilder();
        boolean unknownHost = false;
        for(Throwable cause = error; cause != null; cause = cause.getCause()) {
            all.append(' ').append(cause.getMessage());
            unknownHost |= cause instanceof UnknownHostException;
        }
        String text = all.toString().toLowerCase(Locale.ROOT);
        String first = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
        if(unknownHost || text.contains("unknownhost")) {
            return "Could not reach the server of " + url + ": unknown host. Check the URL and the network (VPN, proxy).";
        }
        if(refusedSignIn(error)) {
            return "The server refused the sign-in for " + url + ". Check the username and password. GitHub, GitLab, "
                    + "Bitbucket and Azure DevOps want a personal access token (or app password) in place of the password.";
        }
        if(text.contains(" 403") || text.contains("forbidden")) {
            return "The server refused access to " + url + " (403): this user may not read the repository, or the token lacks "
                    + "the right to read code.";
        }
        if(text.contains("not permitted")) {
            return "The server does not let this user push to " + url + " (" + first + ").";
        }
        if(error instanceof InvalidRemoteException || text.contains("not found") || text.contains(" 404")
                || text.contains("not a git repository")) {
            return "No git repository at " + url + ". Use the address for cloning over HTTPS (it often ends in .git). "
                    + "Some hosts answer \"not found\" when the sign-in is missing.";
        }
        if(text.contains("pkix") || text.contains("certificat")) {
            return "Could not trust the certificate of " + url + " (" + first + "). The company's certificate may need to be "
                    + "added to the Java used by Archi.";
        }
        if(text.contains("timed out") || text.contains("timeout")) {
            return "The server of " + url + " did not answer in time (" + first + ").";
        }
        return "Could not read from " + url + ": " + first;
    }

    private static void delete(Path folder) {
        if(folder == null) {
            return;
        }
        try(Stream<Path> paths = Files.walk(folder)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        }
        catch(IOException ex) {
            // a temporary folder left behind is harmless
        }
    }

    /** Passes JGit's progress on and lets it see a cancel. */
    private static final class Monitor implements ProgressMonitor {
        private final Consumer<String> progress;
        private final BooleanSupplier cancelled;
        private String task = "";
        private int total;
        private int done;
        private int shown = -1;

        Monitor(Consumer<String> progress, BooleanSupplier cancelled) {
            this.progress = progress;
            this.cancelled = cancelled;
        }

        @Override
        public void start(int totalTasks) {
        }

        @Override
        public void beginTask(String title, int totalWork) {
            task = title;
            total = totalWork;
            done = 0;
            shown = -1;
            progress.accept(title + " ...");
        }

        @Override
        public void update(int completed) {
            done += completed;
            if(total > 0) {
                int percent = (int)(100L * done / total);
                if(percent / 10 != shown / 10) {
                    shown = percent;
                    progress.accept(task + " " + percent + "% ...");
                }
            }
        }

        @Override
        public void endTask() {
        }

        @Override
        public boolean isCancelled() {
            return cancelled.getAsBoolean();
        }

        @Override
        public void showDuration(boolean enabled) {
        }
    }
}
