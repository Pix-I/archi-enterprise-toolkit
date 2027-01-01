package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.custom.TableEditor;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

import com.archimatetool.editor.diagram.IDiagramModelEditor;
import com.archimatetool.editor.ui.services.EditorManager;
import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateRelationship;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.ElementFinding;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.Finding;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.FixType;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.ValidationRule;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.ViewFinding;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.ViewRule;

/**
 * The broken rules found by "Validate", one row per relationship and rule (with the views it
 * is drawn on), errors first. Selecting a row shows the rule below: what it checks, a picture
 * of what breaks it, its documentation and links. Double-clicking a row opens its view with
 * the relationship or element selected. A rule with a fix has a Fix button: the fix is applied
 * at once (Edit > Undo reverts it) and the list is checked again. The window doesn't block
 * Archi, so the views can be looked at while fixing.
 * <p>
 * It is also the step before a command that uses the views (see {@link #openBefore}): a button
 * then goes on with the command, and the info rules are left out.
 */
public class BrokenRulesDialog extends Dialog {

    /**
     * One broken rule: a relationship, the rule, and the views it is drawn on; or a view rule
     * (viewFinding) and the view that breaks it; or an element rule (elementFinding) and the
     * views the element breaks it on. Only one of rule, viewFinding and elementFinding is set.
     */
    record Row(IArchimateRelationship relationship, ConnectionRules.Rule rule, ViewFinding viewFinding, ElementFinding elementFinding,
            Set<IArchimateDiagramModel> views) {

        ValidationRule broken() {
            return rule != null ? rule : viewFinding != null ? viewFinding.rule() : elementFinding.rule();
        }

        ConnectionRules.Severity severity() {
            return broken().severity();
        }

        /** What a double-click selects on the view: the relationship or element, or nothing (a view rule). */
        Object concept() {
            return relationship != null ? relationship : elementFinding != null ? elementFinding.element() : null;
        }
    }

    private static final String[] COLUMNS = { "Severity", "Rule", "Source / element", "Relationship", "Target", "Views", "Fix" };
    private static final int[] WIDTHS = { 85, 360, 230, 100, 190, 150, 170 };

    /** The diagram type every view is checked as, or null: each view as its own. */
    private final String diagramType;
    private final List<IArchimateDiagramModel> views;
    private final ConnectionRules rules;
    /** The least severity listed. */
    private final ConnectionRules.Severity least;
    /** The command to go on with (its button's text, and what it runs), or null. */
    private final String action;
    private final Runnable proceed;
    private final List<TableEditor> editors = new ArrayList<>();
    private final List<Row> shown = new ArrayList<>();
    private Label summary;
    private Label status;
    private Table table;
    private RuleDetails details;

    /** Lists the broken rules of the views, each checked as its own diagram type. */
    public static void open(Shell parent, List<IArchimateDiagramModel> views, ConnectionRules rules) {
        new BrokenRulesDialog(parent, null, views, rules).open();
    }

    /**
     * Lists the broken rules, but for the info ones, before a command: its button (named action) closes
     * the window and runs proceed, even with rules still broken; Cancel only closes it.
     */
    public static void openBefore(Shell parent, List<IArchimateDiagramModel> views, ConnectionRules rules, String action, Runnable proceed) {
        new BrokenRulesDialog(parent, null, views, rules, ConnectionRules.Severity.WARNING, action, proceed).open();
    }

    /** Whether {@link #openBefore} has something to list. */
    public static boolean anyBroken(ConnectionRules rules, List<IArchimateDiagramModel> views) {
        return !rows(rules, null, views, ConnectionRules.Severity.WARNING).isEmpty();
    }

    /** The names of the fields of {@link #describe}. */
    public static final Set<String> FIELDS = Set.of("name", "severity", "documentation", "kind", "found", "source", "relationship", "target", "fix");

    /** The rules the view breaks as its own diagram type, but for the info ones, errors first: each one's {@link #FIELDS}. */
    public static List<Map<String, String>> describe(ConnectionRules rules, IArchimateDiagramModel view) {
        return rows(rules, null, List.of(view), ConnectionRules.Severity.WARNING).stream().map(BrokenRulesDialog::describe).toList();
    }

