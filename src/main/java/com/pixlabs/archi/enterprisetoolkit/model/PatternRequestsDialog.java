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
import org.eclipse.swt.custom.SashForm;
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

import com.archimatetool.editor.model.IEditorModelManager;
import com.pixlabs.archi.enterprisetoolkit.connectors.GitFile;
import com.pixlabs.archi.enterprisetoolkit.connectors.GitSignIn;

/**
 * Menu bar > Rules & patterns > Ongoing requests...: the pattern requests waiting on the server, on the
 * branches of the repository of config/connectors/pattern-requests.json starting with its branch
 * prefix (a branch merged and deleted is no longer listed); a branch can hold several requests
 * sent together. Each request.json is read for the name, kind, who asked and when, and the
 * request's description (.md) is shown as Markdown, for reviewers. Listed at once, with the git
 * sign-in kept in Archi's secure storage ({@link GitSignIn}, asked the first time). Open in Archi
 * downloads the request's .archimate file and opens it; Copy branch name puts the branch on the
 * clipboard.
 */
public class PatternRequestsDialog extends Dialog {

    static final String TITLE = "Ongoing pattern requests";

    private final PatternRequests.Config config;
    private final List<PatternRequests.Request> requests = new ArrayList<>();
    private Label status;
    private Table table;
    private MarkdownView details;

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
        return new Point(1000, 720);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));
        Composite top = new Composite(area, SWT.NONE);
        top.setLayout(new GridLayout(2, false));
        top.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        Label where = new Label(top, SWT.WRAP);
        where.setText("Branches " + config.branchPrefix() + "... of " + config.repository() + ".");
        where.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        Button refresh = new Button(top, SWT.PUSH);
        refresh.setText("Refresh");
        refresh.addListener(SWT.Selection, e -> refresh());

        SashForm sash = new SashForm(area, SWT.VERTICAL);
        sash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        table = new Table(sash, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        for(String[] column : new String[][] {{"Name", "220"}, {"Kind", "130"}, {"Requested by", "110"}, {"Requested", "120"}, {"Branch", "330"}}) {
            TableColumn c = new TableColumn(table, SWT.NONE);
            c.setText(column[0]);
            c.setWidth(Integer.parseInt(column[1]));
        }
        table.addListener(SWT.Selection, e -> showSelected());
        table.addListener(SWT.DefaultSelection, e -> openSelected());
        details = new MarkdownView(sash);
        sash.setWeights(45, 55);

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
        // listed once the window shows, so the sign-in (the first time) opens above it
        parent.getDisplay().asyncExec(() -> {
            if(!table.isDisposed()) {
                refresh();
            }
        });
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
        List<PatternRequests.Request> found = new ArrayList<>();
        try {
            new ProgressMonitorDialog(getShell()).run(true, true, monitor -> {
                monitor.beginTask("Listing the pattern requests", org.eclipse.core.runtime.IProgressMonitor.UNKNOWN);
                try {
                    GitSignIn.run(config.repository(), "Sign in to the patterns repository to list the pattern requests.", true, (user, secret) -> {
                        found.clear();
                        for(String branch : GitFile.branches(config.repository(), config.branchPrefix(), user, secret)) {
                            if(monitor.isCanceled()) {
                                break;
                            }
                            String path = PatternRequests.pathOf(config, branch);
                            monitor.subTask(branch);
                            try {
                                GitFile.Folder folder = GitFile.loadFolder(config.repository(), branch, path, user, secret, text -> { }, monitor::isCanceled);
                                found.addAll(PatternRequests.readAll(config, branch, folder.files()));
                            }
                            catch(GitFile.GitFileException ex) {
                                if(ex.authentication()) {
                                    throw ex;
                                }
                                found.add(PatternRequests.unread(branch, path, ex.getMessage()));
                            }
                        }
                        return null;
                    });
                }
                catch(GitFile.GitFileException ex) {
                    throw new InvocationTargetException(ex);
                }
                catch(GitSignIn.Cancelled ex) {
                    throw new InterruptedException();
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
            status.setText("Not listed: press Refresh to sign in.");
            return;
        }
        requests.clear();
        requests.addAll(found);
        table.removeAll();
        for(PatternRequests.Request request : requests) {
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(new String[] {request.name().isEmpty() ? "(unread)" : request.name(),
                    PatternRequests.KINDS.getOrDefault(request.kind(), request.kind()), request.requestedBy(), request.requested(), request.branch()});
        }
        status.setText(requests.isEmpty() ? "No ongoing request." : requests.size() + " ongoing request" + (requests.size() == 1 ? "." : "s."));
        if(!requests.isEmpty()) {
            table.setSelection(0);
        }
        showSelected();
    }

    private PatternRequests.Request selected() {
        int index = table.getSelectionIndex();
        return index >= 0 && index < requests.size() ? requests.get(index) : null;
    }

    private void showSelected() {
        PatternRequests.Request request = selected();
        details.set(request == null ? "" : request.problem() != null ? "**Could not read this request:** " + request.problem()
                : (request.description().isEmpty() ? "*(no description)*" : request.description()) + "\n\n---\n\n*File:* `" + request.path()
                        + "` *on* `" + request.branch() + "`");
    }

    private void openSelected() {
        PatternRequests.Request request = selected();
        if(request == null || request.problem() != null) {
            return;
        }
        File[] file = new File[1];
        try {
            new ProgressMonitorDialog(getShell()).run(true, true, monitor -> {
                monitor.beginTask("Downloading " + request.path(), org.eclipse.core.runtime.IProgressMonitor.UNKNOWN);
                try {
                    GitFile.Loaded loaded = GitSignIn.run(config.repository(), "Sign in to the patterns repository to download the request.", true,
                            (user, secret) -> GitFile.load(new GitFile.Request(config.repository(), request.branch(), request.path(), user, secret),
                                    monitor::subTask, monitor::isCanceled));
                    Path folder = Files.createTempDirectory("pattern-request-");
                    Path target = folder.resolve(Path.of(request.path()).getFileName().toString());
                    Files.write(target, loaded.bytes());
                    file[0] = target.toFile();
                }
                catch(GitSignIn.Cancelled ex) {
                    throw new InterruptedException();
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
            return;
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
