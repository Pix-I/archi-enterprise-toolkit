package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.File;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.model.IEditorModelManager;

/**
 * Help! My project won't load (menu bar > Archi Toolbox vX.Y.Z): explains what can stop Archi opening a model,
 * asks for the file, repairs it into a fixed copy with {@link ModelRepair}, lists what was
 * fixed and opens the copy in Archi.
 */
public class RepairModelHandler extends AbstractHandler {

    static final String TITLE = "Help! My project won't load";

    static final String EXPLANATION = """
            Archi refuses to open a model when its file is inconsistent, most often after a \
            merge, a copy-paste between files, a sync tool or a hand edit:

            • Unresolved references: something points to an object the model doesn't have \
            (a relationship whose source was deleted, a figure for a missing element, a \
            connection for a missing relationship...). Archi says "Unresolved reference" or \
            "could not be resolved".
            • Duplicate ids: two objects share the same id.

            Choose the model that won't open. A fixed copy is saved next to it, named \
            "<name> (fixed).archimate", and opened in Archi; the original is not changed. \
            Models saved with images (archives) are fixed too, their images kept.

            What can't be fixed automatically: a file cut short or damaged (not valid XML).""";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        if(new ExplainDialog(shell).open() != Dialog.OK) {
            return null;
        }
        FileDialog files = new FileDialog(shell, SWT.OPEN);
        files.setText(TITLE + ": the model that won't open");
        files.setFilterExtensions(new String[] { "*.archimate", "*.*" });
        files.setFilterNames(new String[] { "Archi models (*.archimate)", "All files" });
        String path = files.open();
        if(path == null) {
            return null;
        }
        File file = new File(path);
        ModelRepair.Result[] result = new ModelRepair.Result[1];
        Exception[] failure = new Exception[1];
        BusyIndicator.showWhile(shell.getDisplay(), () -> {
            try {
                result[0] = ModelRepair.repair(file);
            }
            catch(Exception ex) {
                failure[0] = ex;
            }
        });
        if(failure[0] != null) {
            MessageDialog.openError(shell, TITLE, "\"" + file.getName() + "\" could not be repaired.\n\n" + failure[0].getMessage());
            return null;
        }
        if(!result[0].changed()) {
            if(MessageDialog.openQuestion(shell, TITLE, "\"" + file.getName() + "\" has no unresolved reference and no duplicate id"
                    + (result[0].archive() ? " (it is a model saved with images)" : "") + ": nothing to fix.\n\n"
                    + "The problem is something else: Archi's message when opening it says what. Open it in Archi now to see that message?")) {
                open(shell, file);
            }
            return null;
        }
        if(new ReportDialog(shell, file, result[0]).open() == Dialog.OK) {
            open(shell, result[0].fixed());
        }
        return null;
    }

    private static void open(Shell shell, File file) {
        try {
            IEditorModelManager.INSTANCE.openModel(file);
        }
        catch(RuntimeException ex) {
            MessageDialog.openError(shell, TITLE, "Archi could not open \"" + file.getName() + "\": " + ex.getMessage());
        }
    }

    /** The explanation, with Choose the model... and Cancel. */
    static class ExplainDialog extends Dialog {
        ExplainDialog(Shell shell) {
            super(shell);
        }

        @Override
        protected void configureShell(Shell shell) {
            super.configureShell(shell);
            shell.setText(TITLE);
        }

        @Override
        protected Control createDialogArea(Composite parent) {
            Composite area = (Composite)super.createDialogArea(parent);
            Label label = new Label(area, SWT.WRAP);
            label.setText(EXPLANATION);
            GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
            data.widthHint = convertWidthInCharsToPixels(80);
            label.setLayoutData(data);
            return area;
        }

        @Override
        protected void createButtonsForButtonBar(Composite parent) {
            createButton(parent, IDialogConstants.OK_ID, "Choose the model...", true);
            createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
        }
    }

    /** What was fixed, with Open in Archi and Close. */
    static class ReportDialog extends Dialog {
        private final File file;
        private final ModelRepair.Result result;

        ReportDialog(Shell shell, File file, ModelRepair.Result result) {
            super(shell);
            this.file = file;
            this.result = result;
            setShellStyle(getShellStyle() | SWT.RESIZE);
        }

        @Override
        protected void configureShell(Shell shell) {
            super.configureShell(shell);
            shell.setText(TITLE);
        }

        @Override
        protected Control createDialogArea(Composite parent) {
            Composite area = (Composite)super.createDialogArea(parent);
            ((GridLayout)area.getLayout()).numColumns = 1;
            Label label = new Label(area, SWT.WRAP);
            int n = result.fixes().size();
            label.setText(n + (n == 1 ? " problem" : " problems") + " fixed in \"" + file.getName() + "\". The fixed copy is saved as\n"
                    + result.fixed().getAbsolutePath() + "\n\nThe original is not changed. What was fixed:");
            GridData labelData = new GridData(SWT.FILL, SWT.TOP, true, false);
            labelData.widthHint = convertWidthInCharsToPixels(100);
            label.setLayoutData(labelData);
            Text text = new Text(area, SWT.MULTI | SWT.READ_ONLY | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
            text.setText("• " + String.join("\n• ", result.fixes()));
            GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
            data.widthHint = convertWidthInCharsToPixels(100);
            data.heightHint = convertHeightInCharsToPixels(Math.min(18, Math.max(5, n + 1)));
            text.setLayoutData(data);
            Label after = new Label(area, SWT.WRAP);
            after.setText("Check the views listed above once it is open: removed figures and connections may need redrawing.");
            after.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
            return area;
        }

        @Override
        protected void createButtonsForButtonBar(Composite parent) {
            createButton(parent, IDialogConstants.OK_ID, "Open in Archi", true);
            createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CLOSE_LABEL, false);
        }
    }
}
