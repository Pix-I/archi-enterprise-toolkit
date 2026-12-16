package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.IMessageProvider;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import com.archimatetool.editor.ui.ArchiLabelProvider;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IGrouping;

/**
 * Template properties...: the wizard giving a grouping of the template project the properties
 * that make it a pattern or a technology stack (see {@link TemplateProperties}). It shows what
 * the grouping has now, switches between the two kinds, warns when what the grouping holds
 * doesn't fit the kind (no {source}, no {target} for a pattern) and lets Save through only when
 * the input is right.
 */
final class TemplatePropertiesDialog extends TitleAreaDialog {

    private final IGrouping grouping;
    private final Set<String> taken;
    private final TemplateProperties.Rules current;
    private final TemplateProperties.Ends ends;
    private final List<EClass> elementTypes = TemplateProperties.elementTypes();
    private final List<EClass> relationshipTypes = TemplateProperties.relationshipTypes();

    private Text nameText;
    private Button stackButton;
    private Button patternButton;
    private Group stackGroup;
    private Group patternGroup;
    private org.eclipse.swt.widgets.List typeList;
    private Text stackRulesText;
    private org.eclipse.swt.widgets.List connectionList;
    private Text sourceText;
    private Text targetText;
    private Text relationshipText;

    private String name;
    private List<String[]> properties = List.of();

    /** taken: the other templates' names, normalized (TemplateViews.normalize). */
    TemplatePropertiesDialog(Shell shell, IGrouping grouping, Set<String> taken) {
        super(shell);
        this.grouping = grouping;
        this.taken = taken;
        this.current = TemplateProperties.read(grouping);
        this.ends = TemplateProperties.ends(grouping);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Template properties");
    }

    @Override
    protected boolean isResizable() {
        return true;
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        setTitle("Make \"" + String.valueOf(grouping.getName()).strip() + "\" a template");
        Composite body = new Composite(area, SWT.NONE);
        body.setLayout(new GridLayout(2, false));
        body.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        new Label(body, SWT.NONE).setText("Name:");
        nameText = new Text(body, SWT.BORDER);
        nameText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        nameText.setText(grouping.getName() == null ? "" : grouping.getName().strip());
        nameText.addListener(SWT.Modify, e -> check());

        new Label(body, SWT.NONE).setText("Kind:");
        Composite kinds = new Composite(body, SWT.NONE);
        GridLayout kindsLayout = new GridLayout(2, false);
        kindsLayout.marginWidth = 0;
        kindsLayout.marginHeight = 0;
        kinds.setLayout(kindsLayout);
        stackButton = new Button(kinds, SWT.RADIO);
        stackButton.setText("Technology stack");
        patternButton = new Button(kinds, SWT.RADIO);
        patternButton.setText("Technical pattern");
        boolean pattern = TemplateViews.isTechnicalPattern(current.kind())
                || (!TemplateViews.STACK.equals(current.kind()) && ends.targets() > 0);
        (pattern ? patternButton : stackButton).setSelection(true);
        stackButton.addListener(SWT.Selection, e -> showKind());
        patternButton.addListener(SWT.Selection, e -> showKind());

        stackGroup = group(body, "Technology stack: drawn around each element that fits these rules (Generate, Import template)");
        new Label(stackGroup, SWT.NONE).setText("Fits element types:");
        typeList = new org.eclipse.swt.widgets.List(stackGroup, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL);
        typeList.setLayoutData(listData(140));
        for(EClass type : elementTypes) {
            typeList.add(ArchiLabelProvider.INSTANCE.getDefaultName(type));
        }
        List<EClass> chosen = !current.elementTypes().isEmpty() ? current.elementTypes()
                : List.of(ends.sourceType() != null ? ends.sourceType() : IArchimatePackage.Literals.APPLICATION_COMPONENT);
        for(EClass type : chosen) {
            typeList.select(elementTypes.indexOf(type));
        }
        typeList.showSelection();
        typeList.addListener(SWT.Selection, e -> check());
        stackRulesText = rules(stackGroup, "And have:", "one property per line, e.g.\ntechnology-stack = java, default\naccess-channel = anonymous",
                current.stackRules());

        patternGroup = group(body, "Pattern: Generate applies it to the relationships that fit these rules (all optional: without any, apply it by hand)");
        new Label(patternGroup, SWT.NONE).setText("Relationship types:");
        connectionList = new org.eclipse.swt.widgets.List(patternGroup, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL);
        connectionList.setLayoutData(listData(110));
        for(EClass type : relationshipTypes) {
            connectionList.add(ArchiLabelProvider.INSTANCE.getDefaultName(type));
        }
        for(EClass type : current.connectionTypes()) {
            connectionList.select(relationshipTypes.indexOf(type));
        }
        connectionList.addListener(SWT.Selection, e -> check());
        sourceText = rules(patternGroup, "Source must have:", "e.g. access-channel = customer", current.sourceRules());
        targetText = rules(patternGroup, "Target must have:", "e.g. technology-stack = postgres", current.targetRules());
        relationshipText = rules(patternGroup, "Relationship must have:", "e.g. protocol = REST, default", current.relationshipRules());

        showKind();
        return area;
    }

