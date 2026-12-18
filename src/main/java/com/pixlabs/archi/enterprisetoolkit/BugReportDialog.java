package com.pixlabs.archi.enterprisetoolkit;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/**
 * "Report a bug..." in the Archi Toolbox vX.Y.Z menu: asks what happened and opens a new GitHub
 * issue in the browser, filled in with it and the versions (see {@link BugReport}). Nothing is
 * sent from here: the issue exists once it is submitted on GitHub. The errors of Archi's log
 * can hold names of the model, so they are only added when ticked, and can be edited.
 * A report too long for an address goes through the clipboard.
 */
public final class BugReportDialog extends Dialog {

    private static final String TITLE = "Report a bug";
    private static final int COPY = IDialogConstants.CLIENT_ID + 1;

    private Text summary;
    private Text happened;
    private Text steps;
    private Button withErrors;
    private Text errors;

    public BugReportDialog(Shell parent) {
        super(parent);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE);
    }

    @Override
    protected boolean isResizable() {
        return true;
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        GridLayoutFactory.swtDefaults().applyTo(area);

        Label intro = new Label(area, SWT.WRAP);
        intro.setText("This opens a filled-in GitHub issue in your browser, to check and submit there (a GitHub account is needed). "
                + "Issues are public: leave out names and anything confidential.");
        GridDataFactory.fillDefaults().grab(true, false).hint(620, SWT.DEFAULT).applyTo(intro);

        label(area, "Summary:");
        summary = new Text(area, SWT.BORDER);
        GridDataFactory.fillDefaults().grab(true, false).applyTo(summary);
        label(area, "What happened, and what did you expect?");
        happened = multi(area, 90);
        label(area, "Steps to reproduce (optional):");
        steps = multi(area, 70);

        String found = BugReport.lastErrors();
        withErrors = new Button(area, SWT.CHECK);
        withErrors.setText(found.isEmpty() ? "No error of the plugin in Archi's log"
                : "Add the plugin's last errors from Archi's log (check them for names first)");
        withErrors.setEnabled(!found.isEmpty());
        if(!found.isEmpty()) {
            errors = multi(area, 110);
            errors.setFont(JFaceResources.getTextFont());
            errors.setText(found);
            errors.setEnabled(false);
            withErrors.addListener(SWT.Selection, e -> errors.setEnabled(withErrors.getSelection()));
        }

        label(area, "Also added:\n" + BugReport.versions());

        summary.addListener(SWT.Modify, e -> updateButtons());
        happened.addListener(SWT.Modify, e -> updateButtons());
        summary.setFocus();
        return area;
    }

    private static void label(Composite area, String text) {
        new Label(area, SWT.NONE).setText(text);
    }

    /** A text of several lines, where Tab goes to the next field. */
    private static Text multi(Composite area, int height) {
        Text text = new Text(area, SWT.MULTI | SWT.BORDER | SWT.V_SCROLL | SWT.WRAP);
        GridDataFactory.fillDefaults().grab(true, true).hint(620, height).applyTo(text);
        text.addListener(SWT.Traverse, e -> {
            if(e.detail == SWT.TRAVERSE_TAB_NEXT || e.detail == SWT.TRAVERSE_TAB_PREVIOUS) {
                e.doit = true;
            }
        });
        return text;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, COPY, "Copy report", false);
        createButton(parent, IDialogConstants.OK_ID, "Open on GitHub", true);
        createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
        updateButtons();
    }

    private void updateButtons() {
        boolean ready = !summary.getText().isBlank() && !happened.getText().isBlank();
        for(int id : new int[] {COPY, IDialogConstants.OK_ID}) {
            if(getButton(id) != null) {
                getButton(id).setEnabled(ready);
            }
        }
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == COPY) {
            copy(summary.getText().strip() + "\n\n" + body());
        }
        else {
            super.buttonPressed(buttonId);
        }
    }

    private String body() {
        return BugReport.body(happened.getText(), steps.getText(), withErrors.getSelection() ? errors.getText() : null);
    }

    @Override
    protected void okPressed() {
        String body = body();
        String url = BugReport.url(summary.getText(), body);
        if(url.length() > BugReport.MAX_URL) {
            copy(body);
            MessageDialog.openInformation(getShell(), TITLE, "The report is too long to fill in by itself, so it was copied: "
                    + "paste it into the issue's description on GitHub.");
            url = BugReport.url(summary.getText(), "(paste the report here)");
        }
        if(url.length() > BugReport.MAX_URL) { // a very long summary
            url = BugReport.REPOSITORY + "/issues/new";
        }
        if(!Program.launch(url)) {
            MessageDialog.openError(getShell(), TITLE, "The browser could not be opened. Use Copy report, and paste it into a new issue at\n"
                    + BugReport.REPOSITORY + "/issues");
            return; // keeps what was typed
        }
        super.okPressed();
    }

    private void copy(String text) {
        Clipboard clipboard = new Clipboard(getShell().getDisplay());
        try {
            clipboard.setContents(new Object[] {text}, new Transfer[] {TextTransfer.getInstance()});
        }
        finally {
            clipboard.dispose();
        }
    }
}
