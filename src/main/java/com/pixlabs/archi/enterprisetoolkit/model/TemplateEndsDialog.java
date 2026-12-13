package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IDiagramModelArchimateObject;

/**
 * Asks which elements stand for {source} (and {target}) when a template is imported: a
 * list of the model's elements of the type (those on the view first), or a typed name for
 * a new one.
 */
final class TemplateEndsDialog extends Dialog {

    private final String template;
    private final IArchimateDiagramModel view;
    private final EClass sourceType;
    private final EClass targetType;
    private Combo source;
    private Combo target;
    private String sourceName;
    private String targetName;

    TemplateEndsDialog(Shell shell, String template, IArchimateDiagramModel view, EClass sourceType, EClass targetType) {
        super(shell);
        this.template = template;
        this.view = view;
        this.sourceType = sourceType;
        this.targetType = targetType;
    }

    String sourceName() {
        return sourceName;
    }

    String targetName() {
        return targetName;
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Import " + template);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(2, false));
        Label note = new Label(area, SWT.WRAP);
        note.setText("Pick an element of the model, or type a name to create one.");
        note.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1));
        source = combo(area, "{source} (" + TemplateListDialog.label(sourceType) + "):", sourceType);
        if(targetType != null) {
            target = combo(area, "{target} (" + TemplateListDialog.label(targetType) + "):", targetType);
        }
        return area;
    }

    private Combo combo(Composite area, String label, EClass type) {
        new Label(area, SWT.NONE).setText(label);
        Combo combo = new Combo(area, SWT.DROP_DOWN);
        GridData data = new GridData(SWT.FILL, SWT.CENTER, true, false);
        data.widthHint = 320;
        combo.setLayoutData(data);
        combo.setItems(names(type).toArray(String[]::new));
        combo.setVisibleItemCount(15);
        combo.addModifyListener(e -> update());
        return combo;
    }

    /** The names of the model's elements of the type: those on the view first, then the others, each sorted. */
    private List<String> names(EClass type) {
        TreeSet<String> onView = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                    && figure.getArchimateElement().eClass() == type && figure.getArchimateElement().getName() != null) {
                onView.add(figure.getArchimateElement().getName().strip());
            }
        }
        TreeSet<String> others = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for(var it = view.getArchimateModel().eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement element && element.eClass() == type && element.getName() != null
                    && !onView.contains(element.getName().strip())) {
                others.add(element.getName().strip());
            }
        }
        List<String> names = new ArrayList<>(onView);
        names.addAll(others);
        names.removeIf(String::isBlank);
        return names;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        super.createButtonsForButtonBar(parent);
        getButton(IDialogConstants.OK_ID).setText("Import");
        update();
    }

    private void update() {
        if(getButton(IDialogConstants.OK_ID) != null) {
            getButton(IDialogConstants.OK_ID).setEnabled(!source.getText().isBlank() && (target == null || !target.getText().isBlank()));
        }
    }

    @Override
    protected void okPressed() {
        sourceName = source.getText().strip();
        targetName = target == null ? null : target.getText().strip();
        super.okPressed();
    }
}
