package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.ValidationRule;

/**
 * Menu bar > Rules & patterns > Validation rules...: every validation rule built into the plugin
 * (the rule views of the patterns model), active and inactive. Filters keep the active or
 * inactive ones, those of one diagram type, or those matching a search; a column header sorts
 * by it. The selected rule's details are on the right: what it checks, its fix, a picture of
 * what breaks it, its documentation and links (see {@link RuleDetails}). The window doesn't
 * block Archi.
 */
final class ValidationRulesDialog extends Dialog {

    static final String TITLE = "Validation rules";

    private static final String[] COLUMNS = { "State", "Severity", "Rule", "Applies to", "Kind", "Fix" };
    private static final int[] WIDTHS = { 70, 85, 330, 190, 95, 120 };
    private static final String[] SHOW = { "All rules", "Active rules only", "Inactive rules only" };

    private final ConnectionRules rules;
    private final List<String> diagramTypes;
    private final List<ValidationRule> shown = new ArrayList<>();
    private Combo show;
    private Combo type;
    private Text search;
    private Table table;
    private Label count;
    private RuleDetails details;
    private int sortColumn = -1;
    private boolean sortUp = true;

    ValidationRulesDialog(Shell shell, ConnectionRules rules, List<String> diagramTypes) {
        super(shell);
        this.rules = rules;
        this.diagramTypes = diagramTypes;
        setShellStyle(SWT.DIALOG_TRIM | SWT.RESIZE | SWT.MAX | SWT.MODELESS);
        setBlockOnOpen(false);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        Label intro = new Label(area, SWT.WRAP);
        intro.setText("The rules Archi Toolbox > Validate checks your views against. Active rules are checked; inactive ones are only "
                + "listed here. A rule applies to the views of its diagram types, or to every view when it has none. "
                + "Select a rule to see what it checks, a picture of what breaks it, and where to learn more.");
        GridData introData = new GridData(SWT.FILL, SWT.TOP, true, false);
        introData.widthHint = 1100;
        intro.setLayoutData(introData);

        Composite filters = new Composite(area, SWT.NONE);
        filters.setLayout(new GridLayout(5, false));
        filters.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        show = new Combo(filters, SWT.READ_ONLY);
        show.setItems(SHOW);
        show.select(0);
        show.addListener(SWT.Selection, e -> fill());
        new Label(filters, SWT.NONE).setText("   Diagram type:");
        type = new Combo(filters, SWT.READ_ONLY);
        type.add("Any diagram type");
        diagramTypes.forEach(type::add);
        type.select(0);
        type.setToolTipText("Only the rules a view of this diagram type is checked against (rules for every type included)");
        type.addListener(SWT.Selection, e -> fill());
        new Label(filters, SWT.NONE).setText("   ");
        search = new Text(filters, SWT.SEARCH | SWT.ICON_SEARCH | SWT.ICON_CANCEL);
        search.setMessage("Search names, documentation and what rules check");
        search.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        search.addModifyListener(e -> fill());

        SashForm sash = new SashForm(area, SWT.HORIZONTAL);
        GridData sashData = new GridData(SWT.FILL, SWT.FILL, true, true);
        sashData.widthHint = 1250;
        sashData.heightHint = 520;
        sash.setLayoutData(sashData);

        table = new Table(sash, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE | SWT.V_SCROLL | SWT.H_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        for(int i = 0; i < COLUMNS.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(COLUMNS[i]);
            column.setWidth(WIDTHS[i]);
            column.setToolTipText("Sort by " + COLUMNS[i].toLowerCase(Locale.ROOT));
            int index = i;
            column.addListener(SWT.Selection, e -> sort(index));
        }
        table.addListener(SWT.Selection, e -> details.show(selected()));

        details = new RuleDetails(sash);
        sash.setWeights(58, 42);

        count = new Label(area, SWT.WRAP);
        count.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        fill();
        return area;
    }

    private ValidationRule selected() {
        int index = table.getSelectionIndex();
        return index < 0 || index >= shown.size() ? null : shown.get(index);
    }

    private void sort(int column) {
        sortUp = column == sortColumn ? !sortUp : true;
        sortColumn = column;
        table.setSortColumn(table.getColumn(column));
        table.setSortDirection(sortUp ? SWT.UP : SWT.DOWN);
        fill();
    }

    private static String cell(ValidationRule rule, int column) {
        return switch(column) {
            case 0 -> rule.info().active() ? "Active" : "Inactive";
            case 1 -> rule.severity().label();
            case 2 -> rule.name();
            case 3 -> rule.info().scope();
            case 4 -> rule.info().kind().label();
            default -> rule.fix() == null ? "" : rule.fix().type().label();
        };
    }

    /** Whether the rule fits the filters. */
    private boolean fits(ValidationRule rule) {
        if(show.getSelectionIndex() == 1 && !rule.info().active() || show.getSelectionIndex() == 2 && rule.info().active()) {
            return false;
        }
        if(type.getSelectionIndex() > 0 && !rule.info().appliesTo(type.getText())) {
            return false;
        }
        String words = search.getText().strip().toLowerCase(Locale.ROOT);
        if(words.isEmpty()) {
            return true;
        }
        String text = (rule.name() + " " + rule.info().documentation() + " " + rule.summary() + " " + rule.info().scope() + " "
                + rule.severity().label()).toLowerCase(Locale.ROOT);
        for(String word : words.split("\\s+")) {
            if(!text.contains(word)) {
                return false;
            }
        }
        return true;
    }

    private void fill() {
        ValidationRule keep = selected();
        shown.clear();
        rules.all().stream().filter(this::fits).forEach(shown::add);
        if(sortColumn >= 0) {
            Comparator<ValidationRule> order = sortColumn == 1 ? Comparator.comparing(ValidationRule::severity).reversed()
                    : Comparator.comparing(r -> cell(r, sortColumn).toLowerCase(Locale.ROOT));
            shown.sort(sortUp ? order : order.reversed());
        }
        table.removeAll();
        for(ValidationRule rule : shown) {
            TableItem item = new TableItem(table, SWT.NONE);
            for(int i = 0; i < COLUMNS.length; i++) {
                item.setText(i, cell(rule, i));
            }
            item.setImage(1, RuleDetails.icon(rule.severity()));
            if(!rule.info().active()) {
                item.setForeground(table.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
            }
        }
        int index = keep == null ? -1 : shown.indexOf(keep);
        if(index < 0 && !shown.isEmpty()) {
            index = 0;
        }
        if(index >= 0) {
            table.setSelection(index);
        }
        details.show(selected());

        long active = rules.all().stream().filter(r -> r.info().active()).count();
        count.setText("Showing " + shown.size() + " of " + rules.all().size() + (rules.all().size() == 1 ? " rule" : " rules")
                + " (" + active + " active, " + (rules.all().size() - active) + " inactive). Rules are drawn in the patterns model "
                + "(views with template = rule) and built into the plugin: change them there, then rebuild and reinstall the plugin.");
        count.getParent().layout(true, true);
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, true);
    }

    @Override
    protected void buttonPressed(int buttonId) {
        close();
    }
}
