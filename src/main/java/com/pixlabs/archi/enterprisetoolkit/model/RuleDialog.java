package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.IMessageProvider;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.archimatetool.model.IArchimatePackage;
import com.pixlabs.archi.enterprisetoolkit.model.RuleProperties.Drawn;
import com.pixlabs.archi.enterprisetoolkit.model.RuleProperties.Kind;
import com.pixlabs.archi.enterprisetoolkit.model.RuleProperties.Values;

/**
 * The validation rule editor of the template project: Create new template view > Validation
 * rule... (with what to draw: the kind of rule, {source}'s and {target}'s types and the
 * relationship) and right-click a rule > Rule properties... (what is drawn is shown). Four
 * tabs: the rule (name, severity, active, diagram types), what it checks, its fix, and its
 * documentation with links. Each field says what it is for; OK stays greyed out, with the
 * reason at the top, while something is missing or wrong.
 */
final class RuleDialog extends TitleAreaDialog {

    private static final String[] SEVERITIES = { "error", "warning", "info" };
    private static final String[] FIXES = { "", "remove", "update-property", "update-relationship", "create-object", "change-type" };
    private static final String[] FIX_LABELS = { "No fix: fixed by hand", "Remove the relationship", "Set a property",
            "Change the relationship's type", "Put a new element in between (create object)", "Change the element's type" };
    private static final String[] FIX_HELP = {
            "The Validate window lists the broken rule without a Fix button.",
            "Removes the relationship that breaks the rule from the model and every view. Connection rules only.",
            "Asks for the value (proposing the one below) and sets the property on the source, the target or both. Connection rules only.",
            "Changes the relationship to the type below, keeping its ends, name and properties. Connection rules only.",
            "Puts a new element between the two ends (named, e.g. \"{target} service\") and moves the relationship to it; the "
                    + "relationships to the new element are of the types below (blank: the relationship's own type). Connection rules only.",
            "Changes the element to the type below, keeping its name, properties, relationships and figures. Element rules only." };

    private final Values initial;
    /** What the rule's view or grouping draws; null for a new rule. */
    private final Drawn drawn;
    private final Set<String> taken;
    private final List<String> diagramTypes;
    private final List<EClass> elementTypes = TemplateViews.elementTypes();

    private Text name;
    private Combo severity;
    private Button active;
    private Table types;
    private final List<Button> kinds = new ArrayList<>();
    private Combo sourceType;
    private Combo relationship;
    private Combo targetType;
    private List<EClass> relationships = List.of();
    private Text elementType;
    private Text targetElementType;
    private Text connectionType;
    private Text required;
    private Text linkElement;
    private Text linkConnection;
    private Button realName;
    private Text min;
    private Text max;
    private Combo fix;
    private Label fixHelp;
    private Combo fixElement;
    private Text fixKey;
    private Text fixValue;
    private Combo fixRelationship;
    private Text fixName;
    private Combo fixElementType;
    private Combo fixSource;
    private Combo fixTarget;
    private Text documentation;
    private Text links;

    private Values values;
    private Kind kind;
    private EClass chosenSource;
    private EClass chosenRelationship;
    private EClass chosenTarget;

    RuleDialog(Shell shell, Values initial, Drawn drawn, Set<String> taken, List<String> diagramTypes) {
        super(shell);
        this.initial = initial;
        this.drawn = drawn;
        this.taken = taken;
        this.diagramTypes = diagramTypes;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(drawn == null ? "New validation rule" : "Rule properties");
    }

    @Override
    protected boolean isResizable() {
        return true;
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        setTitle(drawn == null ? "New validation rule" : "Rule properties: " + initial.name());
        TabFolder tabs = new TabFolder(area, SWT.TOP);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 720;
        data.heightHint = 470;
        tabs.setLayoutData(data);
        ruleTab(tab(tabs, "Rule"));
        checksTab(tab(tabs, "What it checks"));
        fixTab(tab(tabs, "Fix"));
        documentationTab(tab(tabs, "Documentation and links"));
        validate();
        return area;
    }

    private static Composite tab(TabFolder tabs, String title) {
        TabItem item = new TabItem(tabs, SWT.NONE);
        item.setText(title);
        Composite page = new Composite(tabs, SWT.NONE);
        page.setLayout(new GridLayout(2, false));
        item.setControl(page);
        return page;
    }

    private static Label label(Composite parent, String text) {
        Label label = new Label(parent, SWT.NONE);
        label.setText(text);
        return label;
    }

