package com.pixlabs.archi.enterprisetoolkit;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.HandlerUtil;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.Version;

import com.archimatetool.editor.p2.DropinsPluginHandler;

/**
 * "Auto-update plugin" in the plugin's top menu: installs the newest build of the plugin
 * found in the folder it was built in, and restarts Archi.
 * <p>
 * It does what Help > Manage Plug-ins > Install... does (Archi's own installer copies the
 * bundles into the dropins folder and removes the older version when Archi exits), without
 * the file dialog, the install status and the restart question. The build folder is
 * written into build-folder.txt when the plugin is built.
 */
public class AutoUpdateHandler extends AbstractHandler {

    private static final String TITLE = "Auto-update plugin";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        Bundle bundle = FrameworkUtil.getBundle(AutoUpdateHandler.class);

        File folder = buildFolder(bundle);
        if(folder == null || !folder.isDirectory()) {
            MessageDialog.openError(shell, TITLE, "The folder the plugin was built in can't be found"
                    + (folder == null ? "." : ":\n" + folder) + "\n\nBuild the plugin again, or install it with Help > Manage Plug-ins.");
            return null;
        }

        File newest = null;
        Version newestVersion = null;
        Pattern name = Pattern.compile(Pattern.quote(bundle.getSymbolicName()) + "_(\\d+\\.\\d+\\.\\d+)\\.(zip|archiplugin)");
        File[] files = folder.listFiles();
        for(File file : files == null ? new File[0] : files) {
            Matcher matcher = name.matcher(file.getName());
            if(file.isFile() && matcher.matches()) {
                Version version = Version.parseVersion(matcher.group(1));
                if(newestVersion == null || version.compareTo(newestVersion) > 0) {
                    newest = file;
                    newestVersion = version;
                }
            }
        }

        Version running = bundle.getVersion();
        if(newest == null) {
            MessageDialog.openInformation(shell, TITLE, "No build of the plugin found in:\n" + folder);
            return null;
        }
        if(newestVersion.compareTo(new Version(running.getMajor(), running.getMinor(), running.getMicro())) <= 0) {
            MessageDialog.openInformation(shell, TITLE, "The plugin is up to date (v" + running.getMajor() + "."
                    + running.getMinor() + "." + running.getMicro() + ").\nNewest build in " + folder + ": " + newest.getName());
            return null;
        }

        try {
            IStatus status = install(newest);
            if(!status.isOK()) {
                MessageDialog.openError(shell, TITLE, "Could not install " + newest.getName() + ":\n" + status.getMessage());
                return null;
            }
        }
        catch(Exception ex) {
            Throwable cause = ex instanceof InvocationTargetException && ex.getCause() != null ? ex.getCause() : ex;
            MessageDialog.openError(shell, TITLE, "Could not install " + newest.getName() + ":\n" + cause
                    + "\n\nInstall it with Help > Manage Plug-ins instead.");
            return null;
        }

        // Archi asks to save changed models while closing
        PlatformUI.getWorkbench().restart();
        return null;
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
