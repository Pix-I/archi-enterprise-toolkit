package com.pixlabs.archi.enterprisetoolkit;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.HandlerUtil;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.Version;

import com.archimatetool.editor.p2.DropinsPluginHandler;
import com.pixlabs.archi.enterprisetoolkit.Releases.Release;
import com.pixlabs.archi.enterprisetoolkit.connectors.ReleaseUpdate;

/**
 * "Auto-update plugin" in the Archi Toolbox vX.Y.Z menu: installs the newest build of the plugin
 * found in the folder it was built in, or on the release chosen in Preferences > Release ({@link Releases}),
 * and restarts Archi.
 * <p>
 * It does what Help > Manage Plug-ins > Install... does (Archi's own installer copies the
 * bundles into the dropins folder and removes the older version when Archi exits), without
 * the file dialog, the install status and the restart question. The build folder is
 * written into build-folder.txt when the plugin is built. A build of the same version as the
 * running plugin (rebuilt without a version bump) is reloaded: its jars replace the running
 * ones and Archi restarts with -clean so it drops its cache of the plugin.
 */
public class AutoUpdateHandler extends AbstractHandler {

    public static final String TITLE = "Auto-update plugin";

    private static final Pattern BUILD = Pattern.compile("com\\.pixlabs\\.archi\\.enterprisetoolkit_(\\d+\\.\\d+\\.\\d+)\\.(zip|archiplugin)");

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        Bundle bundle = FrameworkUtil.getBundle(AutoUpdateHandler.class);

        Release release = Releases.chosen();
        if(release != null && release.git()) {
            ReleaseUpdate.run(shell, release);
            return null;
        }
        File folder = release != null ? new File(release.path()) : buildFolder(bundle);
        if(folder == null || !folder.isDirectory()) {
            MessageDialog.openError(shell, TITLE, release != null
                    ? "The folder of the release \"" + release.name() + "\" can't be found:\n" + folder
                            + "\n\nChoose another release in Preferences > Release, or correct its path in config/connectors/releases.json and build again."
                    : "The folder the plugin was built in can't be found" + (folder == null ? "." : ":\n" + folder)
                            + "\n\nBuild the plugin again, or install it with Help > Manage Plug-ins.");
            return null;
        }

        File newest = null;
        Version newestVersion = null;
        File[] files = folder.listFiles();
        for(File file : files == null ? new File[0] : files) {
            Version version = versionOf(file.getName());
            if(version != null && file.isFile() && (newestVersion == null || version.compareTo(newestVersion) > 0)) {
                newest = file;
                newestVersion = version;
            }
        }