    private static Map<String, String> describe(Row row) {
        ValidationRule rule = row.broken();
        String source = "";
        String relationship = "";
        String target = "";
        String found;
        String fix = "";
        if(row.viewFinding() != null) {
            int count = row.viewFinding().count();
            found = count + (count == 1 ? " element" : " elements") + " (" + row.viewFinding().rule().limits() + ")";
        }
        else if(row.elementFinding() != null) {
            source = nameOf(row.elementFinding().element());
            found = source + ": " + row.elementFinding().problem();
            fix = rule.fix() == null ? "" : RuleFixes.describe(row.elementFinding().element(), rule.fix());
        }
        else {
            source = nameOf(row.relationship().getSource());
            relationship = RuleFixes.type(row.relationship().eClass());
            target = nameOf(row.relationship().getTarget());
            found = source + " \u2192 " + relationship + " relationship \u2192 " + target;
            fix = rule.fix() == null ? "" : RuleFixes.describe(row.relationship(), rule.fix());
        }
        String documentation = rule.info().documentation();
        return Map.of("name", rule.name(), "severity", rule.severity().label(), "documentation", documentation == null ? "" : documentation,
                "kind", rule.info().kind().label(), "found", found, "source", source, "relationship", relationship, "target", target, "fix", fix);
    }

    private static String nameOf(IArchimateConcept concept) {
        return concept.getName() == null || concept.getName().isBlank() ? "(unnamed)" : concept.getName().strip();
    }

    /** How many rules of the severity are broken on the views, each checked as its own diagram type. */
    public static long count(ConnectionRules rules, List<IArchimateDiagramModel> views, ConnectionRules.Severity severity) {
        return rows(rules, null, views).stream().filter(row -> row.severity() == severity).count();
    }

    BrokenRulesDialog(Shell parent, String diagramType, List<IArchimateDiagramModel> views, ConnectionRules rules) {
        this(parent, diagramType, views, rules, ConnectionRules.Severity.INFO, null, null);
    }

