package com.pixlabs.archi.enterprisetoolkit.model;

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

import com.archimatetool.editor.ui.ArchiLabelProvider;
import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateRelationship;

/** Shows the outcome of "Validate" per view. The text can be selected and copied. */
class RulesResultsDialog extends Dialog {

    private final List<ConnectionRules.ViewResult> results;
    private final String diagramType;

    RulesResultsDialog(Shell parent, String diagramType, List<ConnectionRules.ViewResult> results) {
        super(parent);
        this.diagramType = diagramType;
        this.results = results;
        setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(CheckRulesHandler.TITLE + ": " + diagramType);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        Label summary = new Label(area, SWT.WRAP);
        summary.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        summary.setText(summary(diagramType, results));

        Text text = new Text(area, SWT.MULTI | SWT.READ_ONLY | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
        text.setFont(JFaceResources.getTextFont());
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 900;
        data.heightHint = 460;
        text.setLayoutData(data);
        text.setText(details(results));
        return area;
    }

    static String summary(String diagramType, List<ConnectionRules.ViewResult> results) {
        long notAllowed = results.stream().mapToLong(r -> r.with(ConnectionRules.Allowed.NO).size()).sum();
        long exceptions = results.stream().mapToLong(r -> r.with(ConnectionRules.Allowed.EXCEPTION).size()).sum();
        long allowed = results.stream().mapToLong(r -> r.with(ConnectionRules.Allowed.YES).size()).sum();
        long notCovered = results.stream().mapToLong(r -> r.notCovered().size()).sum();

        StringBuilder out = new StringBuilder();
        out.append(results.size()).append(results.size() == 1 ? " view" : " views")
           .append(" validated as \"").append(diagramType).append("\": ")
           .append(notAllowed).append(" not allowed, ")
           .append(exceptions).append(exceptions == 1 ? " exception, " : " exceptions, ")
           .append(allowed).append(" allowed, ")
           .append(notCovered).append(" not covered by a rule.");
        return out.toString();
    }

    static String details(List<ConnectionRules.ViewResult> results) {
        StringBuilder out = new StringBuilder();
        for(ConnectionRules.ViewResult result : results) {
            out.append(result.view().getName()).append('\n');
            if(result.findings().isEmpty()) {
                out.append("  No connections between elements.\n");
            }
            append(out, "NOT ALLOWED ", result.with(ConnectionRules.Allowed.NO));
            append(out, "EXCEPTION   ", result.with(ConnectionRules.Allowed.EXCEPTION));
            append(out, "NOT COVERED ", result.notCovered());
            append(out, "ALLOWED     ", result.with(ConnectionRules.Allowed.YES));
            out.append('\n');
        }
        return out.toString();
    }

    private static void append(StringBuilder out, String tag, List<ConnectionRules.Finding> findings) {
        for(ConnectionRules.Finding finding : findings) {
            IArchimateRelationship relationship = finding.relationship();
            out.append("  ").append(tag).append(label(relationship.getSource()))
               .append("  -[").append(ArchiLabelProvider.INSTANCE.getDefaultName(relationship.eClass())).append("]->  ")
               .append(label(relationship.getTarget())).append('\n');
            if(finding.rule() != null) {
                out.append("              rule ").append(finding.rule().number());
                if(finding.rule().reason() != null && !finding.rule().reason().isEmpty()) {
                    out.append(": ").append(finding.rule().reason());
                }
                out.append('\n');
            }
        }
    }

    private static String label(IArchimateConcept concept) {
        return ArchiLabelProvider.INSTANCE.getLabel(concept) + " (" + ArchiLabelProvider.INSTANCE.getDefaultName(concept.eClass()) + ")";
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IDialogConstants.OK_ID, IDialogConstants.CLOSE_LABEL, true);
    }
}
