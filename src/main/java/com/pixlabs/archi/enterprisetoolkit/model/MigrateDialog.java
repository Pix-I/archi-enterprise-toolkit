package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateRelationship;
import com.pixlabs.archi.enterprisetoolkit.model.Migrate.Attached;
import com.pixlabs.archi.enterprisetoolkit.model.Migrate.Option;

/**
 * Migrate...: the new technology stack of the component, and whether everything attached to it
 * moves (the component itself changes) or only the ticked ones (to a new component). Migrate is
 * off, with the reason, until the choices make sense.
 */
final class MigrateDialog extends Dialog {

    static final String TITLE = "Migrate";
    private static final int WIDTH = 680;

    private final IArchimateElement component;
    private final List<Option> options;
    private final List<Attached> attached;
    private final String name;

    private Combo stack;
    private Label sets;
    private Button all;
    private Button selected;
    private Table table;
    private Text newName;
    private Label message;
    /** The name as the user typed it; until then it follows the stack. */
    private boolean nameTyped;
    private boolean filling;
    private Migrate.Option chosen;
    private List<Attached> ticked;
    private String chosenName;

    MigrateDialog(Shell shell, IArchimateElement component, List<Option> options) {
        super(shell);
        this.component = component;
        this.options = options;
        this.attached = Migrate.attached(component);
        this.name = component.getName() == null || component.getName().isBlank() ? "(no name)" : component.getName().strip();
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE + " - " + name);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        GridLayout layout = (GridLayout)area.getLayout();
        layout.numColumns = 2;
        String current = Migrate.current(component);
        new Label(area, SWT.NONE).setText("Current technology stack:");
        new Label(area, SWT.NONE).setText(current.isEmpty() ? "none" : text(current));
        new Label(area, SWT.NONE).setText("New technology stack:");
        stack = new Combo(area, SWT.DROP_DOWN);
        stack.setItems(options.stream().map(Option::label).toArray(String[]::new));
        stack.setVisibleItemCount(15);
        stack.setToolTipText("The technology stack templates that fit the component, then the stacks its model uses; another one can be typed");
        stack.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        stack.addListener(SWT.Modify, e -> update());
        sets = wrapped(area);

        all = new Button(area, SWT.RADIO);
        all.setText(attached.isEmpty() ? "The component (nothing is attached to it)" : attached.size() == 1 ? "The attached component" : "All " + attached.size() + " attached components");
        all.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        all.setSelection(true);
        all.addListener(SWT.Selection, e -> update());
        indented(area).setText(text("\"" + name + "\" itself changes to the new stack, in place, so everything attached to it now uses the new one."));

        selected = new Button(area, SWT.RADIO);
        selected.setText("Only the selected ones");
        selected.setEnabled(!attached.isEmpty());
        selected.addListener(SWT.Selection, e -> update());
        selected.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        indented(area).setText(text("A new component on the new stack takes over the relationships of the ticked ones, and is drawn next to \"" + name
                + "\", which stays as it is with the others."));

