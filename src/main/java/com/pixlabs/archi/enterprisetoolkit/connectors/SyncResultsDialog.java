package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.List;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/** Shows the properties Sync wrote, then what each call returned. The text can be selected and copied. */
class SyncResultsDialog extends Dialog {

    /** How much of each response body to show. */
    private static final int BODY_PREVIEW = 400;

    private final String source;
    private final List<RepositoryConnector.Result> results;
    private final int elements;
    private final int skipped;
    private final String stopped;
    private final String written;

    SyncResultsDialog(Shell parent, String source, List<RepositoryConnector.Result> results, int elements, int skipped, String stopped,
            String written) {
        super(parent);
        this.source = source;
        this.results = results;
        this.elements = elements;
        this.skipped = skipped;
        this.stopped = stopped;
        this.written = written == null ? "" : written;
        setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Sync results");
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        long ok = results.stream().filter(RepositoryConnector.Result::ok).count();
        Label summary = new Label(area, SWT.WRAP);
        summary.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        summary.setText(summary(ok));

        Text text = new Text(area, SWT.MULTI | SWT.READ_ONLY | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
        text.setFont(JFaceResources.getTextFont());
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 900;
        data.heightHint = 460;
        text.setLayoutData(data);
        text.setText(details());
        return area;
    }

    private String summary(long ok) {
        StringBuilder out = new StringBuilder();
        out.append(results.size()).append(results.size() == 1 ? " call" : " calls").append(" to ").append(source)
           .append(" for ").append(elements).append(elements == 1 ? " element: " : " elements: ")
           .append(ok).append(" succeeded, ").append(results.size() - ok).append(" failed.");
        if(skipped > 0) {
            out.append(" ").append(skipped).append(skipped == 1 ? " element was" : " elements were").append(" skipped (type not in the connector).");
        }
        if(stopped != null) {
            out.append("\n").append(stopped).append(".");
        }
        return out.toString();
    }

    private String details() {
        StringBuilder out = new StringBuilder();
        if(!written.isEmpty()) {
            out.append("Properties written (Edit > Undo reverts them):\n").append(written.indent(2)).append('\n');
        }
        for(RepositoryConnector.Result result : results) {
            out.append(result.ok() ? "OK    " : "FAIL  ").append(SyncHandler.label(result.element())).append('\n');
            if(result.uri() != null) {
                out.append("      GET ").append(result.uri()).append('\n');
            }
            if(result.error() != null) {
                out.append("      Error: ").append(result.error()).append('\n');
            }
            else {
                out.append("      HTTP ").append(result.status());
                String body = result.body() == null ? "" : result.body().strip().replaceAll("\\s+", " ");
                if(!body.isEmpty()) {
                    out.append("  ").append(body.length() > BODY_PREVIEW ? body.substring(0, BODY_PREVIEW) + " ..." : body);
                }
                out.append('\n');
            }
            out.append('\n');
        }
        return out.toString();
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IDialogConstants.OK_ID, IDialogConstants.CLOSE_LABEL, true);
    }
}
