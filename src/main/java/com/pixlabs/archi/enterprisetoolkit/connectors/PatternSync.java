package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.PlatformUI;
import org.osgi.framework.FrameworkUtil;
import org.w3c.dom.Element;

import com.pixlabs.archi.enterprisetoolkit.Features;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules;
import com.pixlabs.archi.enterprisetoolkit.model.PatternFiles;
import com.pixlabs.archi.enterprisetoolkit.model.PatternRequests;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns;

/**
 * Sync patterns: downloads the patterns published on the release branch of the repository of
 * config/connectors/patterns-repository.json (what the build writes into target/patterns-release:
 * patterns.xml, patterns.archimate, rules.json, release.json), keeps them in Archi's settings
 * ({@link PatternFiles}) and makes the plugin use them at once. Runs in the background: when
 * Archi starts (checkAtStartup), and from the toolbar button or the Archi Pattern Toolbox menu.
 * Nothing is downloaded when the branch has not changed since the last sync. The git sign-in is
 * asked once and kept in Archi's secure storage ({@link GitSignIn}), and asked again when the
 * server refuses it.
 */
public final class PatternSync {

    static final String TITLE = "Sync patterns";
    private static final String CONFIG = "/patterns-repository.xml";
    private static final String NODE = "com.pixlabs.archi.enterprisetoolkit";
    /** Set when the sign-in was cancelled at startup: Archi then doesn't ask again at startup. */
    private static final String SKIPPED = "patternSync.signInSkipped";
    private static final Pattern PERCENT = Pattern.compile("(\\d{1,3})%");

    /** Where the patterns are published: repository empty means Sync patterns can't run. */
    public record Config(String repository, String branch, String folder, boolean checkAtStartup) {
    }

    /** What the toolbar shows: running, how far (0-100, -1 unknown) and what is being done. */
    public record Progress(boolean running, int percent, String task) {
    }

    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Progress progress = new Progress(false, 0, "");
    private static volatile String last = "";
    private static volatile Job job;

    private PatternSync() {
    }

    /** The configuration built into the plugin; the repository defaults to pattern-requests.json's. */
    public static Config config() {
        String repository = "";
        String branch = "release";
        String folder = "plugin-patterns";
        boolean atStartup = true;
        try(InputStream in = PatternSync.class.getResourceAsStream(CONFIG)) {
            if(in != null) {
                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
                repository = root.getAttribute("repository").strip();
                branch = root.getAttribute("branch").isBlank() ? branch : root.getAttribute("branch").strip();
                folder = root.getAttribute("folder").strip();
                atStartup = !"false".equals(root.getAttribute("checkAtStartup").strip());
            }
        }
        catch(Exception ex) {
            ILog.of(PatternSync.class).warn("Could not read " + CONFIG, ex);
        }
        if(repository.isEmpty()) {
            repository = PatternRequests.config().repository();
        }
        return new Config(repository, branch, folder, atStartup);
    }

    /** Called when the progress or the result changes (on any thread). */
    public static void addListener(Runnable listener) {
        LISTENERS.add(listener);
    }

    public static void removeListener(Runnable listener) {
        LISTENERS.remove(listener);
    }

    public static Progress progress() {
        return progress;
    }

    /** Where the patterns in use come from, and how the last sync went (the toolbar button's tooltip). */
    public static String describe() {
        PatternFiles.Source source = PatternFiles.source();
        StringBuilder text = new StringBuilder();
        if(source == null) {
            text.append("Patterns: those built into the plugin.");
        }
        else {
            text.append("Patterns: ").append(source.branch()).append(" @ ").append(source.shortCommit()).append(", synced ")
                    .append(source.synced()).append(source.pluginVersion().isEmpty() ? "" : " (built by plugin " + source.pluginVersion() + ")")
                    .append('.');
        }
        Progress now = progress;
        if(now.running()) {
            text.append("\n").append(now.task());
        }
        else if(!last.isEmpty()) {
            text.append("\nLast sync: ").append(last);
        }
        return text.append("\nClick to look for newer patterns.").toString();
    }

    /** At Archi's start: looks for newer patterns in the background (when switched on and set up). */
    public static void atStartup() {
        Config config = config();
        if(!Features.isEnabled(Features.Feature.PATTERN_SYNC) || !config.checkAtStartup() || config.repository().isEmpty()
                || org.eclipse.core.runtime.Platform.getBundle("org.eclipse.jgit") == null) {
            return;
        }
        if(skipped() && !GitSignIn.known(config.repository())) {
            return;
        }
        start(false, 3000);
    }