        table = new Table(area, SWT.BORDER | SWT.CHECK | SWT.FULL_SELECTION | SWT.V_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        GridData tableData = new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1);
        tableData.horizontalIndent = 20;
        tableData.heightHint = 180;
        tableData.widthHint = WIDTH;
        table.setLayoutData(tableData);
        column("Attached", 260);
        column("Type", 160);
        column("Relationships", 240);
        table.setToolTipText("→ from \"" + name + "\", ← to \"" + name + "\"");
        for(Attached each : attached) {
            TableItem item = new TableItem(table, SWT.NONE);
            boolean link = each.concept() instanceof IArchimateRelationship;
            String label = each.concept().getName() == null ? "" : each.concept().getName().strip();
            item.setText(0, link ? ends((IArchimateRelationship)each.concept(), label) : label.isEmpty() ? "(no name)" : label);
            item.setText(1, RuleFixes.type(each.concept().eClass()) + (link ? " relationship" : ""));
            item.setText(2, each.relationships().stream().map(r -> (r.getSource() == component ? "→ " : "← ") + RuleFixes.type(r.eClass())
                    + (r.getName() == null || r.getName().isBlank() ? "" : " \"" + r.getName().strip() + "\"")).collect(Collectors.joining(", ")));
            item.setData(each);
        }
        table.addListener(SWT.Selection, e -> {
            if(e.detail == SWT.CHECK) {
                update();
            }
        });
        Label nameLabel = new Label(area, SWT.NONE);
        nameLabel.setText("Name of the new component:");
        GridData labelData = new GridData();
        labelData.horizontalIndent = 20;
        nameLabel.setLayoutData(labelData);
        newName = new Text(area, SWT.BORDER | SWT.SINGLE);
        newName.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        newName.addListener(SWT.Modify, e -> {
            if(!filling) {
                nameTyped = !newName.getText().isBlank();
                update();
            }
        });
        wrapped(area).setText("What is attached keeps its own properties and technology stack: only the component it is attached to changes."
                + (component.getSourceRelationships().stream().anyMatch(r -> r.getTarget() == component)
                        ? " The component's relationships to itself stay with the old one." : "")
                + " Edit > Undo reverts it all.");
        message = wrapped(area);
        return area;
    }

    private static String ends(IArchimateRelationship relationship, String label) {
        return (label.isEmpty() ? "" : label + ": ") + named(relationship.getSource()) + " → " + named(relationship.getTarget());
    }

    private static String named(com.archimatetool.model.IArchimateConcept concept) {
        return concept == null || concept.getName() == null || concept.getName().isBlank() ? "(no name)" : concept.getName().strip();
    }

    private void column(String title, int width) {
        TableColumn column = new TableColumn(table, SWT.LEFT);
        column.setText(title);
        column.setWidth(width);
    }

    private static Label wrapped(Composite area) {
        Label label = new Label(area, SWT.WRAP);
        GridData data = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        data.widthHint = WIDTH;
        label.setLayoutData(data);
        return label;
    }

    private static Label indented(Composite area) {
        Label label = wrapped(area);
        ((GridData)label.getLayoutData()).horizontalIndent = 20;
        ((GridData)label.getLayoutData()).widthHint = WIDTH - 20;
        return label;
    }

    /** '&' marks a mnemonic in labels. */
    private static String text(String text) {
        return text.replace("&", "&&");
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IDialogConstants.OK_ID, TITLE, true);
        createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
        update();
    }

    /** Reads the choices, says what they do, and why they can't be done. */
    private void update() {
        if(getButton(IDialogConstants.OK_ID) == null) {
            return; // still being made
        }
        chosen = Migrate.option(stack.getText(), options);
        boolean some = selected.getSelection();
        table.setEnabled(some);
        newName.setEnabled(some);
        if(!nameTyped) {
            filling = true;
            newName.setText(chosen == null ? "" : Migrate.newName(component, chosen));
            filling = false;
        }
        ticked = null;
        if(some) {
            ticked = new ArrayList<>();
            for(TableItem item : table.getItems()) {
                if(item.getChecked()) {
                    ticked.add((Attached)item.getData());
                }
            }
        }
        chosenName = newName.getText();
        String problem = Migrate.problem(component, chosen, ticked, chosenName);
        String properties = "";
        if(chosen != null) {
            try {
                properties = "Sets " + Migrate.changes(component, chosen).entrySet().stream().map(c -> c.getKey() + " = " + c.getValue())
                        .collect(Collectors.joining(", ")) + ". Its other properties stay.";
            }
            catch(RuntimeException ex) {
                problem = ex.getMessage();
            }
        }
        sets.setText(text(properties));
        message.setText(text(problem != null ? problem : ticked != null && ticked.size() == attached.size()
                ? "Everything attached is ticked: \"" + name + "\" stays, with nothing attached to it." : ""));
        getButton(IDialogConstants.OK_ID).setEnabled(problem == null);
        getShell().layout(true, true);
    }

    /** What was chosen, once the window is closed with Migrate. */
    Migrate.Planned plan() {
        return ticked == null ? Migrate.all(component, chosen) : Migrate.selected(component, chosen, ticked, chosenName);
    }
}
