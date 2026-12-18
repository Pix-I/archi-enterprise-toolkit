package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.viewers.LabelProvider;
import org.eclipse.jface.window.Window;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.dialogs.ElementListSelectionDialog;

import com.archimatetool.model.IDiagramModel;
import com.pixlabs.archi.enterprisetoolkit.model.ImportIntoModel;
import com.pixlabs.archi.enterprisetoolkit.model.RepositoryModel;

/**
 * The first window of Quick import: the link of a git repository, then its views, ticked, once
 * Read views has read them ({@link QuickImport}). The model to import into is asked next, by the
 * window of Import into other model. The link and branch are remembered; the sign-in is
 * {@link GitSignIn}'s.
 */
final class QuickImportDialog extends Dialog {

    static final String TITLE = "Quick import from git";
    private static final int READ = IDialogConstants.CLIENT_ID + 1;
    private static final String NODE = "com.pixlabs.archi.enterprisetoolkit";
    private static final String KEY = "quickImport.";

    private Text link;
    private Text branch;
    private Label status;
    private Table table;
    private Button all;
    private Button none;
    private RepositoryModel model;
    private List<IDiagramModel> views = List.of();
    private List<IDiagramModel> chosen = List.of();

    QuickImportDialog(Shell parent) {
        super(parent);
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    /** The model read (null when none was): the caller closes it. */
    RepositoryModel model() {
        return model;
    }

    /** The views ticked when Next was pressed. */
    List<IDiagramModel> chosen() {
        return chosen;
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        GridLayoutFactory.swtDefaults().numColumns(2).applyTo(area);

        link = field(area, "Git link:", "link");
        link.setMessage("https://github.com/my-org/my-model.git, or the address of its web page");
        branch = field(area, "Branch or tag:", "branch");
        branch.setMessage("empty for the link's, or the default branch");
        String lastBranch = branch.getText();
        link.addListener(SWT.Modify, e -> {
            if(!lastBranch.isEmpty() && branch.getText().equals(lastBranch)) {
                branch.setText(""); // remembered for the previous link
            }
            changed();
        });
        branch.addListener(SWT.Modify, e -> changed());

        status = new Label(area, SWT.WRAP);
        GridDataFactory.fillDefaults().span(2, 1).grab(true, false).hint(640, SWT.DEFAULT).applyTo(status);

        table = new Table(area, SWT.CHECK | SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        GridDataFactory.fillDefaults().span(2, 1).grab(true, true).hint(640, 14 * table.getItemHeight()).applyTo(table);
        column("View", 320);
        column("Folder", 300);
        table.addListener(SWT.Selection, e -> updateButtons());

        Composite buttons = new Composite(area, SWT.NONE);
        GridLayoutFactory.fillDefaults().numColumns(2).equalWidth(true).applyTo(buttons);
        GridDataFactory.fillDefaults().span(2, 1).applyTo(buttons);
        all = tickButton(buttons, "Select all", true);
        none = tickButton(buttons, "Select none", false);

        changed();
        link.setFocus();
        link.selectAll();
        return area;
    }

    private Text field(Composite area, String label, String key) {
        new Label(area, SWT.NONE).setText(label);
        Text text = new Text(area, SWT.BORDER);
        GridDataFactory.fillDefaults().grab(true, false).applyTo(text);
        IEclipsePreferences preferences = preferences();
        text.setText(preferences == null ? "" : preferences.get(KEY + key, ""));
        return text;
    }

    private void column(String label, int width) {
        TableColumn column = new TableColumn(table, SWT.LEFT);
        column.setText(label);
        column.setWidth(width);
    }

    private Button tickButton(Composite parent, String label, boolean on) {
        Button button = new Button(parent, SWT.PUSH);
        button.setText(label);
        GridDataFactory.fillDefaults().applyTo(button);
        button.addListener(SWT.Selection, e -> {
            for(TableItem item : table.getItems()) {
                item.setChecked(on);
            }
            updateButtons();
        });
        return button;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, READ, "Read views", true);
        createButton(parent, IDialogConstants.OK_ID, "Next...", false);
        createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
        updateButtons();
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == READ) {
            read();
        }
        else {
            super.buttonPressed(buttonId);
        }
    }

    /** Another link or branch: the views listed are not its own. */
    private void changed() {
        show(null);
        status.setText("Paste the link of a repository holding a model published with coArchi (or an .archimate file), and press Read views.");
        updateButtons();
    }

    private void updateButtons() {
        all.setEnabled(!views.isEmpty());
        none.setEnabled(!views.isEmpty());
        if(getButton(READ) != null) {
            getButton(READ).setEnabled(!link.getText().isBlank());
            getButton(IDialogConstants.OK_ID).setEnabled(!ticked().isEmpty());
        }
    }

    private List<IDiagramModel> ticked() {
        List<IDiagramModel> ticked = new ArrayList<>();
        for(int i = 0; i < views.size(); i++) {
            if(table.getItem(i).getChecked()) {
                ticked.add(views.get(i));
            }
        }
        return ticked;
    }

