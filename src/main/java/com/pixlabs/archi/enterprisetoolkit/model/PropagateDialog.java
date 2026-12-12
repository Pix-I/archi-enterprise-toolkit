package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;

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

import com.pixlabs.archi.enterprisetoolkit.model.PropertyPropagation.Change;

/**
 * The summary shown before Propagate properties changes anything: one row per element and
 * property, with its value now, the new value, and the elements the new values came from.
 * "Set properties" applies them all; Cancel changes nothing.
 */
class PropagateDialog extends Dialog {

    private static final String[] COLUMNS = { "Element", "Property", "Now", "New", "From" };
    private static final int[] WIDTHS = { 290, 120, 150, 200, 240 };

    private final List<Change> changes;

    PropagateDialog(Shell parent, List<Change> changes) {
        super(parent);
        this.changes = changes;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(PropagatePropertiesHandler.TITLE);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));
        Label intro = new Label(area, SWT.WRAP);
        intro.setText(summary(changes));
        intro.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Table table = new Table(area, SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL | SWT.H_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 1000;
        data.heightHint = Math.min(420, 60 + 22 * changes.size());
        table.setLayoutData(data);
        for(int i = 0; i < COLUMNS.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(COLUMNS[i]);
            column.setWidth(WIDTHS[i]);
        }
        for(Change change : changes) {
            new TableItem(table, SWT.NONE).setText(row(change));
        }
        return area;
    }

    static String summary(List<Change> changes) {
        long elements = changes.stream().map(Change::element).distinct().count();
        return elements + (elements == 1 ? " element gets" : " elements get") + " new values. "
                + "Values already there are kept; Edit > Undo reverts it all.";
    }

    static String[] row(Change change) {
        return new String[] {
                RuleFixes.label(change.element()),
                change.property(),
                change.before() == null ? "(none)" : change.before(),
                change.after(),
                String.join(", ", change.from().stream().map(e -> e.getName() == null ? "" : e.getName()).sorted().toList()) };
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IDialogConstants.OK_ID, "Set properties", true);
        createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
    }
}