    private static Group group(Composite body, String title) {
        Group group = new Group(body, SWT.NONE);
        group.setText(title);
        group.setLayout(new GridLayout(2, false));
        group.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1));
        return group;
    }

    private static GridData listData(int height) {
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.heightHint = height;
        data.widthHint = 420;
        return data;
    }

    private Text rules(Composite parent, String label, String hint, List<String[]> rules) {
        Label l = new Label(parent, SWT.NONE);
        l.setText(label);
        l.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));
        Text text = new Text(parent, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.heightHint = 54;
        text.setLayoutData(data);
        text.setMessage(hint);
        text.setText(TemplateProperties.lines(rules));
        text.addListener(SWT.Modify, e -> check());
        return text;
    }

    /** Shows the section of the chosen kind only. */
    private void showKind() {
        boolean stack = stackButton.getSelection();
        for(Group group : new Group[] {stackGroup, patternGroup}) {
            boolean shown = (group == stackGroup) == stack;
            group.setVisible(shown);
            ((GridData)group.getLayoutData()).exclude = !shown;
        }
        stackGroup.getParent().layout(true, true);
        check();
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        super.createButtonsForButtonBar(parent);
        getButton(IDialogConstants.OK_ID).setText("Save");
        check();
    }

    /** Shows what is wrong (Save off) or what to look at (Save on). */
    private void check() {
        if(nameText == null || relationshipText == null) {
            return;
        }
        String error = error();
        setErrorMessage(error);
        if(error == null) {
            String warning = warning();
            boolean stack = stackButton.getSelection();
            setMessage(warning != null ? warning
                    : stack ? "The grouping's properties become: template = technology-stack, elementType and the rules below."
                            : "The grouping's properties become: template = technical-pattern, connectionType, source.<key>, target.<key> and the relationship's rules.",
                    warning != null ? IMessageProvider.WARNING : IMessageProvider.NONE);
        }
        if(getButton(IDialogConstants.OK_ID) != null) {
            getButton(IDialogConstants.OK_ID).setEnabled(error == null);
        }
    }

    private String error() {
        String typed = nameText.getText().strip();
        if(typed.isEmpty()) {
            return "Give the template a name: it is what the Patterns and Technology stacks windows show.";
        }
        if(taken.contains(TemplateViews.normalize(typed))) {
            return "A template is already named \"" + typed + "\" (case ignored): template names must differ.";
        }
        try {
            if(stackButton.getSelection()) {
                if(typeList.getSelectionCount() == 0) {
                    return "Choose at least one element type the stack fits (Ctrl or Cmd click for several).";
                }
                TemplateProperties.parse(stackRulesText.getText());
            }
            else {
                TemplateProperties.parse(sourceText.getText());
                TemplateProperties.parse(targetText.getText());
                TemplateProperties.parse(relationshipText.getText());
            }
        }
        catch(IllegalArgumentException ex) {
            return "Write each rule as key = value (\"" + ex.getMessage() + "\").";
        }
        return null;
    }

    /** What the grouping holds that doesn't fit the kind: the build would stop on it. */
    private String warning() {
        boolean stack = stackButton.getSelection();
        if(ends.sources() == 0) {
            return "The grouping holds no {source} yet: draw one inside it, or the build stops on this template.";
        }
        if(ends.sources() > 1) {
            return "The grouping holds " + ends.sources() + " elements named {source}: keep one (it can be drawn several times), or the build stops on this template.";
        }
        if(stack && ends.targets() > 0) {
            return "A technology stack has no {target}: remove it from the grouping, or choose Pattern.";
        }
        if(!stack && ends.targets() == 0) {
            return "A pattern needs a {target} (or {target1}, {target2}...) inside the grouping, linked to {source}: draw one.";
        }
        String targetProblem = stack ? null : TemplateViews.targetProblem(ends.targetNames());
        if(targetProblem != null) {
            return "The grouping's targets: " + targetProblem + ".";
        }
        return null;
    }

    @Override
    protected void okPressed() {
        if(error() != null) {
            return;
        }
        name = nameText.getText().strip();
        TemplateProperties.Rules rules;
        if(stackButton.getSelection()) {
            List<EClass> types = new ArrayList<>();
            for(int index : typeList.getSelectionIndices()) {
                types.add(elementTypes.get(index));
            }
            rules = new TemplateProperties.Rules(TemplateViews.STACK, types, TemplateProperties.parse(stackRulesText.getText()),
                    List.of(), List.of(), List.of(), List.of());
        }
        else {
            List<EClass> types = new ArrayList<>();
            for(int index : connectionList.getSelectionIndices()) {
                types.add(relationshipTypes.get(index));
            }
            rules = new TemplateProperties.Rules(TemplateViews.PATTERN, List.of(), List.of(), types,
                    TemplateProperties.parse(sourceText.getText()), TemplateProperties.parse(targetText.getText()),
                    TemplateProperties.parse(relationshipText.getText()));
        }
        properties = TemplateProperties.properties(rules);
        super.okPressed();
    }

    String name() {
        return name;
    }

    /** The grouping's new properties, template first. */
    List<String[]> properties() {
        return properties;
    }
}