    private static Label hint(Composite parent, String text) {
        Label hint = new Label(parent, SWT.WRAP);
        hint.setText(text);
        hint.setForeground(parent.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
        GridData data = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        data.widthHint = 660;
        hint.setLayoutData(data);
        return hint;
    }

    private Text text(Composite parent, String value, String message) {
        Text text = new Text(parent, SWT.BORDER);
        text.setText(value);
        text.setMessage(message);
        text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        text.addModifyListener(e -> validate());
        return text;
    }

    private Combo combo(Composite parent, String[] items, String selected) {
        Combo combo = new Combo(parent, SWT.READ_ONLY);
        combo.setItems(items);
        int index = List.of(items).indexOf(selected);
        combo.select(Math.max(0, index));
        combo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        combo.addListener(SWT.Selection, e -> validate());
        return combo;
    }

    private void ruleTab(Composite page) {
        label(page, "Name:");
        name = text(page, initial.name(), "What the rule says, e.g. \"Business doesn't connect to technology\"");
        hint(page, "The name is shown on every broken rule in the Validate window, so say what is wrong or what to do.");
        label(page, "Severity:");
        severity = combo(page, new String[] { "Error", "Warning", "Info" }, capital(initial.severity()));
        active = new Button(page, SWT.CHECK);
        active.setText("Active: Validate checks this rule (untick to keep it, listed as inactive, without checking it)");
        active.setSelection(initial.active());
        active.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));

