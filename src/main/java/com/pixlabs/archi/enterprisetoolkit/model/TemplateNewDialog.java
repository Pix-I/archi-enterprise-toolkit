package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
import org.eclipse.swt.widgets.Text;

/**
 * Import source element (technology stacks): the new element that fits the stack. Asks its name,
 * its type when the stack fits several, and the value of each matching rule listing several
 * (the first by default). The element gets every matching rule as a property.
 */
final class TemplateNewDialog extends Dialog {

    private final TemplateListDialog.Row row;
    private Text source;
    private Combo type;
    private final Map<String, Combo> choices = new LinkedHashMap<>();

    private String sourceName;
    private EClass sourceType;
    private final Map<String, String> properties = new LinkedHashMap<>();

    TemplateNewDialog(Shell shell, TemplateListDialog.Row row) {
        super(shell);
        this.row = row;
    }

    String sourceName() {
        return sourceName;
    }

    EClass sourceType() {
        return sourceType;
    }

    /** The properties the new {source} gets: the stack's matching rules, with the values chosen. */
    Map<String, String> properties() {
        return properties;
    }

    /** The values of a rule: its comma-separated items. */
    static List<String> values(String value) {
        List<String> values = new ArrayList<>();
        for(String item : (value == null ? "" : value).split(",")) {
            // "default" (fits when the property isn't given) is no value to set
            if(!item.isBlank() && !item.strip().equalsIgnoreCase(Channels.DEFAULT) && !values.contains(item.strip())) {
                values.add(item.strip());
            }
        }
        return values;
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Import source element " + row.cells()[0]);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(2, false));
        Label note = new Label(area, SWT.WRAP);
        note.setText("A new element is created on the open view, fitting the stack's matching rules (its type, and each rule as a property).");
        GridData noteData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        noteData.widthHint = 420;
        note.setLayoutData(noteData);

        if(row.types().size() > 1) {
            new Label(area, SWT.NONE).setText("Type:");
            type = new Combo(area, SWT.READ_ONLY);
            type.setItems(row.types().stream().map(TemplateListDialog::label).toArray(String[]::new));
            int index = row.types().indexOf(row.sourceType());
            type.select(Math.max(index, 0));
            type.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        }
        source = text(area, row.types().size() > 1 ? "Name:" : TemplateListDialog.label(row.sourceType()) + " name:");
        for(Patterns.Match m : row.rules()) {
            List<String> values = values(m.value());
            if(values.size() > 1 && !choices.containsKey(m.key())) {
                new Label(area, SWT.NONE).setText(m.key() + ":");
                Combo combo = new Combo(area, SWT.READ_ONLY);
                combo.setItems(values.toArray(String[]::new));
                combo.select(0);
                combo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
                choices.put(m.key(), combo);
            }
        }
        return area;
    }

    private Text text(Composite area, String label) {
        new Label(area, SWT.NONE).setText(label);
        Text text = new Text(area, SWT.BORDER);
        GridData data = new GridData(SWT.FILL, SWT.CENTER, true, false);
        data.widthHint = 280;
        text.setLayoutData(data);
        text.addModifyListener(e -> update());
        return text;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        super.createButtonsForButtonBar(parent);
        getButton(IDialogConstants.OK_ID).setText("Import");
        update();
    }

    private void update() {
        if(getButton(IDialogConstants.OK_ID) != null) {
            getButton(IDialogConstants.OK_ID).setEnabled(!source.getText().isBlank());
        }
    }

    @Override
    protected void okPressed() {
        sourceName = source.getText().strip();
        sourceType = type == null ? row.sourceType() : row.types().get(type.getSelectionIndex());
        properties.clear();
        properties.putAll(properties(row.rules(), choices.entrySet().stream()
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, e -> e.getValue().getText()))));
        super.okPressed();
    }

    /** The properties for the rules: a rule's value, or the chosen item when it lists several (the first when none is chosen). */
    static Map<String, String> properties(List<Patterns.Match> rules, Map<String, String> chosen) {
        Map<String, String> result = new LinkedHashMap<>();
        for(Patterns.Match m : rules) {
            if(result.containsKey(m.key())) {
                continue;
            }
            List<String> values = values(m.value());
            if(values.isEmpty()) {
                continue; // only "default": the element fits without the property
            }
            String value = chosen.get(m.key()) != null && values.contains(chosen.get(m.key())) ? chosen.get(m.key()) : values.get(0);
            result.put(m.key(), value);
        }
        return result;
    }
}