        if(newest == null) {
            MessageDialog.openInformation(shell, TITLE, "No build of the plugin found in:\n" + folder);
            return null;
        }
        int compared = newestVersion.compareTo(running());
        if(compared < 0) {
            MessageDialog.openInformation(shell, TITLE, "The plugin installed (v" + running() + ") is newer than the newest build in "
                    + folder + ": " + newest.getName());
            return null;
        }
        if(compared == 0) {
            // same version: reload the build (a rebuild without a version bump)
            try {
                reinstall(bundle, newest);
            }
            catch(Exception ex) {
                MessageDialog.openError(shell, TITLE, "Could not reload " + newest.getName() + ":\n" + ex.getMessage()
                        + "\n\nBuild it with a new version, or install it with Help > Manage Plug-ins.");
                return null;
            }
            restartClean();
            return null;
        }
        installAndRestart(shell, newest);
        return null;
    }

    /** The version of a build of the plugin from its file name, or null for another file (or one in a folder). */
    public static Version versionOf(String fileName) {
        Matcher matcher = BUILD.matcher(fileName);
        return matcher.matches() ? Version.parseVersion(matcher.group(1)) : null;
    }

    /** The running plugin's version, without a qualifier. */
    public static Version running() {
        Version version = FrameworkUtil.getBundle(AutoUpdateHandler.class).getVersion();
        return new Version(version.getMajor(), version.getMinor(), version.getMicro());
    }

    /** Installs a newer build and restarts Archi; when it can't, says why. */
    public static void installAndRestart(Shell shell, File build) {
        try {
            IStatus status = install(build);
            if(!status.isOK()) {
                MessageDialog.openError(shell, TITLE, "Could not install " + build.getName() + ":\n" + status.getMessage());
                return;
            }
        }
        catch(Exception ex) {
            Throwable cause = ex instanceof InvocationTargetException && ex.getCause() != null ? ex.getCause() : ex;
            MessageDialog.openError(shell, TITLE, "Could not install " + build.getName() + ":\n" + cause
                    + "\n\nInstall it with Help > Manage Plug-ins instead.");
            return;
        }
        // Archi asks to save changed models while closing
        PlatformUI.getWorkbench().restart();
    }

    /**
     * Reloads a build of the same version: each jar of the build replaces the one of that name
     * in the folder the plugin runs from. The old jar is deleted first and the new one written as
     * a new file, so the running Archi keeps reading the old one until it restarts (overwriting
     * it in place, as Manage Plug-ins does, would change it under the running Archi). Windows
     * keeps a running jar locked: deleting it fails there, and nothing is changed.
     */
    private static void reinstall(Bundle bundle, File build) throws IOException {
        File running = FileLocator.getBundleFileLocation(bundle).orElse(null);
        if(running == null || !running.isFile()) {
            throw new IOException("The plugin isn't running from an installed jar" + (running == null ? "." : ": " + running));
        }
        Path dropins = running.getCanonicalFile().getParentFile().toPath();
        List<String> jars = new ArrayList<>();
        try(ZipFile zip = new ZipFile(build)) {
            for(ZipEntry entry : java.util.Collections.list(zip.entries())) {
                if(!entry.isDirectory() && !entry.getName().contains("/") && entry.getName().endsWith(".jar")) {
                    jars.add(entry.getName());
                }
            }
            if(jars.isEmpty()) {
                throw new IOException(build.getName() + " holds no plugin jar.");
            }
            // delete them all first, so a locked jar (Windows) stops it before anything changed
            for(String jar : jars) {
                Path target = dropins.resolve(jar);
                try {
                    Files.deleteIfExists(target);
                }
                catch(IOException ex) {
                    throw new IOException("Could not replace " + target + " (Archi keeps it open: on Windows, a build of the same version "
                            + "can't be reloaded while Archi runs).", ex);
                }
            }
            for(String jar : jars) {
                try(InputStream in = zip.getInputStream(zip.getEntry(jar))) {
                    Files.copy(in, dropins.resolve(jar));
                }
            }
        }
    }

    /**
     * Restarts Archi with -clean, so it drops what it cached of the plugin (classes, menus) and
     * reads the reloaded jars: the same command line Archi was started with, plus -clean.
     */
    private static void restartClean() {
        String commands = System.getProperty("eclipse.commands");
        if(commands == null) {
            PlatformUI.getWorkbench().restart();
            return;
        }
        StringBuilder line = new StringBuilder();
        String vm = System.getProperty("eclipse.vm");
        if(vm != null) {
            line.append("-vm\n").append(vm).append('\n');
        }
        line.append(commands);
        if(!commands.endsWith("\n")) {
            line.append('\n');
        }
        if(!("\n" + commands).contains("\n-clean\n")) {
            line.append("-clean\n");
        }
        String vmargs = System.getProperty("eclipse.vmargs");
        if(vmargs != null) {
            line.append("-vmargs\n").append(vmargs);
        }
        System.setProperty("eclipse.exitdata", line.toString());
        // Archi asks to save changed models while closing
        PlatformUI.getWorkbench().restart(true);
    }

    /** The build folder written by Maven into build-folder.txt, or null. */
    private static File buildFolder(Bundle bundle) {
        URL entry = bundle.getEntry("build-folder.txt");
        if(entry == null) {
            return null;
        }
        try(InputStream in = entry.openStream()) {
            String path = new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
            return path.isEmpty() || path.startsWith("${") ? null : new File(path);
        }
        catch(IOException ex) {
            return null;
        }
    }

    /**
     * Archi's own install step of Manage Plug-ins (DropinsPluginHandler.installFile), which has no
     * public entry without the file dialog: it unpacks the plugin into the dropins folder and
     * deletes the older version when Archi exits.
     */
    private static IStatus install(File file) throws ReflectiveOperationException {
        DropinsPluginHandler handler = new DropinsPluginHandler();
        Method installFile = DropinsPluginHandler.class.getDeclaredMethod("installFile", File.class);
        installFile.setAccessible(true);
        return (IStatus)installFile.invoke(handler, file);
    }
}