        Label scope = label(page, "Applies to the diagram types ticked below, or to every view when none is ticked:");
        scope.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        types = new Table(page, SWT.BORDER | SWT.CHECK | SWT.V_SCROLL);
        GridData typesData = new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1);
        typesData.heightHint = 90;
        types.setLayoutData(typesData);
        Set<String> all = new LinkedHashSet<>(diagramTypes);
        all.addAll(initial.diagramTypes());
        for(String type : all) {
            TableItem item = new TableItem(types, SWT.NONE);
            item.setText(diagramTypes.contains(type) ? type : type + "  (not in diagram-types.json)");
            item.setData(type);
            item.setChecked(initial.diagramTypes().stream().anyMatch(t -> t.equalsIgnoreCase(type)));
        }
        types.addListener(SWT.Selection, e -> validate());

        Group what = new Group(page, SWT.NONE);
        what.setText(drawn == null ? "What breaks the rule (drawn on the new view)" : "What is drawn");
        what.setLayout(new GridLayout(2, false));
        what.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1));
        if(drawn != null) {
            Label described = new Label(what, SWT.WRAP);
            described.setText(drawn.describe() + (drawn.conditions().isEmpty() ? "\nNo conditions."
                    : "\nConditions: " + String.join("; ", drawn.conditions())));
            GridData describedData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
            describedData.widthHint = 640;
            described.setLayoutData(describedData);
            hint(what, "Change the drawing on the view itself: {source}, {target} and the relationship between them. Properties on "
                    + "them are conditions, written as in patterns: e.g. Status = Existing, default (Existing or no Status).");
            return;
        }
        for(Kind k : Kind.values()) {
            Button radio = new Button(what, SWT.RADIO);
            radio.setText(k.label + ": " + k.hint);
            radio.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
            radio.setSelection(k == Kind.CONNECTION);
            radio.setData(k);
            radio.addListener(SWT.Selection, e -> validate());
            kinds.add(radio);
        }
        String[] labels = elementTypes.stream().map(TemplateViews::label).toArray(String[]::new);
        label(what, "{source} type:");
        sourceType = combo(what, labels, TemplateViews.label(RuleProperties.defaultSource()));
        label(what, "Relationship:");
        relationship = new Combo(what, SWT.READ_ONLY);
        relationship.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        relationship.addListener(SWT.Selection, e -> validate());
        label(what, "{target} type:");
        targetType = combo(what, labels, TemplateViews.label(IArchimatePackage.Literals.APPLICATION_COMPONENT));
        sourceType.addListener(SWT.Selection, e -> fillRelationships());
        targetType.addListener(SWT.Selection, e -> fillRelationships());
        hint(what, "Only the relationships ArchiMate allows between the two types are offered. To cover more types or relationships "
                + "(a group such as $BusinessElements$, any, any except serving), use the next tab.");
        fillRelationships();
    }

    private void fillRelationships() {
        EClass source = elementTypes.get(Math.max(0, sourceType.getSelectionIndex()));
        EClass target = elementTypes.get(Math.max(0, targetType.getSelectionIndex()));
        String old = relationship.getText();
        relationships = TemplateViews.relationships(source, target);
        relationship.setItems(relationships.stream().map(TemplateViews::label).toArray(String[]::new));
        int index = relationship.indexOf(old);
        relationship.select(index >= 0 ? index : 0);
        validate();
    }

    private void checksTab(Composite page) {
        Group widen = new Group(page, SWT.NONE);
        widen.setText("Connection rules: cover more than what is drawn (optional)");
        widen.setLayout(new GridLayout(2, false));
        widen.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1));
        label(widen, "{source} types:");
        elementType = text(widen, initial.elementType(), "e.g. $BusinessElements$, or application-component, node, or any");
        label(widen, "{target} types:");
        targetElementType = text(widen, initial.targetElementType(), "as for {source}; empty: {target}'s drawn type");
        label(widen, "Relationships:");
        connectionType = text(widen, initial.connectionType(), "e.g. triggering, serving, flow; any; any except serving, flow");
        hint(widen, "Empty: the drawn types. Groups: $BusinessElements$, $ApplicationElements$, $TechnologyElements$, $PhysicalElements$, "
                + "$StrategyElements$, $MotivationElements$, $ImplementationMigrationElements$, $OtherElements$. These also set which "
                + "elements an element or view rule looks at ({source} types).");

        Group element = new Group(page, SWT.NONE);
        element.setText("What each element must have ({source} alone), or what the relationship must have (connection rules)");
        element.setLayout(new GridLayout(2, false));
        element.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1));
        label(element, "Required properties:");
        required = text(element, initial.requiredProperties(), "e.g. Owner, technology-stack (an empty value counts as missing)");
        label(element, "Linked on the view to:");
        linkElement = text(element, initial.linkElementType(), "element types, e.g. application-component (element rules)");
        label(element, "By the relationships:");
        linkConnection = text(element, initial.linkConnectionType(), "any (default), or e.g. realization, serving");
        realName = new Button(element, SWT.CHECK);
        realName.setText("Must have a real name: not empty, not Archi's default name such as \"Application Component\" (copy) (element rules)");
        realName.setSelection(initial.realName());
        realName.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        realName.addListener(SWT.Selection, e -> validate());

        Group count = new Group(page, SWT.NONE);
        count.setText("Too many or too few: count the {source} elements on a view (view rules)");
        count.setLayout(new GridLayout(4, false));
        count.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1));
        label(count, "At least:");
        min = text(count, initial.min(), "e.g. 1");
        label(count, "At most:");
        max = text(count, initial.max(), "e.g. 9 (0: none allowed)");
    }

    private static String[] relationshipNames(boolean blank) {
        List<String> names = new ArrayList<>();
        if(blank) {
            names.add("");
        }
        for(EClass type : com.archimatetool.model.util.ArchimateModelUtils.getRelationsClasses()) {
            names.add(type.getName().replaceFirst("Relationship$", "").toLowerCase(Locale.ROOT));
        }
        return names.toArray(String[]::new);
    }

    private void fixTab(Composite page) {
        label(page, "Fix:");
        fix = combo(page, FIX_LABELS, FIX_LABELS[Math.max(0, List.of(FIXES).indexOf(initial.fix()))]);
        fixHelp = hint(page, "");
        label(page, "Element to change:");
        fixElement = combo(page, new String[] { "source", "target", "both" }, initial.fixElement().isEmpty() ? "source" : initial.fixElement());
        label(page, "Property:");
        fixKey = text(page, initial.fixKey(), "e.g. Status");
        label(page, "Proposed value:");
        fixValue = text(page, initial.fixValue(), "e.g. Active (optional)");
        label(page, "New relationship type:");
        fixRelationship = combo(page, relationshipNames(false), initial.fixRelationship().toLowerCase(Locale.ROOT));
        label(page, "New element's name:");
        fixName = text(page, initial.fixName(), "e.g. {target} service ({source} and {target} are the ends' names)");
        String[] typeNames = elementTypes.stream().map(TemplateViews::configName).toArray(String[]::new);
        label(page, "Element type:");
        fixElementType = combo(page, typeNames, typeName(initial.fixElementType()));
        label(page, "Source side relationship:");
        fixSource = combo(page, relationshipNames(true), initial.fixSource().toLowerCase(Locale.ROOT));
        label(page, "Target side relationship:");
        fixTarget = combo(page, relationshipNames(true), initial.fixTarget().toLowerCase(Locale.ROOT));
        hint(page, "Each fix is one step: Edit > Undo reverts it.");
    }

    /** ApplicationService or application-service -> application-service */
    private static String typeName(String type) {
        return type == null || type.isBlank() ? "" : type.replaceAll("([a-z0-9])([A-Z])", "$1-$2").toLowerCase(Locale.ROOT);
    }

    private void documentationTab(Composite page) {
        Label doc = label(page, "What the rule is for, why, and how to fix it by hand (shown in the Validate and Validation rules windows):");
        doc.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        documentation = new Text(page, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
        documentation.setText(initial.documentation());
        GridData docData = new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1);
        docData.heightHint = 200;
        documentation.setLayoutData(docData);
        Label linksLabel = label(page, "Links to outside sources, one per line, as \"label | https://...\" or just the address:");
        linksLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        links = new Text(page, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL);
        links.setText(String.join("\n", initial.links()));
        GridData linksData = new GridData(SWT.FILL, SWT.FILL, true, false, 2, 1);
        linksData.heightHint = 70;
        links.setLayoutData(linksData);
        links.addModifyListener(e -> validate());
        hint(page, "Web addresses written in the documentation become links too.");
    }

    private static String capital(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** The kind of rule: chosen (new rule) or given by the drawing and the counts. */
    private Kind currentKind() {
        if(drawn == null) {
            for(Button radio : kinds) {
                if(radio.getSelection()) {
                    return (Kind)radio.getData();
                }
            }
            return Kind.CONNECTION;
        }
        if(drawn.targets() > 0) {
            return Kind.CONNECTION;
        }
        return min.getText().isBlank() && max.getText().isBlank() ? Kind.ELEMENT : Kind.VIEW;
    }

    private static Integer count(Text text) {
        String value = text.getText().strip();
        if(value.isEmpty()) {
            return null;
        }
        try {
            int n = Integer.parseInt(value);
            return n < 0 ? -1 : n;
        }
        catch(NumberFormatException ex) {
            return -1;
        }
    }

    /** Enables what fits the choices and says what is missing; OK only when nothing is. */
    private void validate() {
        if(name == null || fix == null || documentation == null || links == null) {
            return; // still being built
        }
        Kind k = currentKind();
        boolean connection = k == Kind.CONNECTION;
        if(drawn == null) {
            relationship.setEnabled(connection);
            targetType.setEnabled(connection);
        }
        for(Text t : List.of(targetElementType, connectionType)) {
            t.setEnabled(connection);
        }
        linkElement.setEnabled(k == Kind.ELEMENT);
        linkConnection.setEnabled(k == Kind.ELEMENT);
        realName.setEnabled(k == Kind.ELEMENT);
        required.setEnabled(k != Kind.VIEW);
        min.setEnabled(k != Kind.CONNECTION);
        max.setEnabled(k != Kind.CONNECTION);
        fix.setEnabled(k != Kind.VIEW);
        String fixType = FIXES[Math.max(0, fix.getSelectionIndex())];
        fixHelp.setText(FIX_HELP[Math.max(0, fix.getSelectionIndex())]);
        fixElement.setEnabled(fixType.equals("update-property"));
        fixKey.setEnabled(fixType.equals("update-property"));
        fixValue.setEnabled(fixType.equals("update-property"));
        fixRelationship.setEnabled(fixType.equals("update-relationship"));
        fixName.setEnabled(fixType.equals("create-object"));
        fixElementType.setEnabled(fixType.equals("create-object") || fixType.equals("change-type"));
        fixSource.setEnabled(fixType.equals("create-object"));
        fixTarget.setEnabled(fixType.equals("create-object"));
        fixHelp.getParent().layout(true, true);

        String error = error(k, fixType);
        setErrorMessage(error);
        if(error == null) {
            String warning = warning(k);
            setMessage(warning != null ? warning : drawn == null
                    ? "OK creates the rule's view with what breaks it drawn in red. Save the patterns model and rebuild the plugin to use it."
                    : "Rebuild the plugin after saving the patterns model: the build checks the rule and writes it into rules.json.",
                    warning != null ? IMessageProvider.WARNING : IMessageProvider.INFORMATION);
        }
        Button ok = getButton(IDialogConstants.OK_ID);
        if(ok != null) {
            ok.setEnabled(error == null);
        }
    }

    private String warning(Kind k) {
        if(drawn != null && (drawn.sources() != 1 || drawn.targets() > 1)) {
            return drawn.describe() + " The build stops until the drawing is fixed.";
        }
        if(drawn != null && k == Kind.CONNECTION && drawn.relationships().isEmpty() && connectionType.getText().isBlank()) {
            return "No relationship is drawn from {source} to {target}: draw it, or give the relationships on the What it checks tab.";
        }
        return null;
    }

    private String error(Kind k, String fixType) {
        String n = name.getText().strip();
        if(n.isEmpty()) {
            return "Give the rule a name: it is shown on every broken rule.";
        }
        if(taken.contains(TemplateViews.normalize(n))) {
            return "A template is already named \"" + n + "\": names must differ.";
        }
        if(drawn == null && k == Kind.CONNECTION && relationship.getItemCount() == 0) {
            return "ArchiMate allows no relationship between these two types: choose others.";
        }
        Integer lo = count(min);
        Integer hi = count(max);
        if((lo != null && lo < 0) || (hi != null && hi < 0)) {
            return "At least and At most are whole numbers, 0 or more.";
        }
        if(lo != null && hi != null && lo > hi) {
            return "At least (" + lo + ") is more than At most (" + hi + ").";
        }
        if(drawn == null && k == Kind.VIEW && lo == null && hi == null) {
            return "A view rule needs At least or At most (What it checks tab).";
        }
        if(k == Kind.ELEMENT && required.getText().isBlank() && linkElement.getText().isBlank() && !realName.getSelection()
                && !fixType.equals("change-type")) {
            return "An element rule must check something (What it checks tab): required properties, a link on the view, a real name, "
                    + "or offer the change-type fix.";
        }
        if(k == Kind.ELEMENT && !fixType.isEmpty() && !fixType.equals("change-type")) {
            return "An element rule's only fix is Change the element's type.";
        }
        if(k == Kind.CONNECTION && fixType.equals("change-type")) {
            return "Change the element's type is for element rules ({source} alone).";
        }
        if(fixType.equals("update-property") && fixKey.getText().isBlank()) {
            return "Set a property: which property (Fix tab)?";
        }
        if(fixType.equals("create-object") && fixName.getText().isBlank()) {
            return "Put a new element in between: give its name (Fix tab), e.g. {target} service.";
        }
        for(String line : links.getText().split("\\R")) {
            String url = line.contains("|") ? line.substring(line.lastIndexOf('|') + 1).strip() : line.strip();
            if(!line.isBlank() && !url.matches("(?i)(https?|mailto|file):.+")) {
                return "Each link is a web address (https://...), optionally after a label and |: \"" + line.strip() + "\"";
            }
        }
        return null;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        super.createButtonsForButtonBar(parent);
        getButton(IDialogConstants.OK_ID).setText(drawn == null ? "Create" : "Save");
        validate();
    }

    @Override
    protected void okPressed() {
        kind = currentKind();
        String fixType = kind == Kind.VIEW ? "" : FIXES[Math.max(0, fix.getSelectionIndex())];
        List<String> scopes = new ArrayList<>();
        for(TableItem item : types.getItems()) {
            if(item.getChecked()) {
                scopes.add((String)item.getData());
            }
        }
        List<String> linkLines = new ArrayList<>();
        for(String line : links.getText().split("\\R")) {
            if(!line.isBlank()) {
                linkLines.add(line.strip());
            }
        }
        boolean connection = kind == Kind.CONNECTION;
        boolean element = kind == Kind.ELEMENT;
        values = new Values(name.getText().strip(), SEVERITIES[Math.max(0, severity.getSelectionIndex())], active.getSelection(), scopes,
                elementType.getText(), connection ? targetElementType.getText() : "", connection ? connectionType.getText() : "",
                kind == Kind.VIEW ? "" : required.getText(), element ? linkConnection.getText() : "", element ? linkElement.getText() : "",
                element && realName.getSelection(), connection ? "" : min.getText(), connection ? "" : max.getText(),
                fixType, fixType.equals("update-property") ? fixElement.getText() : "", fixType.equals("update-property") ? fixKey.getText() : "",
                fixType.equals("update-property") ? fixValue.getText() : "", fixType.equals("update-relationship") ? fixRelationship.getText() : "",
                fixType.equals("create-object") ? fixName.getText() : "",
                fixType.equals("create-object") || fixType.equals("change-type") ? fixElementType.getText() : "",
                fixType.equals("create-object") ? fixSource.getText() : "", fixType.equals("create-object") ? fixTarget.getText() : "",
                documentation.getText(), linkLines);
        if(drawn == null) {
            chosenSource = elementTypes.get(Math.max(0, sourceType.getSelectionIndex()));
            chosenTarget = elementTypes.get(Math.max(0, targetType.getSelectionIndex()));
            chosenRelationship = relationships.isEmpty() ? null : relationships.get(Math.max(0, relationship.getSelectionIndex()));
        }
        super.okPressed();
    }

    Values values() {
        return values;
    }

    Kind kind() {
        return kind;
    }

    EClass source() {
        return chosenSource;
    }

    EClass relationship() {
        return chosenRelationship;
    }

    EClass target() {
        return chosenTarget;
    }
}