    /** Starts a sync now (nothing when one is running). manual: the result is shown in a window. */
    public static void start(boolean manual) {
        start(manual, 0);
    }

    private static synchronized void start(boolean manual, long delay) {
        if(job != null) {
            if(manual) {
                inform("Patterns are being synced: the button's bar shows how far it is.", false);
            }
            return;
        }
        Config config = config();
        if(config.repository().isEmpty()) {
            inform("No repository is set for the patterns. Set \"repository\" in config/connectors/patterns-repository.json "
                    + "(or in pattern-requests.json), then rebuild the plugin. Until then the plugin uses the patterns it was built with.", false);
            return;
        }
        if(org.eclipse.core.runtime.Platform.getBundle("org.eclipse.jgit") == null) {
            inform("This needs the git library JGit (bundle org.eclipse.jgit, 6.3 or newer), which this Archi does not have.", false);
            return;
        }
        Job sync = Job.create(TITLE, (org.eclipse.core.runtime.jobs.IJobFunction)monitor -> run(config, manual, monitor));
        sync.setSystem(!manual);
        job = sync;
        report(new Progress(true, -1, "Looking for newer patterns..."));
        sync.schedule(delay);
    }

    private static IStatus run(Config config, boolean manual, IProgressMonitor monitor) {
        String message;
        boolean error = false;
        try {
            message = sync(config, manual, monitor);
        }
        catch(GitSignIn.Cancelled ex) {
            if(!manual) {
                setSkipped(true);
            }
            message = "sign-in cancelled; the patterns were not checked.";
        }
        catch(Exception ex) {
            error = true;
            message = ex.getMessage() == null ? ex.toString() : ex.getMessage();
            ILog.of(PatternSync.class).warn("Sync patterns: " + message);
        }
        finally {
            synchronized(PatternSync.class) {
                job = null;
            }
        }
        last = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) + ", " + message;
        report(new Progress(false, 0, ""));
        // at startup a failure (no network, VPN off...) is only shown in the button's tooltip and Archi's log
        if(manual) {
            inform(capitalize(message), error);
        }
        return Status.OK_STATUS;
    }

    /** The sync itself; returns what happened. */
    private static String sync(Config config, boolean manual, IProgressMonitor monitor) throws Exception {
        String why = "Sign in to the patterns repository: Archi downloads the latest patterns from its \"" + config.branch()
                + "\" branch.";
        Object result = GitSignIn.run(config.repository(), why, true, (username, password) -> {
            report(new Progress(true, 5, "Looking up " + config.branch() + " on " + config.repository() + "..."));
            String head = GitFile.head(config.repository(), config.branch(), username, password);
            PatternFiles.Source source = PatternFiles.source();
            if(source != null && head.equals(source.commit()) && config.repository().equals(source.repository())
                    && config.branch().equals(source.branch())) {
                return null;
            }
            return GitFile.loadFolder(config.repository(), config.branch(), config.folder(), username, password, text -> {
                Matcher m = PERCENT.matcher(text);
                int percent = m.find() ? 10 + Math.min(100, Integer.parseInt(m.group(1))) * 80 / 100 : -1;
                report(new Progress(true, percent, text));
            }, monitor::isCanceled);
        });
        setSkipped(false);
        if(result == null) {
            return "the patterns are up to date (" + config.branch() + " @ " + shortCommit(PatternFiles.source().commit()) + ").";
        }
        GitFile.Folder folder = (GitFile.Folder)result;
        report(new Progress(true, 92, "Checking the downloaded patterns..."));
        Map<String, byte[]> files = folder.files();
        String problem = PatternFiles.problemWith(files);
        if(problem != null) {
            throw new Exception("The patterns of " + config.branch() + (config.folder().isEmpty() ? "" : " (folder " + config.folder() + ")")
                    + " were not used: " + problem + ". Publish there what the build writes into target/patterns-release."
                    + " The patterns in use are kept.");
        }
        String pluginVersion = releaseVersion(files.get("release.json"));
        PatternFiles.install(files, new PatternFiles.Source(config.repository(), config.branch(), folder.commit(),
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")), pluginVersion));
        Patterns.reload();
        ConnectionRules.reload();
        String newer = newerThanPlugin(pluginVersion);
        return "the patterns were updated to " + config.branch() + " @ " + shortCommit(folder.commit())
                + (pluginVersion.isEmpty() ? "" : ", built by plugin " + pluginVersion) + "."
                + (newer == null ? "" : " " + newer);
    }

    /** Asks for a new git sign-in for the patterns repository and checks it. */
    public static void changeSignIn(Shell shell) {
        Config config = config();
        if(config.repository().isEmpty()) {
            inform("No repository is set for the patterns: set \"repository\" in config/connectors/patterns-repository.json, then rebuild the plugin.", false);
            return;
        }
        try {
            boolean[] done = new boolean[1];
            new org.eclipse.jface.dialogs.ProgressMonitorDialog(shell).run(true, false, monitor -> {
                monitor.beginTask("Checking the sign-in", IProgressMonitor.UNKNOWN);
                try {
                    done[0] = GitSignIn.change(config.repository(), "Sign in to the patterns repository (the new sign-in replaces the one kept).",
                            (username, password) -> GitFile.head(config.repository(), config.branch(), username, password));
                }
                catch(GitFile.GitFileException ex) {
                    throw new java.lang.reflect.InvocationTargetException(ex);
                }
                finally {
                    monitor.done();
                }
            });
            if(done[0]) {
                setSkipped(false);
                MessageDialog.openInformation(shell, TITLE, "Signed in to " + config.repository() + (GitSecrets.available()
                        ? ". The sign-in is kept in Archi's secure storage." : ". The sign-in is kept until Archi closes."));
            }
        }
        catch(java.lang.reflect.InvocationTargetException ex) {
            MessageDialog.openError(shell, TITLE, ex.getCause().getMessage());
        }
        catch(InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static String releaseVersion(byte[] json) {
        if(json == null) {
            return "";
        }
        try {
            if(Json.parse(new String(json, StandardCharsets.UTF_8)) instanceof Map<?, ?> map && map.get("pluginVersion") != null) {
                return String.valueOf(map.get("pluginVersion")).strip();
            }
        }
        catch(RuntimeException ex) {
            // only shown
        }
        return "";
    }

    /** A warning when the release was built by a newer plugin than this one, else null. */
    private static String newerThanPlugin(String version) {
        try {
            org.osgi.framework.Version release = org.osgi.framework.Version.parseVersion(version);
            org.osgi.framework.Version plugin = FrameworkUtil.getBundle(PatternSync.class).getVersion();
            if(release.getMajor() > plugin.getMajor() || release.getMajor() == plugin.getMajor() && release.getMinor() > plugin.getMinor()) {
                return "They were built by a newer plugin (" + release.getMajor() + "." + release.getMinor() + "." + release.getMicro()
                        + ") than this one: update the plugin if something doesn't work.";
            }
        }
        catch(RuntimeException ex) {
            // no version
        }
        return null;
    }

    private static String shortCommit(String commit) {
        return commit == null ? "" : commit.substring(0, Math.min(8, commit.length()));
    }

    private static String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static void report(Progress now) {
        progress = now;
        for(Runnable listener : LISTENERS) {
            try {
                listener.run();
            }
            catch(RuntimeException ex) {
                ILog.of(PatternSync.class).warn("Sync patterns listener failed", ex);
            }
        }
    }

    private static void inform(String message, boolean error) {
        if(!PlatformUI.isWorkbenchRunning()) {
            return;
        }
        Display display = PlatformUI.getWorkbench().getDisplay();
        display.asyncExec(() -> {
            var window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            Shell shell = window == null ? display.getActiveShell() : window.getShell();
            if(error) {
                MessageDialog.openError(shell, TITLE, message);
            }
            else {
                MessageDialog.openInformation(shell, TITLE, message);
            }
        });
    }

    private static boolean skipped() {
        try {
            return InstanceScope.INSTANCE.getNode(NODE).getBoolean(SKIPPED, false);
        }
        catch(RuntimeException | LinkageError ex) {
            return false;
        }
    }

    private static void setSkipped(boolean value) {
        try {
            IEclipsePreferences preferences = InstanceScope.INSTANCE.getNode(NODE);
            if(value) {
                preferences.putBoolean(SKIPPED, true);
            }
            else {
                preferences.remove(SKIPPED);
            }
            preferences.flush();
        }
        catch(Exception | LinkageError ex) {
            // only a convenience
        }
    }
}