    private BrokenRulesDialog(Shell parent, String diagramType, List<IArchimateDiagramModel> views, ConnectionRules rules,
            ConnectionRules.Severity least, String action, Runnable proceed) {
        super(parent);
        this.least = least;
        this.action = action;
        this.proceed = proceed;
        this.diagramType = diagramType;
        this.views = views;
        this.rules = rules;
        setShellStyle(SWT.DIALOG_TRIM | SWT.RESIZE | SWT.MAX | SWT.MODELESS);
        setBlockOnOpen(false);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText((action == null ? CheckRulesHandler.TITLE : action) + ": " + (diagramType == null ? "each view as its own diagram type" : "as " + diagramType));
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        summary = new Label(area, SWT.WRAP);
        GridData summaryData = new GridData(SWT.FILL, SWT.TOP, true, false);
        summaryData.widthHint = 1250;
        summary.setLayoutData(summaryData);

        SashForm sash = new SashForm(area, SWT.VERTICAL);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 1290;
        data.heightHint = 640;
        sash.setLayoutData(data);

        table = new Table(sash, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE | SWT.V_SCROLL | SWT.H_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        for(int i = 0; i < COLUMNS.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(COLUMNS[i]);
            column.setWidth(WIDTHS[i]);
        }
        table.setToolTipText("Select a row to see the rule below; double-click it to show it on its view.");
        table.addListener(SWT.Selection, e -> details.show(selected() == null ? null : selected().broken()));
        table.addListener(SWT.DefaultSelection, e -> showOnView(selected()));

        details = new RuleDetails(sash);
        sash.setWeights(50, 50);

        status = new Label(area, SWT.WRAP);
        GridData statusData = new GridData(SWT.FILL, SWT.TOP, true, false);
        statusData.widthHint = 1250;
        status.setLayoutData(statusData);

        refresh();
        return area;
    }

    private Row selected() {
        int index = table.getSelectionIndex();
        return index < 0 || index >= shown.size() ? null : shown.get(index);
    }

    /** The diagram type a view is checked as: the chosen one, or the view's own (null when it has none). */
    static String typeFor(IArchimateDiagramModel view, String diagramType) {
        return diagramType != null ? diagramType : DiagramTypes.typeOf(view);
    }

    /** The broken rules on the views, grouped by relationship and rule, errors first. */
    static List<Row> rows(ConnectionRules rules, String diagramType, List<IArchimateDiagramModel> views) {
        Map<List<Object>, Row> rows = new LinkedHashMap<>();
        for(IArchimateDiagramModel view : views) {
            if(view.getArchimateModel() == null) {
                continue; // deleted since
            }
            ConnectionRules.ViewResult result = rules.check(view, typeFor(view, diagramType));
            for(Finding finding : result.findings()) {
                rows.computeIfAbsent(List.of(finding.relationship(), finding.rule()),
                        k -> new Row(finding.relationship(), finding.rule(), null, null, new LinkedHashSet<>())).views().add(view);
            }
            for(ViewFinding finding : result.viewFindings()) {
                rows.put(List.of(view, finding.rule()), new Row(null, null, finding, null, new LinkedHashSet<>(Set.of(view))));
            }
            for(ElementFinding finding : result.elementFindings()) {
                // the same element is one row; a missing link is per view, so its views list where it lacks it
                rows.computeIfAbsent(List.of(finding.element(), finding.rule(), finding.problem()),
                        k -> new Row(null, null, null, finding, new LinkedHashSet<>())).views().add(view);
            }
        }
        List<Row> sorted = new ArrayList<>(rows.values());
        sorted.sort(Comparator.comparing(Row::severity).reversed());
        return sorted;
    }

    /** As the other rows, without the rules less severe than least. */
    private static List<Row> rows(ConnectionRules rules, String diagramType, List<IArchimateDiagramModel> views, ConnectionRules.Severity least) {
        return rows(rules, diagramType, views).stream().filter(row -> row.severity().compareTo(least) >= 0).toList();
    }

    static String summary(String diagramType, List<IArchimateDiagramModel> views, List<Row> rows) {
        String checked;
        if(diagramType != null) {
            checked = views.size() + (views.size() == 1 ? " view" : " views") + " validated as \"" + diagramType + "\": ";
        }
        else {
            Map<String, Integer> byType = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            for(IArchimateDiagramModel view : views) {
                String type = DiagramTypes.typeOf(view);
                byType.merge(type == null ? "no diagram type, only the rules for every type" : type, 1, Integer::sum);
            }
            List<String> parts = new ArrayList<>();
            byType.forEach((type, n) -> parts.add(type + ": " + n));
            checked = views.size() + (views.size() == 1 ? " view" : " views") + " validated as their own diagram type ("
                    + String.join("; ", parts) + "): ";
        }
        if(rows.isEmpty()) {
            return checked + "no broken rules.";
        }
        return checked + rows.size() + (rows.size() == 1 ? " broken rule (" : " broken rules (")
                + count(rows, ConnectionRules.Severity.ERROR, "error", "errors") + ", "
                + count(rows, ConnectionRules.Severity.WARNING, "warning", "warnings") + ", "
                + count(rows, ConnectionRules.Severity.INFO, "info", "info") + "). "
                + "Select a row to see the rule and a picture of what is wrong; double-click it to show it on its view.";
    }

    private static String count(List<Row> rows, ConnectionRules.Severity severity, String one, String many) {
        long n = rows.stream().filter(r -> r.severity() == severity).count();
        return n + " " + (n == 1 ? one : many);
    }

    private static String names(Set<IArchimateDiagramModel> views) {
        return String.join(", ", views.stream().map(IArchimateDiagramModel::getName).toList());
    }

    /** Checks the views again and shows the result, keeping the selected row's place. */
    private void refresh() {
        int keep = Math.max(0, table.getSelectionIndex());
        editors.forEach(editor -> {
            if(editor.getEditor() != null) {
                editor.getEditor().dispose();
            }
            editor.dispose();
        });
        editors.clear();
        table.removeAll();
        shown.clear();

        shown.addAll(rows(rules, diagramType, views, least));
        String next = action == null ? "" : "\n\"" + action + "\" goes on with the views as they are now"
                + (shown.isEmpty() ? "." : ", even with rules still broken; Cancel stops here, and keeps the fixes already made.");
        summary.setText(summary(diagramType, views, shown) + next);
        for(Row row : shown) {
            TableItem item = new TableItem(table, SWT.NONE);
            ValidationRule rule = row.broken();
            if(row.viewFinding() != null) {
                ViewRule viewRule = row.viewFinding().rule();
                item.setText(new String[] { viewRule.severity().label(), viewRule.name(),
                        "Whole view: " + row.viewFinding().count() + " counted (" + viewRule.limits() + ")", "", "", names(row.views()), "" });
            }
            else if(row.elementFinding() != null) {
                ElementFinding finding = row.elementFinding();
                item.setText(new String[] { rule.severity().label(), rule.name(),
                        RuleFixes.label(finding.element()) + ": " + finding.problem(), "", "", names(row.views()), "" });
                if(rule.fix() != null) {
                    fixButton(item, row, rule.fix(), RuleFixes.describe(finding.element(), rule.fix()));
                }
            }
            else {
                IArchimateRelationship relationship = row.relationship();
                item.setText(new String[] { rule.severity().label(), rule.name(), RuleFixes.label(relationship.getSource()),
                        RuleFixes.type(relationship.eClass()), RuleFixes.label(relationship.getTarget()), names(row.views()), "" });
                if(rule.fix() != null) {
                    fixButton(item, row, rule.fix(), RuleFixes.describe(relationship, rule.fix()));
                }
            }
            item.setImage(0, RuleDetails.icon(rule.severity()));
        }
        if(!shown.isEmpty()) {
            table.setSelection(Math.min(keep, shown.size() - 1));
        }
        details.show(selected() == null ? null : selected().broken());
        table.getParent().layout(true, true);
    }

    /** Opens the row's first view, with the relationship or element selected. */
    private void showOnView(Row row) {
        if(row == null || row.views().isEmpty()) {
            return;
        }
        IArchimateDiagramModel view = row.views().iterator().next();
        if(view.getArchimateModel() == null) {
            status.setText("\"" + view.getName() + "\" was deleted since: Check again.");
            return;
        }
        try {
            if(EditorManager.openDiagramEditor(view) instanceof IDiagramModelEditor editor && row.concept() != null) {
                editor.selectObjects(new Object[] { row.concept() });
            }
        }
        catch(RuntimeException ex) {
            ILog.of(BrokenRulesDialog.class).error("Could not show " + view.getName(), ex);
        }
    }

    private void fixButton(TableItem item, Row row, ConnectionRules.Fix rowFix, String tooltip) {
        Button fix = new Button(table, SWT.PUSH);
        fix.setText("Fix: " + rowFix.type().label());
        fix.setToolTipText(tooltip);
        fix.addListener(SWT.Selection, e -> fix(row));
        fix.pack();
        TableEditor editor = new TableEditor(table);
        editor.grabHorizontal = true;
        editor.setEditor(fix, item, COLUMNS.length - 1);
        editors.add(editor);
    }

    private void fix(Row row) {
        if(row.elementFinding() != null) {
            fixElement(row.elementFinding());
            return;
        }
        IArchimateRelationship relationship = row.relationship();
        ConnectionRules.Fix fix = row.rule().fix();
        try {
            String value = null;
            if(fix.type() == FixType.UPDATE_PROPERTY) {
                String current = RuleFixes.currentValue(relationship, fix);
                InputDialog ask = new InputDialog(getShell(), "Update property",
                        RuleFixes.describe(relationship, fix) + (current == null ? "\nIt has no value yet." : "\nCurrent value: \"" + current + "\"."),
                        fix.value() != null ? fix.value() : current == null ? "" : current, null);
                if(ask.open() != Window.OK) {
                    return;
                }
                value = ask.getValue();
            }
            RuleFixes.Planned planned = RuleFixes.plan(relationship, fix, value);
            CommandStack stack = relationship.getArchimateModel() == null ? null
                    : (CommandStack)relationship.getArchimateModel().getAdapter(CommandStack.class);
            if(stack != null) {
                stack.execute(planned.command());
            }
            else {
                planned.command().execute();
            }
            status.setText(planned.done() + " Edit > Undo reverts it.");
        }
        catch(RuleFixes.FixException ex) {
            MessageDialog.openInformation(getShell(), "Fix", ex.getMessage());
            return;
        }
        catch(RuntimeException ex) {
            ILog.of(BrokenRulesDialog.class).error("The fix failed", ex);
            MessageDialog.openError(getShell(), "Fix", "The fix failed: " + ex);
        }
        refresh();
    }

    private void fixElement(ElementFinding finding) {
        try {
            RuleFixes.Planned planned = RuleFixes.plan(finding.element(), finding.rule().fix());
            CommandStack stack = (CommandStack)finding.element().getArchimateModel().getAdapter(CommandStack.class);
            if(stack != null) {
                stack.execute(planned.command());
            }
            else {
                planned.command().execute();
            }
            status.setText(planned.done() + " Edit > Undo reverts it.");
        }
        catch(RuleFixes.FixException ex) {
            MessageDialog.openInformation(getShell(), "Fix", ex.getMessage());
            return;
        }
        catch(RuntimeException ex) {
            ILog.of(BrokenRulesDialog.class).error("The fix failed", ex);
            MessageDialog.openError(getShell(), "Fix", "The fix failed: " + ex);
        }
        refresh();
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IDialogConstants.RETRY_ID, "Check again", false);
        if(action != null) {
            createButton(parent, IDialogConstants.PROCEED_ID, action, true);
            createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
            return;
        }
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, true);
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == IDialogConstants.RETRY_ID) {
            status.setText("");
            refresh();
        }
        else if(buttonId == IDialogConstants.PROCEED_ID) {
            close();
            proceed.run();
        }
        else {
            close();
        }
    }
}
