package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/**
 * "Load file from git..." in the menu bar's Archi Toolbox menu: asks for a git repository's URL, a branch
 * (empty for the default one), the file's path, a username and a password, reads the file from
 * git ({@link GitFile}) and shows it. "Save as..." writes the file shown to disk. A file address
 * copied from GitHub, GitLab, Gitea or Azure DevOps can be pasted as the URL: it is split into
 * repository, branch and path.
 * <p>
 * The URL, branch, path and username are remembered in Archi's preferences for next time; the
 * password only in Archi's secure storage, with Remember password ticked (see {@link RememberPassword}).
 * The window stays open to load other files.
 */
public final class GitFileDialog extends Dialog {

    private static final int LOAD = IDialogConstants.CLIENT_ID + 1;
    private static final int SAVE = IDialogConstants.CLIENT_ID + 2;
    private static final String NODE = "com.pixlabs.archi.enterprisetoolkit";
    private static final String KEY = "gitFile.";

    private Text url;
    private Text branch;
    private Text path;
    private Text username;
    private Text password;
    private RememberPassword rememberPassword;
    private Label status;
    private Text content;
    private GitFile.Loaded loaded;
    private volatile boolean running;
    private volatile boolean closed;

    public GitFileDialog(Shell parent) {
        super(parent);
        setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Load file from git");
    }

