package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import com.archimatetool.editor.ui.ArchiLabelProvider;
import com.archimatetool.model.IArchimatePackage;

/**
 * Create new template view > Pattern... / Technology stack...: the name, the {source} type,
 * and the {target} type and relationship (pattern) or the properties {source} must have
 * (technology stack). OK stays off until the input is right.
 */
final class TemplateViewDialog extends TitleAreaDialog {

    private final boolean pattern;
    private final Set<String> taken;
    private final List<EClass> types = TemplateViews.elementTypes();
    private List<EClass> allowed = List.of();

    private Text nameText;
    private Combo sourceCombo;
    private Combo targetCombo;
    private Combo relationshipCombo;
    private Text propertiesText;
    private org.eclipse.swt.widgets.List typeList;
    private List<EClass> chosenTypes = List.of();

    private String name;
    private EClass source;
    private EClass target;
    private EClass relationship;
    private List<TemplateViews.Match> match = List.of();

    TemplateViewDialog(Shell shell, boolean pattern, Set<String> taken) {
        super(shell);
        this.pattern = pattern;
        this.taken = taken;
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(pattern ? "New pattern" : "New technology stack");
    }

    @Override
    protected boolean isResizable() {
        return true;
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        setTitle(pattern ? "New pattern view" : "New technology-stack view");
        setMessage(pattern
                ? "A pattern is drawn between a {source} and a {target} linked by a relationship (Apply pattern)."
                : "A technology stack is drawn around each element of the chosen types that has the properties given here (Generate).");
        Composite body = new Composite(area, SWT.NONE);
        body.setLayout(new GridLayout(2, false));
        body.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        new Label(body, SWT.NONE).setText("Name:");
        nameText = new Text(body, SWT.BORDER);
        nameText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        nameText.setMessage(pattern ? "e.g. Phone to back-end" : "e.g. Java anonymous");

        if(pattern) {
            new Label(body, SWT.NONE).setText("{source} type:");
            sourceCombo = typeCombo(body);
            new Label(body, SWT.NONE).setText("{target} type:");
            targetCombo = typeCombo(body);
            new Label(body, SWT.NONE).setText("Relationship:");
            relationshipCombo = new Combo(body, SWT.READ_ONLY);
            relationshipCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            targetCombo.addListener(SWT.Selection, e -> relationships());
            sourceCombo.addListener(SWT.Selection, e -> relationships());
            relationships();
        }
        else {
            Label typesLabel = new Label(body, SWT.NONE);
            typesLabel.setText("Fits element types:");
            typesLabel.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));
            typeList = new org.eclipse.swt.widgets.List(body, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL);
            GridData listData = new GridData(SWT.FILL, SWT.FILL, true, true);
            listData.heightHint = 140;
            typeList.setLayoutData(listData);
            for(EClass type : types) {
                typeList.add(ArchiLabelProvider.INSTANCE.getDefaultName(type));
            }
            typeList.select(Math.max(0, types.indexOf(IArchimatePackage.Literals.APPLICATION_COMPONENT)));
            typeList.showSelection();
            typeList.addListener(SWT.Selection, e -> check());
            Label label = new Label(body, SWT.NONE);
            label.setText("And have:");
            label.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));
            propertiesText = new Text(body, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL);
            GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
            data.heightHint = 90;
            propertiesText.setLayoutData(data);
            propertiesText.setMessage("one property per line (optional), e.g.\ntechnology-stack = java\naccess-channel = anonymous");
            propertiesText.addListener(SWT.Modify, e -> check());
        }
        nameText.addListener(SWT.Modify, e -> check());
        return area;
    }

    private Combo typeCombo(Composite body) {
        Combo combo = new Combo(body, SWT.READ_ONLY);
        combo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        combo.setVisibleItemCount(20);
        for(EClass type : types) {
            combo.add(ArchiLabelProvider.INSTANCE.getDefaultName(type));
        }
        combo.select(Math.max(0, types.indexOf(IArchimatePackage.Literals.APPLICATION_COMPONENT)));
        return combo;
    }

    /** Fills the relationships allowed from the {source} type to the {target} type. */
    private void relationships() {
        String before = relationshipCombo.getText();
        allowed = TemplateViews.relationships(types.get(sourceCombo.getSelectionIndex()), types.get(targetCombo.getSelectionIndex()));
        relationshipCombo.removeAll();
        for(EClass type : allowed) {
            relationshipCombo.add(ArchiLabelProvider.INSTANCE.getDefaultName(type));
        }
        int keep = relationshipCombo.indexOf(before);
        if(relationshipCombo.getItemCount() > 0) {
            relationshipCombo.select(keep >= 0 ? keep : 0);
        }
        check();
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        super.createButtonsForButtonBar(parent);
        getButton(IDialogConstants.OK_ID).setText("Create");
        check();
    }

    /** Shows what is wrong, and lets Create through only when nothing is. */
    private void check() {
        String error = error();
        setErrorMessage(error);
        if(getButton(IDialogConstants.OK_ID) != null) {
            getButton(IDialogConstants.OK_ID).setEnabled(error == null);
        }
    }

    private String error() {
        if(nameText == null) {
            return null;
        }
        String typed = nameText.getText().strip();
        if(typed.isEmpty()) {
            return "Give the template a name: it is what Apply pattern or the stack choice shows.";
        }
        if(taken.contains(TemplateViews.normalize(typed))) {
            return "A template is already named \"" + typed + "\" (case ignored): template names must differ.";
        }
        if(pattern && allowed.isEmpty()) {
            return "No relationship is allowed from " + sourceCombo.getText() + " to " + targetCombo.getText() + ": choose other types.";
        }
        if(!pattern) {
            List<TemplateViews.Match> lines = new ArrayList<>();
            for(String line : propertiesText.getText().split("\\R")) {
                if(line.isBlank()) {
                    continue;
                }
                int at = line.indexOf('=') >= 0 ? line.indexOf('=') : line.indexOf(':');
                String key = at < 0 ? "" : line.substring(0, at).strip();
                String value = at < 0 ? "" : line.substring(at + 1).strip();
                if(key.isEmpty() || value.isEmpty()) {
                    return "Write each property as key = value (\"" + line.strip() + "\").";
                }
                lines.add(new TemplateViews.Match(key, value));
            }
            if(typeList.getSelectionCount() == 0) {
                return "Choose at least one element type the stack fits (Ctrl or Cmd click for several).";
            }
            match = List.copyOf(lines);
        }
        return null;
    }

    @Override
    protected void okPressed() {
        if(error() != null) {
            return;
        }
        name = nameText.getText().strip();
        if(pattern) {
            source = types.get(sourceCombo.getSelectionIndex());
            target = types.get(targetCombo.getSelectionIndex());
            relationship = allowed.get(relationshipCombo.getSelectionIndex());
        }
        else {
            List<EClass> chosen = new ArrayList<>();
            for(int index : typeList.getSelectionIndices()) {
                chosen.add(types.get(index));
            }
            chosenTypes = List.copyOf(chosen);
        }
        super.okPressed();
    }

    /** The element types a technology stack fits (the first one is {source}'s). */
    List<EClass> chosenTypes() {
        return chosenTypes;
    }

    String name() {
        return name;
    }

    EClass source() {
        return source;
    }

    EClass target() {
        return target;
    }

    EClass relationship() {
        return relationship;
    }

    List<TemplateViews.Match> match() {
        return match;
    }
}