    /** Lists the model's views, all ticked, in place of the previous model's. */
    private void show(RepositoryModel read) {
        if(model != null) {
            model.close();
        }
        model = read;
        views = read == null ? List.of() : read.views();
        table.removeAll();
        for(IDiagramModel view : views) {
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(0, view.getName() == null ? "" : view.getName());
            item.setText(1, ImportIntoModel.folderPath(view));
            item.setChecked(true);
        }
    }

    private void read() {
        String address = link.getText();
        String wantedBranch = branch.getText();
        QuickImport.Files[] files = new QuickImport.Files[1];
        if(!run(monitor -> files[0] = QuickImport.read(address, wantedBranch, monitor::subTask, monitor::isCanceled))) {
            return;
        }
        remember();
        GitFile.Folder folder = files[0].folder();
        String where = Repository.shortenRefName(folder.ref()) + " (commit " + folder.commit().substring(0, 8) + ")";
        Map<String, byte[]> contents = folder.files();
        boolean coArchi = files[0].archiFile() == null && RepositoryModel.isCoArchi(contents);
        String archiFile = coArchi ? null : files[0].archiFile() != null ? files[0].archiFile() : archiFile(RepositoryModel.archiFiles(contents));
        if(!coArchi && archiFile == null) {
            if(RepositoryModel.archiFiles(contents).isEmpty()) {
                MessageDialog.openInformation(getShell(), TITLE, "No model on " + where + ": it has neither a coArchi model (model/folder.xml) nor an .archimate file."
                        + " If the model is on another branch, type its name.");
            }
            return;
        }
        RepositoryModel[] read = new RepositoryModel[1];
        if(!run(monitor -> {
            monitor.subTask("Reading the views ...");
            read[0] = coArchi ? RepositoryModel.coArchi(contents) : RepositoryModel.archiFile(contents, archiFile);
        })) {
            return;
        }
        show(read[0]);
        status.setText((views.size() == 1 ? "1 view" : views.size() + " views") + " on " + where + (coArchi ? "" : ", in " + archiFile)
                + (views.isEmpty() ? "." : ". Tick those to import, then press Next to choose the model to import them into.")
                + String.join("", read[0].notes().stream().map(note -> "\n" + note).toList()));
        updateButtons();
        status.getParent().layout(true, true);
        if(!views.isEmpty()) {
            getShell().setDefaultButton(getButton(IDialogConstants.OK_ID));
        }
    }

    /** The only Archi file, the one the user picks, or null. */
    private String archiFile(List<String> paths) {
        if(paths.size() < 2) {
            return paths.isEmpty() ? null : paths.get(0);
        }
        ElementListSelectionDialog dialog = new ElementListSelectionDialog(getShell(), new LabelProvider());
        dialog.setTitle(TITLE);
        dialog.setMessage("The repository has " + paths.size() + " Archi files. Import the views of:");
        dialog.setElements(paths.toArray());
        dialog.setMultipleSelection(false);
        return dialog.open() == Window.OK && dialog.getFirstResult() instanceof String path ? path : null;
    }

    @FunctionalInterface
    private interface Work {
        void run(IProgressMonitor monitor) throws GitFile.GitFileException, GitSignIn.Cancelled, IOException;
    }

    /** Runs the work in the background behind a progress window; false when it failed (said to the user) or was cancelled. */
    private boolean run(Work work) {
        try {
            new ProgressMonitorDialog(getShell()).run(true, true, monitor -> {
                monitor.beginTask(TITLE, IProgressMonitor.UNKNOWN);
                try {
                    work.run(monitor);
                }
                catch(GitSignIn.Cancelled ex) {
                    throw new InterruptedException();
                }
                catch(GitFile.GitFileException | IOException ex) {
                    if(monitor.isCanceled()) {
                        throw new InterruptedException();
                    }
                    throw new InvocationTargetException(ex);
                }
                finally {
                    monitor.done();
                }
            });
            return true;
        }
        catch(InvocationTargetException ex) {
            ILog.of(QuickImportDialog.class).warn(TITLE + " failed", ex.getCause());
            MessageDialog.openError(getShell(), TITLE, String.valueOf(ex.getCause().getMessage()));
        }
        catch(InterruptedException ex) {
            // cancelled
        }
        return false;
    }

    @Override
    protected void okPressed() {
        chosen = ticked();
        super.okPressed();
    }

    private void remember() {
        IEclipsePreferences preferences = preferences();
        if(preferences == null) {
            return;
        }
        preferences.put(KEY + "link", link.getText().strip());
        preferences.put(KEY + "branch", branch.getText().strip());
        try {
            preferences.flush();
        }
        catch(Exception ex) {
            ILog.of(QuickImportDialog.class).warn("Could not save the Quick import fields", ex);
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
