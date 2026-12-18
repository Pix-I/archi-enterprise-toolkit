package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.pixlabs.archi.enterprisetoolkit.connectors.GitFile.GitFileException;
import com.pixlabs.archi.enterprisetoolkit.model.RepositoryModel;

/**
 * Quick import: reads the model files of a git repository from its link, with the git sign-in
 * Archi keeps for its host ({@link GitSignIn}; asked when there is none, unless the repository is
 * open to everyone).
 */
final class QuickImport {

    /**
     * A link as pasted: the repository, and what follows tree/ or blob/ in a web page's address
     * (a branch, perhaps with a path), "" when there is none.
     */
    record Link(String url, String rest) {
    }

    /** A branch ("" for the default one) and a path in it ("" for all of it). */
    record Place(String branch, String path) {
    }

    // GitHub, GitLab (/-/tree/), Gitea and Forgejo (/src/branch/)
    private static final Pattern WEB = Pattern.compile("^(https?://.+?)/(?:-/)?(?:tree|blob|src/branch)/(.+)$");
    private static final Pattern AZURE = Pattern.compile("^(https?://[^?#]+/_git/[^/?#]+)/?\\?(.*)$");

    private QuickImport() {
    }

    /** The repository and place a link names: an address for cloning, or a web page of the repository. */
    static Link link(String text) {
        String link = text == null ? "" : text.strip();
        Matcher azure = AZURE.matcher(link);
        if(azure.matches()) { // .../_git/repo?path=/folder&version=GBmain
            String branch = "";
            for(String pair : azure.group(2).split("[&#]")) {
                if(pair.startsWith("version=GB") || pair.startsWith("version=GT")) {
                    branch = decode(pair.substring("version=GB".length()));
                }
            }
            return new Link(azure.group(1), branch);
        }
        link = link.replaceFirst("[?#].*$", "").replaceFirst("/+$", "");
        Matcher web = WEB.matcher(link);
        return web.matches() ? new Link(web.group(1), decode(web.group(2))) : new Link(link, "");
    }

    private static String decode(String text) {
        return URLDecoder.decode(text.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    /** Splits "feature/orders/model" into the branch, the longest one the repository has, and the path. */
    static Place place(String rest, List<String> branches) {
        for(String branch = rest; !branch.isEmpty(); branch = branch.contains("/") ? branch.substring(0, branch.lastIndexOf('/')) : "") {
            if(branches.contains(branch)) {
                return new Place(branch, rest.substring(Math.min(rest.length(), branch.length() + 1)));
            }
        }
        // a tag, or a branch that isn't there: reading it says so
        int slash = rest.indexOf('/');
        return slash < 0 ? new Place(rest, "") : new Place(rest.substring(0, slash), rest.substring(slash + 1));
    }

    /** The model files read, and the Archi file the link named (or null). */
    record Files(GitFile.Folder folder, String archiFile) {
    }

    /** Reads the model files of the repository; branch, when typed, wins over the link's. */
    static Files read(String text, String typedBranch, Consumer<String> progress, BooleanSupplier cancelled)
            throws GitFileException, GitSignIn.Cancelled {
        Link link = link(text);
        String typed = typedBranch == null ? "" : typedBranch.strip();
        return GitSignIn.run(link.url(), "Quick import reads the views of this repository.", true, (username, password) -> {
            Place place = new Place("", "");
            if(link.rest().contains("/")) {
                progress.accept("Looking up the branches of " + link.url() + " ...");
                place = place(link.rest(), GitFile.branches(link.url(), "", username, password));
            }
            else if(!link.rest().isEmpty()) {
                place = new Place(link.rest(), "");
            }
            GitFile.Folder folder = GitFile.loadFolder(link.url(), typed.isEmpty() ? place.branch() : typed, "", RepositoryModel::wanted,
                    username, password, progress, cancelled, true);
            return new Files(folder, folder.files().containsKey(place.path()) && RepositoryModel.archiFiles(folder.files()).contains(place.path())
                    ? place.path() : null);
        });
    }
}
