package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IDiagramModelArchimateObject;

/**
 * Apply template (technology stacks): asks which element drawn on the open view, of a type
 * the stack fits, the template is applied to (it stands for {source}).
 */
final class TemplateComponentDialog extends Dialog {

    private final String template;
    private final List<IArchimateElement> elements;
    private Table table;
    private IArchimateElement chosen;

    private TemplateComponentDialog(Shell shell, String template, List<IArchimateElement> elements) {
        super(shell);
        this.template = template;
        this.elements = elements;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    /** The elements drawn on the view whose type is one of the types, each once, sorted by name. */
    static List<IArchimateElement> candidates(IArchimateDiagramModel view, List<EClass> types) {
        List<IArchimateElement> result = new ArrayList<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                    && types.contains(figure.getArchimateElement().eClass()) && !result.contains(figure.getArchimateElement())) {
                result.add(figure.getArchimateElement());
            }
        }
        result.sort((a, b) -> name(a).compareToIgnoreCase(name(b)));
        return result;
    }

    /** Asks which of the elements; null when cancelled. */
    static IArchimateElement ask(Shell shell, String template, List<IArchimateElement> elements) {
        TemplateComponentDialog dialog = new TemplateComponentDialog(shell, template, elements);
        return dialog.open() == OK ? dialog.chosen : null;
    }

    private static String name(IArchimateElement element) {
        return element.getName() == null || element.getName().isBlank() ? "(no name)" : element.getName().strip();
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Apply template " + template);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));
        new Label(area, SWT.WRAP).setText("Which element on the view should \"" + template + "\" be applied to?");
        table = new Table(area, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION | SWT.V_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 460;
        data.heightHint = 260;
        table.setLayoutData(data);
        String[] headers = {"Name", "Type"};
        int[] widths = {280, 160};
        for(int i = 0; i < headers.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(headers[i]);
            column.setWidth(widths[i]);
        }
        for(IArchimateElement element : elements) {
            new TableItem(table, SWT.NONE).setText(new String[] {name(element), TemplateListDialog.label(element.eClass())});
        }
        table.select(0);
        table.addListener(SWT.Selection, e -> update());
        table.addListener(SWT.DefaultSelection, e -> okPressed());
        return area;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        super.createButtonsForButtonBar(parent);
        getButton(IDialogConstants.OK_ID).setText("Apply");
        update();
    }

    private void update() {
        if(getButton(IDialogConstants.OK_ID) != null) {
            getButton(IDialogConstants.OK_ID).setEnabled(table.getSelectionIndex() >= 0);
        }
    }

    @Override
    protected void okPressed() {
        if(table.getSelectionIndex() < 0) {
            return;
        }
        chosen = elements.get(table.getSelectionIndex());
        super.okPressed();
    }
}
