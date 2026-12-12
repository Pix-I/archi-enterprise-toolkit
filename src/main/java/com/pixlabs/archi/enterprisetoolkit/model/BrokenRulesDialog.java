package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.SWT;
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

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateRelationship;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.ElementFinding;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.Finding;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.ViewFinding;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.ViewRule;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.FixType;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.Rule;

/**
 * The broken rules found by "Validate", one row per relationship and rule (with the
 * views it is drawn on), errors first. A rule with a fix has a Fix button: the fix is
 * applied at once (Edit > Undo reverts it) and the list is checked again. The window
 * doesn't block Archi, so the views can be looked at while fixing.
 */
class BrokenRulesDialog extends Dialog {

    /**
     * One broken rule: a relationship, the rule, and the views it is drawn on; or a view rule
     * (viewFinding) and the view that breaks it; or an element rule (elementFinding) and the
     * views the element breaks it on. Only one of rule, viewFinding and elementFinding is set.
     */
    record Row(IArchimateRelationship relationship, Rule rule, ViewFinding viewFinding, ElementFinding elementFinding, Set<String> views) {

        ConnectionRules.Severity severity() {
            return rule != null ? rule.severity() : viewFinding != null ? viewFinding.rule().severity() : elementFinding.rule().severity();
        }
    }

    private static final String[] COLUMNS = { "Severity", "Rule", "Source", "Relationship", "Target", "Views", "Fix" };
    private static final int[] WIDTHS = { 70, 400, 190, 100, 190, 130, 170 };

    private final String diagramType;
    private final List<IArchimateDiagramModel> views;
    private final ConnectionRules rules;
    private final List<TableEditor> editors = new ArrayList<>();
    private Label summary;
    private Label status;
    private Table table;

    BrokenRulesDialog(Shell parent, String diagramType, List<IArchimateDiagramModel> views, ConnectionRules rules) {
        super(parent);
        this.diagramType = diagramType;
        this.views = views;
        this.rules = rules;
        setShellStyle(SWT.DIALOG_TRIM | SWT.RESIZE | SWT.MAX | SWT.MODELESS);
        setBlockOnOpen(false);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(CheckRulesHandler.TITLE + ": " + diagramType);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        summary = new Label(area, SWT.WRAP);
        summary.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        table = new Table(area, SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL | SWT.H_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 1270;
        data.heightHint = 420;
        table.setLayoutData(data);
        for(int i = 0; i < COLUMNS.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(COLUMNS[i]);
            column.setWidth(WIDTHS[i]);
        }

        status = new Label(area, SWT.WRAP);
        GridData statusData = new GridData(SWT.FILL, SWT.TOP, true, false);
        statusData.widthHint = 1270;
        status.setLayoutData(statusData);

        refresh();
        return area;
    }

    /** The broken rules on the views, grouped by relationship and rule, errors first. */
    static List<Row> rows(ConnectionRules rules, String diagramType, List<IArchimateDiagramModel> views) {
        Map<List<Object>, Row> rows = new LinkedHashMap<>();
        for(IArchimateDiagramModel view : views) {
            if(view.getArchimateModel() == null) {
                continue; // deleted since
            }
            ConnectionRules.ViewResult result = rules.check(view, diagramType);
            for(Finding finding : result.findings()) {
                rows.computeIfAbsent(List.of(finding.relationship(), finding.rule()),
                        k -> new Row(finding.relationship(), finding.rule(), null, null, new LinkedHashSet<>())).views().add(view.getName());
            }
            for(ViewFinding finding : result.viewFindings()) {
                rows.put(List.of(view, finding.rule()), new Row(null, null, finding, null, new LinkedHashSet<>(Set.of(view.getName()))));
            }
            for(ElementFinding finding : result.elementFindings()) {
                // the same element is one row; a missing link is per view, so its views list where it lacks it
                rows.computeIfAbsent(List.of(finding.element(), finding.rule(), finding.problem()),
                        k -> new Row(null, null, null, finding, new LinkedHashSet<>())).views().add(view.getName());
            }
        }
        List<Row> sorted = new ArrayList<>(rows.values());
        sorted.sort(Comparator.comparing(Row::severity).reversed());
        return sorted;
    }

    static String summary(String diagramType, int views, List<Row> rows) {
        String checked = views + (views == 1 ? " view" : " views") + " validated as \"" + diagramType + "\": ";
        if(rows.isEmpty()) {
            return checked + "no broken rules.";
        }
        return checked + rows.size() + (rows.size() == 1 ? " broken rule (" : " broken rules (")
                + count(rows, ConnectionRules.Severity.ERROR, "error", "errors") + ", "
                + count(rows, ConnectionRules.Severity.WARNING, "warning", "warnings") + ", "
                + count(rows, ConnectionRules.Severity.INFO, "info", "info") + ").";
    }

    private static String count(List<Row> rows, ConnectionRules.Severity severity, String one, String many) {
        long n = rows.stream().filter(r -> r.severity() == severity).count();
        return n + " " + (n == 1 ? one : many);
    }

    /** Checks the views again and shows the result. */
    private void refresh() {
        editors.forEach(editor -> {
            if(editor.getEditor() != null) {
                editor.getEditor().dispose();
            }
            editor.dispose();
        });
        editors.clear();
        table.removeAll();

        List<Row> rows = rows(rules, diagramType, views);
        summary.setText(summary(diagramType, views.size(), rows));
        for(Row row : rows) {
            TableItem item = new TableItem(table, SWT.NONE);
            if(row.viewFinding() != null) {
                ViewRule viewRule = row.viewFinding().rule();
                item.setText(new String[] {
                        viewRule.severity().label(),
                        viewRule.number() + (viewRule.reason() == null || viewRule.reason().isEmpty() ? "" : ": " + viewRule.reason()),
                        "Whole view: " + row.viewFinding().count() + " counted (" + viewRule.limits() + ")",
                        "",
                        "",
                        String.join(", ", row.views()),
                        "" });
                continue;
            }
            if(row.elementFinding() != null) {
                ElementFinding finding = row.elementFinding();
                item.setText(new String[] {
                        finding.rule().severity().label(),
                        finding.rule().number() + (finding.rule().reason() == null || finding.rule().reason().isEmpty() ? "" : ": " + finding.rule().reason()),
                        RuleFixes.label(finding.element()) + ": " + finding.problem(),
                        "",
                        "",
                        String.join(", ", row.views()),
                        "" });
                if(finding.rule().fix() != null) {
                    fixButton(table, item, row, finding.rule().fix(), RuleFixes.describe(finding.element(), finding.rule().fix()));
                }
                continue;
            }
            Rule rule = row.rule();
            IArchimateRelationship relationship = row.relationship();
            item.setText(new String[] {
                    rule.severity().label(),
                    rule.number() + (rule.reason() == null || rule.reason().isEmpty() ? "" : ": " + rule.reason()),
                    RuleFixes.label(relationship.getSource()),
                    RuleFixes.type(relationship.eClass()),
                    RuleFixes.label(relationship.getTarget()),
                    String.join(", ", row.views()),
                    "" });
            if(rule.fix() != null) {
                fixButton(table, item, row, rule.fix(), RuleFixes.describe(relationship, rule.fix()));
            }
        }
        table.getParent().layout(true, true);
    }

    private void fixButton(Table table, TableItem item, Row row, ConnectionRules.Fix rowFix, String tooltip) {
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
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, true);
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == IDialogConstants.RETRY_ID) {
            status.setText("");
            refresh();
        }
        else {
            close();
        }
    }
}
