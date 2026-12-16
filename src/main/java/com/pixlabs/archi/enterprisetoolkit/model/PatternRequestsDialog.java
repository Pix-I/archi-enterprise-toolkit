package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.archimatetool.editor.model.IEditorModelManager;
import com.pixlabs.archi.enterprisetoolkit.connectors.GitFile;

/**
 * Archi Pattern Toolbox > Ongoing requests...: the pattern requests waiting on the server, one per
 * branch of the repository of config/connectors/pattern-requests.json starting with its branch
 * prefix (a branch merged and deleted is no longer listed). Each request.json is read for the
 * name, kind, who asked and when. Open in Archi downloads the request's .archimate file and
 * opens it; Copy branch name puts the branch on the clipboard.
 */
public class PatternRequestsDialog extends Dialog {

    static final String TITLE = "Ongoing pattern requests";

    private final PatternRequests.Config config;
    private final List<PatternRequests.Request> requests = new ArrayList<>();
    private Text username;
    private Text password;
    private com.pixlabs.archi.enterprisetoolkit.connectors.RememberPassword rememberPassword;
    private Label status;
    private Table table;
    private Text details;

    public PatternRequestsDialog(Shell shell) {
        super(shell);
        this.config = PatternRequests.config();
        setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE);
    }

    @Override
    protected Point getInitialSize() {
        return new Point(980, 600);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));
        Label where = new Label(area, SWT.WRAP);
        where.setText("Branches " + config.branchPrefix() + "... of " + config.repository() + ". Sign in to list them.");
        where.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Composite signIn = new Composite(area, SWT.NONE);
        signIn.setLayout(new GridLayout(5, false));
        signIn.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        new Label(signIn, SWT.NONE).setText("Username:");
        username = new Text(signIn, SWT.BORDER);
        username.setText(SubmitPatternRequestHandler.rememberedUsername());
        username.setLayoutData(new GridData(160, SWT.DEFAULT));
        new Label(signIn, SWT.NONE).setText("Password:");
        password = new Text(signIn, SWT.BORDER | SWT.PASSWORD);
        password.setMessage("password or token");
        password.setLayoutData(new GridData(200, SWT.DEFAULT));
        Button refresh = new Button(signIn, SWT.PUSH);
        refresh.setText("List requests");
        refresh.addListener(SWT.Selection, e -> refresh());
        getShell().setDefaultButton(refresh);
        rememberPassword = new com.pixlabs.archi.enterprisetoolkit.connectors.RememberPassword(signIn, 5, config::repository, username, password);

        table = new Table(area, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        for(String[] column : new String[][] {{"Name", "220"}, {"Kind", "130"}, {"Requested by", "110"}, {"Requested", "120"}, {"Branch", "330"}}) {
            TableColumn c = new TableColumn(table, SWT.NONE);
            c.setText(column[0]);
            c.setWidth(Integer.parseInt(column[1]));
        }
        table.addListener(SWT.Selection, e -> showSelected());
        table.addListener(SWT.DefaultSelection, e -> openSelected());
        details = new Text(area, SWT.BORDER | SWT.MULTI | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL);
        GridData detailsData = new GridData(SWT.FILL, SWT.FILL, true, false);
        detailsData.heightHint = 90;
        details.setLayoutData(detailsData);

        Composite actions = new Composite(area, SWT.NONE);
        actions.setLayout(new GridLayout(3, false));
        Button open = new Button(actions, SWT.PUSH);
        open.setText("Open in Archi");
        open.addListener(SWT.Selection, e -> openSelected());
        Button copy = new Button(actions, SWT.PUSH);
        copy.setText("Copy branch name");
        copy.addListener(SWT.Selection, e -> copyBranch());
        status = new Label(actions, SWT.NONE);
        status.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        (username.getText().isBlank() ? username : password).setFocus();
        return area;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, false);
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == IDialogConstants.CLOSE_ID) {
            close();
        }
        else {
            super.buttonPressed(buttonId);
        }
    }

    private void refresh() {
        String user = username.getText().strip();
        char[] secret = password.getTextChars();
        SubmitPatternRequestHandler.rememberUsername(user);
        List<PatternRequests.Request> found = new ArrayList<>();
        try {
            new ProgressMonitorDialog(getShell()).run(true, true, monitor -> {
                monitor.beginTask("Listing the pattern requests", org.eclipse.core.runtime.IProgressMonitor.UNKNOWN);
                try {
                    for(String branch : GitFile.branches(config.repository(), config.branchPrefix(), user, secret)) {
                        if(monitor.isCanceled()) {
                            break;
                        }
                        String path = PatternRequests.pathOf(config, branch);
                        monitor.subTask(branch);
                        try {
                            GitFile.Loaded loaded = GitFile.load(new GitFile.Request(config.repository(), branch, path + "/request.json", user, secret),
                                    text -> { }, monitor::isCanceled);
                            found.add(PatternRequests.read(branch, path, loaded.text() == null ? "" : loaded.text()));
                        }
                        catch(GitFile.GitFileException ex) {
                            found.add(PatternRequests.unread(branch, path, ex.getMessage()));
                        }
                    }
                }
                catch(GitFile.GitFileException ex) {
                    throw new InvocationTargetException(ex);
                }
                finally {
                    monitor.done();
                }
            });
        }
        catch(InvocationTargetException ex) {
            MessageDialog.openError(getShell(), TITLE, "Could not list the requests:\n\n" + ex.getCause().getMessage());
            return;
        }
        catch(InterruptedException ex) {
            Thread.currentThread().interrupt();
            return;
        }
        finally {
            java.util.Arrays.fill(secret, '\0');
        }
        rememberPassword.signedIn();
        requests.clear();
        requests.addAll(found);
        table.removeAll();
        for(PatternRequests.Request request : requests) {
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(new String[] {request.name().isEmpty() ? "(unread)" : request.name(),
                    PatternRequests.KINDS.getOrDefault(request.kind(), request.kind()), request.requestedBy(), request.requested(), request.branch()});
        }
        status.setText(requests.isEmpty() ? "No ongoing request." : requests.size() + " ongoing request" + (requests.size() == 1 ? "." : "s."));
        showSelected();
    }

    private PatternRequests.Request selected() {
        int index = table.getSelectionIndex();
        return index >= 0 && index < requests.size() ? requests.get(index) : null;
    }

    private void showSelected() {
        PatternRequests.Request request = selected();
        details.setText(request == null ? "" : request.problem() != null ? request.problem()
                : (request.description().isEmpty() ? "(no description)" : request.description()) + "\n\nFile: " + request.path());
    }

    private void openSelected() {
        PatternRequests.Request request = selected();
        if(request == null || request.problem() != null) {
            return;
        }
        String user = username.getText().strip();
        char[] secret = password.getTextChars();
        File[] file = new File[1];
        try {
            new ProgressMonitorDialog(getShell()).run(true, true, monitor -> {
                monitor.beginTask("Downloading " + request.path(), org.eclipse.core.runtime.IProgressMonitor.UNKNOWN);
                try {
                    GitFile.Loaded loaded = GitFile.load(new GitFile.Request(config.repository(), request.branch(), request.path(), user, secret),
                            monitor::subTask, monitor::isCanceled);
                    Path folder = Files.createTempDirectory("pattern-request-");
                    Path target = folder.resolve(Path.of(request.path()).getFileName().toString());
                    Files.write(target, loaded.bytes());
                    file[0] = target.toFile();
                }
                catch(Exception ex) {
                    throw new InvocationTargetException(ex);
                }
                finally {
                    monitor.done();
                }
            });
        }
        catch(InvocationTargetException ex) {
            MessageDialog.openError(getShell(), TITLE, "Could not download the request:\n\n" + ex.getCause().getMessage());
            return;
        }
        catch(InterruptedException ex) {
            Thread.currentThread().interrupt();
            return;
        }
        finally {
            java.util.Arrays.fill(secret, '\0');
        }
        IEditorModelManager.INSTANCE.openModel(file[0]);
        status.setText("Opened \"" + request.name() + "\" in the Models tree.");
    }

    private void copyBranch() {
        PatternRequests.Request request = selected();
        if(request != null) {
            Clipboard clipboard = new Clipboard(getShell().getDisplay());
            clipboard.setContents(new Object[] {request.branch()}, new Transfer[] {TextTransfer.getInstance()});
            clipboard.dispose();
            status.setText("Copied " + request.branch());
        }
    }
}