    @Override
    protected boolean isResizable() {
        return true;
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        GridLayoutFactory.swtDefaults().numColumns(2).applyTo(area);

        url = field(area, "Repository URL:", SWT.BORDER, "url");
        url.setMessage("https://github.com/my-org/my-repo.git, or a file's address from the web page");
        branch = field(area, "Branch or tag:", SWT.BORDER, "branch");
        branch.setMessage("empty for the default branch");
        path = field(area, "File path:", SWT.BORDER, "path");
        path.setMessage("e.g. catalog/catalog-info.yaml");
        username = field(area, "Username:", SWT.BORDER, "username");
        password = field(area, "Password:", SWT.BORDER | SWT.PASSWORD, null);
        password.setMessage("password or personal access token");
        rememberPassword = new RememberPassword(area, 2, url::getText, username, password);
        url.addListener(SWT.FocusOut, e -> rememberPassword.fill());

        status = new Label(area, SWT.WRAP);
        GridDataFactory.fillDefaults().span(2, 1).grab(true, false).hint(560, SWT.DEFAULT).applyTo(status);
        status.setText("Fill in the repository and the file, sign in, and press Load.");

        content = new Text(area, SWT.MULTI | SWT.READ_ONLY | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
        content.setFont(JFaceResources.getTextFont());
        GridDataFactory.fillDefaults().span(2, 1).grab(true, true).hint(700, 420).applyTo(content);

        for(Text text : new Text[] {url, branch, path, username, password}) {
            text.addListener(SWT.Modify, e -> updateButtons());
        }
        (url.getText().isBlank() ? url : password).setFocus();
        return area;
    }

    private Text field(Composite area, String label, int style, String key) {
        new Label(area, SWT.NONE).setText(label);
        Text text = new Text(area, style);
        GridDataFactory.fillDefaults().grab(true, false).applyTo(text);
        if(key != null) {
            text.setText(preferences() == null ? "" : preferences().get(KEY + key, ""));
        }
        return text;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, LOAD, "Load", true);
        createButton(parent, SAVE, "Save as...", false);
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, false);
        updateButtons();
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == LOAD) {
            load();
        }
        else if(buttonId == SAVE) {
            save();
        }
        else if(buttonId == IDialogConstants.CLOSE_ID) {
            close();
        }
        else {
            super.buttonPressed(buttonId);
        }
    }

    @Override
    public boolean close() {
        closed = true; // stops a reading still going on
        return super.close();
    }

    private void updateButtons() {
        if(getButton(LOAD) != null) {
            getButton(LOAD).setEnabled(!running && !url.getText().isBlank() && !path.getText().isBlank()
                    || !running && GitFile.webAddress(url.getText()) != null);
            getButton(SAVE).setEnabled(!running && loaded != null);
        }
    }

    /** Reads the file in the background so the window stays responsive. */
    private void load() {
        if(running) {
            return;
        }
        GitFile.WebAddress web = GitFile.webAddress(url.getText());
        if(web != null) { // a file's address from the host's web page: fill in the fields from it
            url.setText(web.url());
            path.setText(web.path());
            if(!web.branch().isEmpty()) {
                branch.setText(web.branch());
            }
        }
        remember();
        char[] secret = password.getTextChars();
        GitFile.Request request = new GitFile.Request(url.getText(), branch.getText(), path.getText(), username.getText(), secret);
        running = true;
        loaded = null;
        content.setText("");
        status.setText("Connecting ...");
        updateButtons();
        var display = getShell().getDisplay();
        Thread worker = new Thread(() -> {
            GitFile.Loaded file = null;
            String error = null;
            try {
                file = GitFile.load(request, message -> display.asyncExec(() -> {
                    if(running && !status.isDisposed()) {
                        status.setText(message);
                    }
                }), () -> closed);
            }
            catch(GitFile.GitFileException ex) {
                error = ex.getMessage();
                if(ex.getCause() != null) {
                    ILog.of(GitFileDialog.class).warn("Load file from git: " + ex.getMessage(), ex.getCause());
                }
            }
            catch(RuntimeException | LinkageError ex) {
                error = "Could not read the file: " + ex;
                ILog.of(GitFileDialog.class).error("Load file from git failed", ex);
            }
            finally {
                Arrays.fill(secret, '\0');
            }
            GitFile.Loaded result = file;
            String problem = error;
            display.asyncExec(() -> {
                running = false;
                if(content.isDisposed()) {
                    return;
                }
                if(result != null) {
                    show(result);
                    rememberPassword.signedIn();
                }
                else {
                    status.setText(problem);
                }
                updateButtons();
            });
        }, "Load file from git");
        worker.setDaemon(true);
        worker.start();
    }

    private void show(GitFile.Loaded file) {
        loaded = file;
        String size = file.bytes().length < 1024 ? file.bytes().length + " bytes" : String.format("%.1f KB", file.bytes().length / 1024.0);
        if(file.text() == null) {
            status.setText(file.path() + " on " + file.shortRef() + " (commit " + file.shortCommit() + "), " + size
                    + ": a binary file, not shown. Save as... writes it to disk.");
            content.setText("");
            return;
        }
        long lines = file.text().isEmpty() ? 0 : file.text().lines().count();
        status.setText(file.path() + " on " + file.shortRef() + " (commit " + file.shortCommit() + "), " + lines
                + (lines == 1 ? " line, " : " lines, ") + size);
        content.setText(file.text());
        content.setTopIndex(0);
    }

    private void save() {
        if(loaded == null) {
            return;
        }
        FileDialog chooser = new FileDialog(getShell(), SWT.SAVE);
        chooser.setText("Save file from git");
        String name = loaded.path().contains("/") ? loaded.path().substring(loaded.path().lastIndexOf('/') + 1) : loaded.path();
        chooser.setFileName(name);
        chooser.setOverwrite(true);
        String target = chooser.open();
        if(target == null) {
            return;
        }
        try {
            Files.write(Path.of(target), loaded.bytes());
            status.setText("Saved " + loaded.path() + " to " + target);
        }
        catch(IOException | RuntimeException ex) {
            MessageDialog.openError(getShell(), "Load file from git", "Could not save " + target + ":\n" + ex.getMessage());
        }
    }

    /** Keeps everything but the password for next time. */
    private void remember() {
        IEclipsePreferences preferences = preferences();
        if(preferences == null) {
            return;
        }
        preferences.put(KEY + "url", url.getText().strip());
        preferences.put(KEY + "branch", branch.getText().strip());
        preferences.put(KEY + "path", path.getText().strip());
        preferences.put(KEY + "username", username.getText().strip());
        try {
            preferences.flush();
        }
        catch(Exception ex) {
            ILog.of(GitFileDialog.class).warn("Could not save the Load file from git fields", ex);
        }
    }

    private static IEclipsePreferences preferences() {
        try {
            return InstanceScope.INSTANCE.getNode(NODE);
        }
        catch(RuntimeException | LinkageError ex) {
            return null;
        }
    }
}
