package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.IJobFunction;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.PlatformUI;
import org.osgi.framework.Version;

import com.pixlabs.archi.enterprisetoolkit.AutoUpdateHandler;
import com.pixlabs.archi.enterprisetoolkit.Features;
import com.pixlabs.archi.enterprisetoolkit.Releases;
import com.pixlabs.archi.enterprisetoolkit.Releases.Release;

/**
 * Newer builds of the plugin on a git release (Preferences > Release): looked for in the
 * background when Archi starts, once the patterns are checked, asking before anything is
 * installed; and by Auto-update plugin. Nothing is downloaded while the branch has not changed
 * since a check that found nothing to install. The git sign-in is the one kept ({@link GitSignIn}).
 */
public final class ReleaseUpdate {

    private static final String TITLE = AutoUpdateHandler.TITLE;
    private static final String NO_GIT = "This needs the git library JGit (bundle org.eclipse.jgit, 6.3 or newer), which this Archi does not have.";

    /** The newest build of a release; bytes null when it was not downloaded (not newer, or skipped). version null: no build there. */
    record Found(String name, Version version, byte[] bytes) {
    }

    private ReleaseUpdate() {
    }

    /** At Archi's start: when a git release is chosen, looks for a newer build and asks whether to install it. */
    public static void atStartup() {
        Release release = Features.isEnabled(Features.Feature.AUTO_UPDATE) ? Releases.chosen() : null;
        if(release == null || !release.git() || Platform.getBundle("org.eclipse.jgit") == null
                || Releases.signInSkipped() && !GitSignIn.known(release.path())) {
            return;
        }
        Job job = Job.create("Look for a newer plugin", (IJobFunction)monitor -> {
            try {
                Found found = find(release, true, text -> { }, monitor::isCanceled);
                if(found.bytes() != null) {
                    PlatformUI.getWorkbench().getDisplay().asyncExec(() -> ask(release, found));
                }
            }
            catch(GitSignIn.Cancelled ex) {
                Releases.setSignInSkipped(true);
            }
            catch(Exception ex) {
                // no network, VPN off...: asked again at the next start
                ILog.of(ReleaseUpdate.class).warn("The release \"" + release.name() + "\" was not checked: " + ex.getMessage());
            }
            return Status.OK_STATUS;
        });
        job.setSystem(true);
        job.setRule(PatternSync.ONE_AT_A_TIME); // after the patterns' check: one sign-in window at most
        job.schedule(4000);
    }

    private static void ask(Release release, Found found) {
        if(!PlatformUI.isWorkbenchRunning() || PlatformUI.getWorkbench().isClosing()) {
            return;
        }
        var window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
        Shell shell = window == null ? null : window.getShell();
        int answer = new MessageDialog(shell, TITLE, null, "A new version of the Archi Enterprise Toolkit is available on the release \""
                + release.name() + "\": v" + found.version() + " (installed: v" + AutoUpdateHandler.running() + ").\n\nUpdate now? Archi restarts, and"
                + " asks first to save changed models.", MessageDialog.QUESTION, 0, "Update and restart", "Later", "Skip this version").open();
        if(answer == 0) {
            install(shell, found);
        }
        else if(answer == 2) {
            Releases.skip(found.version());
        }
    }

    /** Auto-update plugin with a git release chosen: installs its newest build when it is newer, and says so when not. */
    public static void run(Shell shell, Release release) {
        if(Platform.getBundle("org.eclipse.jgit") == null) {
            MessageDialog.openError(shell, TITLE, NO_GIT);
            return;
        }
        Found[] found = new Found[1];
        try {
            new ProgressMonitorDialog(shell).run(true, true, monitor -> {
                monitor.beginTask("Looking for a newer plugin on " + release.name(), IProgressMonitor.UNKNOWN);
                try {
                    found[0] = find(release, false, monitor::subTask, monitor::isCanceled);
                }
                catch(GitSignIn.Cancelled ex) {
                    throw new InterruptedException();
                }
                catch(Exception ex) {
                    if(monitor.isCanceled()) {
                        throw new InterruptedException();
                    }
                    throw new InvocationTargetException(ex);
                }
                finally {
                    monitor.done();
                }
            });
        }
        catch(InterruptedException ex) {
            return; // cancelled
        }
        catch(InvocationTargetException ex) {
            MessageDialog.openError(shell, TITLE, "The release \"" + release.name() + "\" could not be read:\n" + ex.getCause().getMessage());
            return;
        }
        if(found[0].version() == null) {
            MessageDialog.openInformation(shell, TITLE, "No build of the plugin found on the release \"" + release.name() + "\":\n" + release.where());
        }
        else if(found[0].bytes() == null) {
            MessageDialog.openInformation(shell, TITLE, "The newest build of the release \"" + release.name() + "\" is v" + found[0].version()
                    + "; the plugin installed is v" + AutoUpdateHandler.running() + ". There is nothing newer to install.");
        }
        else {
            install(shell, found[0]);
        }
    }

    private static void install(Shell shell, Found found) {
        Path folder = null;
        try {
            folder = Files.createTempDirectory("archi-toolkit-");
            File build = folder.resolve(found.name()).toFile();
            Files.write(build.toPath(), found.bytes());
            AutoUpdateHandler.installAndRestart(shell, build);
        }
        catch(IOException ex) {
            MessageDialog.openError(shell, TITLE, "Could not save " + found.name() + ":\n" + ex.getMessage());
        }
        finally {
            if(folder != null) {
                // installing unpacked it
                try {
                    Files.deleteIfExists(folder.resolve(found.name()));
                    Files.deleteIfExists(folder);
                }
                catch(IOException ex) {
                    // the system's temporary folder is emptied in time
                }
            }
        }
    }

    /** Looks at the release, with its sign-in. startup: nothing is downloaded for a version the user skipped. */
    private static Found find(Release release, boolean startup, Consumer<String> progress, BooleanSupplier cancelled) throws Exception {
        String why = "Sign in to the git repository of the release \"" + release.name() + "\": Archi looks there for a newer version of the plugin.";
        Version running = AutoUpdateHandler.running();
        Found found = GitSignIn.run(release.path(), why, true, (username, password) -> {
            progress.accept("Looking up " + release.path() + "...");
            String head = GitFile.head(release.path(), release.branch(), username, password);
            Version seen = Releases.seenAt(release, head);
            if(seen != null && !wanted(seen, running, startup)) {
                return new Found(null, Version.emptyVersion.equals(seen) ? null : seen, null);
            }
            GitFile.Folder files = GitFile.loadFolder(release.path(), release.branch(), release.folder(), path -> AutoUpdateHandler.versionOf(path) != null,
                    username, password, progress, cancelled, true);
            Found newest = newest(files);
            Releases.seen(release, files.commit(), newest.version());
            return newest.version() != null && wanted(newest.version(), running, startup) ? newest : new Found(newest.name(), newest.version(), null);
        });
        Releases.setSignInSkipped(false);
        return found;
    }

    private static boolean wanted(Version version, Version running, boolean startup) {
        return version.compareTo(running) > 0 && !(startup && Releases.isSkipped(version));
    }

    /** The newest build directly in the folder. */
    static Found newest(GitFile.Folder folder) {
        Found newest = new Found(null, null, null);
        for(var file : folder.files().entrySet()) {
            Version version = AutoUpdateHandler.versionOf(file.getKey());
            if(version != null && (newest.version() == null || version.compareTo(newest.version()) > 0)) {
                newest = new Found(file.getKey(), version, file.getValue());
            }
        }
        return newest;
    }
}
