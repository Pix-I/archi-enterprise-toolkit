package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.ui.ArchiLabelProvider;
import com.archimatetool.model.IArchimateElement;
import com.pixlabs.archi.enterprisetoolkit.connectors.SyncHandler;

/**
 * "Check properties" in the Archi Toolbox submenu: lists the selected elements
 * (or the elements on a view or in a folder) that have a combination of properties
 * listed in config/model/properties/incompatible-properties.json (see {@link IncompatibleProperties}).
 * The model is not changed.
 */
public class CheckPropertiesHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);

        IncompatibleProperties incompatible;
        try {
            incompatible = IncompatibleProperties.get();
        }
        catch(Exception ex) {
            ILog.of(CheckPropertiesHandler.class).error("Could not read the incompatible properties", ex);
            MessageDialog.openError(shell, "Check properties", "Could not read the incompatible properties:\n" + ex.getMessage());
            return null;
        }
        if(incompatible.isEmpty()) {
            MessageDialog.openInformation(shell, "Check properties", "No incompatible properties are configured (config/model/properties/incompatible-properties.json).");
            return null;
        }

        Set<IArchimateElement> elements = SyncHandler.elements(HandlerUtil.getCurrentSelection(event));
        if(elements.isEmpty()) {
            MessageDialog.openInformation(shell, "Check properties", "Select elements, a view, or a folder with elements.");
            return null;
        }
        List<IncompatibleProperties.Finding> findings = incompatible.check(elements);
        new ResultsDialog(shell, summary(elements.size(), findings), details(findings)).open();
        return null;
    }

    static String summary(int checked, List<IncompatibleProperties.Finding> findings) {
        long elements = findings.stream().map(IncompatibleProperties.Finding::element).distinct().count();
        return checked + (checked == 1 ? " element" : " elements") + " checked: "
                + (elements == 0 ? "no incompatible properties found."
                        : elements + (elements == 1 ? " has" : " have") + " incompatible properties.");
    }

    static String details(List<IncompatibleProperties.Finding> findings) {
        StringBuilder out = new StringBuilder();
        IArchimateElement previous = null;
        for(IncompatibleProperties.Finding finding : findings) {
            if(finding.element() != previous) {
                if(previous != null) {
                    out.append('\n');
                }
                out.append(ArchiLabelProvider.INSTANCE.getLabel(finding.element())).append(" (")
                   .append(ArchiLabelProvider.INSTANCE.getDefaultName(finding.element().eClass())).append(")\n");
                previous = finding.element();
            }
            IncompatibleProperties.Combination combination = finding.combination();
            out.append("  Combination ").append(combination.number()).append(": ")
               .append(String.join(" + ", combination.properties().stream().map(Object::toString).toList())).append('\n');
            if(combination.reason() != null && !combination.reason().isEmpty()) {
                out.append("    ").append(combination.reason()).append('\n');
            }
        }
        return out.toString();
    }

    /** The results; the text can be selected and copied. */
    private static class ResultsDialog extends Dialog {

        private final String summary;
        private final String details;

        ResultsDialog(Shell parent, String summary, String details) {
            super(parent);
            this.summary = summary;
            this.details = details;
            setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
        }

        @Override
        protected void configureShell(Shell shell) {
            super.configureShell(shell);
            shell.setText("Check properties");
        }

        @Override
        protected Control createDialogArea(Composite parent) {
            Composite area = (Composite)super.createDialogArea(parent);
            area.setLayout(new GridLayout(1, false));
            Label label = new Label(area, SWT.WRAP);
            label.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
            label.setText(summary);
            if(!details.isEmpty()) {
                Text text = new Text(area, SWT.MULTI | SWT.READ_ONLY | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
                text.setFont(JFaceResources.getTextFont());
                GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
                data.widthHint = 800;
                data.heightHint = 400;
                text.setLayoutData(data);
                text.setText(details);
            }
            return area;
        }

        @Override
        protected void createButtonsForButtonBar(Composite parent) {
            createButton(parent, IDialogConstants.OK_ID, IDialogConstants.CLOSE_LABEL, true);
        }
    }
}
