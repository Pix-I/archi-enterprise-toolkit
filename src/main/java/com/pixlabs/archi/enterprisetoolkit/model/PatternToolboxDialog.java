package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.archimatetool.editor.ui.services.EditorManager;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;

/**
 * Menu bar > Rules & patterns > Manage patterns... (with Admin ticked in Preferences > Release): the templates of the open patterns project with
 * their kind, status and the mistakes the build would skip them for, filtered by status, kind
 * and text. The selected template's picture, its properties and those of its {source} and
 * {target} show on the right. Set status (several at once), Mark problems invalid, Open view.
 */
public class PatternToolboxDialog extends Dialog {

    static final String TITLE = "Manage patterns";
    private static final String ALL = "All";
    private static final String NOT_BUILT = "Not built (invalid, new or with problems)";

    private final IArchimateModel model;
    private List<PatternProject.Template> templates = List.of();
    private final List<PatternProject.Template> shown = new ArrayList<>();
    private final Map<PatternProject.Template, Image> pictures = new HashMap<>();

    private Combo statusFilter;
    private Combo kindFilter;
    private Text search;
    private Label counts;
    private Table table;
    private Canvas preview;
    private Text details;
    private MarkdownView documentation;

    public PatternToolboxDialog(Shell shell, IArchimateModel model) {
        super(shell);
        this.model = model;
        setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE + ": " + model.getName());
        shell.addDisposeListener(e -> disposePictures());
    }

    @Override
    protected Point getInitialSize() {
        return new Point(1150, 720);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        Composite filters = new Composite(area, SWT.NONE);
        filters.setLayout(new GridLayout(7, false));
        filters.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        new Label(filters, SWT.NONE).setText("Status:");
        statusFilter = new Combo(filters, SWT.READ_ONLY);
        statusFilter.add(ALL);
        for(String status : TemplateStatus.VALUES) {
            statusFilter.add(TemplateStatusMenuItems.label(status));
        }
        statusFilter.add(NOT_BUILT);
        statusFilter.select(0);
        new Label(filters, SWT.NONE).setText("Kind:");
        kindFilter = new Combo(filters, SWT.READ_ONLY);
        kindFilter.add(ALL);
        TemplateKind.KINDS.values().forEach(kindFilter::add);
        kindFilter.select(0);
        new Label(filters, SWT.NONE).setText("Search:");
        search = new Text(filters, SWT.BORDER | SWT.SEARCH | SWT.ICON_CANCEL);
        search.setMessage("name, folder or property");
        search.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        counts = new Label(filters, SWT.NONE);
        counts.setLayoutData(new GridData(SWT.END, SWT.CENTER, false, false));
        statusFilter.addListener(SWT.Selection, e -> fill());
        kindFilter.addListener(SWT.Selection, e -> fill());
        search.addListener(SWT.Modify, e -> fill());

        SashForm sash = new SashForm(area, SWT.HORIZONTAL);
        sash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        table = new Table(sash, SWT.BORDER | SWT.FULL_SELECTION | SWT.MULTI);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        for(String[] column : new String[][] {{"Name", "220"}, {"Kind", "130"}, {"Status", "110"}, {"Folder", "140"}, {"Problems", "220"}}) {
            TableColumn c = new TableColumn(table, SWT.NONE);
            c.setText(column[0]);
            c.setWidth(Integer.parseInt(column[1]));
        }
        table.addListener(SWT.Selection, e -> showSelected());
        table.addListener(SWT.DefaultSelection, e -> openView());

        SashForm right = new SashForm(sash, SWT.VERTICAL);
        preview = new Canvas(right, SWT.BORDER | SWT.DOUBLE_BUFFERED);
        preview.addPaintListener(e -> {
            PatternProject.Template selected = selected().size() == 1 ? selected().get(0) : null;
            Image image = selected == null ? null : pictures.computeIfAbsent(selected, t -> TemplateImages.render(preview.getDisplay(), t.root()));
            TemplateImages.paint(e.gc, preview.getClientArea(), image, selected == null ? "Select a template to see its view." : "No picture for this template.");
        });
        details = new Text(right, SWT.BORDER | SWT.MULTI | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL);
        // the documentation (a pattern request's description) as Markdown, for reviewers
        documentation = new MarkdownView(right);
        right.setWeights(45, 25, 30);
        sash.setWeights(55, 45);

        Composite actions = new Composite(area, SWT.NONE);
        actions.setLayout(new GridLayout(5, false));
        Button status = button(actions, "Set status ▾");
        Menu menu = new Menu(status);
        for(String value : TemplateStatus.VALUES) {
            MenuItem item = new MenuItem(menu, SWT.PUSH);
            item.setText(TemplateStatusMenuItems.label(value));
            item.addListener(SWT.Selection, e -> setStatus(value));
        }
        status.addListener(SWT.Selection, e -> {
            Point at = status.toDisplay(0, status.getSize().y);
            menu.setLocation(at);
            menu.setVisible(true);
        });
        button(actions, "Mark problems invalid").addListener(SWT.Selection, e -> markInvalid());
        button(actions, "Open view").addListener(SWT.Selection, e -> openView());
        button(actions, "Refresh").addListener(SWT.Selection, e -> refresh());
        Label hint = new Label(actions, SWT.NONE);
        hint.setText("Invalid and new templates (and those with problems) are not built into the plugin.");

        refresh();
        return area;
    }

    private static Button button(Composite parent, String text) {
        Button button = new Button(parent, SWT.PUSH);
        button.setText(text);
        return button;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, true);
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == IDialogConstants.CLOSE_ID) {
            close();
        }
        else {
            super.buttonPressed(buttonId);
        }
    }

    /** Reads the templates again (after changes in the model). */
    private void refresh() {
        List<PatternProject.Template> before = selected();
        disposePictures();
        templates = PatternProject.templates(model);
        fill();
        // keep the selection, by owner
        List<Integer> keep = new ArrayList<>();
        for(int i = 0; i < shown.size(); i++) {
            for(PatternProject.Template old : before) {
                if(old.owner() == shown.get(i).owner()) {
                    keep.add(i);
                }
            }
        }
        table.setSelection(keep.stream().mapToInt(Integer::intValue).toArray());
        showSelected();
    }

    private void fill() {
        shown.clear();
        table.removeAll();
        String status = statusFilter.getText();
        String kind = kindFilter.getText();
        String text = search.getText().strip().toLowerCase(Locale.ROOT);
        Map<String, Integer> byStatus = new LinkedHashMap<>();
        for(PatternProject.Template t : templates) {
            byStatus.merge(t.status(), 1, Integer::sum);
            boolean statusFits = ALL.equals(status) || (NOT_BUILT.equals(status) ? !t.built() : TemplateStatusMenuItems.label(t.status()).equals(status));
            boolean kindFits = ALL.equals(kind) || kind.equals(TemplateKind.KINDS.get(t.kind()));
            if(statusFits && kindFits && (text.isEmpty() || searchable(t).contains(text))) {
                shown.add(t);
                TableItem item = new TableItem(table, SWT.NONE);
                item.setText(new String[] {t.name(), TemplateKind.KINDS.getOrDefault(t.kind(), String.valueOf(t.kind())),
                        TemplateStatusMenuItems.label(t.status()) + (TemplateStatus.of(t.owner()) == null ? " (none)" : ""), t.folder(),
                        String.join("; ", t.problems())});
                if(!t.built()) {
                    item.setForeground(table.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
                }
                if(!t.problems().isEmpty()) {
                    item.setForeground(4, table.getDisplay().getSystemColor(SWT.COLOR_RED));
                }
            }
        }
        StringBuilder summary = new StringBuilder(shown.size() + " of " + templates.size() + " templates");
        for(String value : TemplateStatus.VALUES) {
            if(byStatus.containsKey(value)) {
                summary.append(" | ").append(value).append(": ").append(byStatus.get(value));
            }
        }
        counts.setText(summary.toString());
        counts.getParent().layout();
        showSelected();
    }

    private static String searchable(PatternProject.Template t) {
        StringBuilder text = new StringBuilder(t.name()).append(' ').append(t.folder());
        for(IProperty property : t.owner().getProperties()) {
            text.append(' ').append(property.getKey()).append(' ').append(property.getValue());
        }
        return text.toString().toLowerCase(Locale.ROOT);
    }

    private List<PatternProject.Template> selected() {
        List<PatternProject.Template> result = new ArrayList<>();
        if(table == null || table.isDisposed()) {
            return result;
        }
        for(int index : table.getSelectionIndices()) {
            if(index >= 0 && index < shown.size()) {
                result.add(shown.get(index));
            }
        }
        return result;
    }

    private void showSelected() {
        List<PatternProject.Template> selected = selected();
        preview.redraw();
        if(selected.size() != 1) {
            details.setText(selected.isEmpty() ? "" : selected.size() + " templates selected.");
            documentation.set("");
            return;
        }
        PatternProject.Template t = selected.get(0);
        StringBuilder text = new StringBuilder();
        text.append(t.name()).append(" (").append(TemplateKind.KINDS.getOrDefault(t.kind(), t.kind())).append(", ")
                .append(t.status()).append(t.built() ? ", built" : ", not built").append(")\n");
        if(!t.problems().isEmpty()) {
            text.append("\nProblems:\n");
            t.problems().forEach(p -> text.append("  - ").append(p).append('\n'));
        }
        describe(text, t.owner(), t.root(), t.owner().getProperties());
        String doc = t.owner() instanceof com.archimatetool.model.IDocumentable d ? d.getDocumentation() : null;
        documentation.set(doc == null || doc.isBlank() ? "*No documentation: describe the template (what it is for, how it works) "
                + "in the documentation of its " + (t.owner() instanceof com.archimatetool.model.IArchimateDiagramModel ? "view" : "grouping") + ".*" : doc.strip());
        details.setText(text.toString());
    }

    /** The template's properties (those given, and those a view takes from its folder), then those of its {source} and targets. */
    static void describe(StringBuilder text, IProperties owner, IDiagramModelContainer root, List<IProperty> own) {
        text.append("\nTemplate properties:\n");
        properties(text, own);
        var inherited = owner instanceof com.archimatetool.model.IArchimateDiagramModel view ? TemplateKind.inherited(view) : Map.<String, IProperty>of();
        if(!inherited.isEmpty()) {
            text.append("From its folder:\n");
            properties(text, new ArrayList<>(inherited.values()));
        }
        // the ends: {source} (how many times it is drawn when more than once), then {target} or {target1}, {target2}...
        List<IArchimateElement> ends = new ArrayList<>(PatternProject.named(root, "{source}"));
        PatternProject.drawn(root).stream().filter(e -> TemplateViews.isTargetName(e.getName()))
                .sorted(java.util.Comparator.comparing(e -> String.valueOf(e.getName()).strip())).forEach(ends::add);
        for(IArchimateElement element : ends) {
            int figures = PatternProject.figures(root, element);
            text.append('\n').append(String.valueOf(element.getName()).strip()).append(" (").append(TemplateViews.label(element.eClass()))
                    .append(figures > 1 ? ", drawn " + figures + " times" : "").append("):\n");
            properties(text, element.getProperties());
        }
    }

    private static void properties(StringBuilder text, List<IProperty> properties) {
        if(properties.isEmpty()) {
            text.append("  (none)\n");
        }
        for(IProperty property : properties) {
            text.append("  ").append(property.getKey()).append(" = ").append(property.getValue()).append('\n');
        }
    }

    private void setStatus(String status) {
        List<PatternProject.Template> selected = selected();
        if(selected.isEmpty()) {
            MessageDialog.openInformation(getShell(), TITLE, "Select the templates to change first.");
            return;
        }
        SetTemplateStatusHandler.apply(selected.stream().map(PatternProject.Template::owner).toList(), status);
        refresh();
    }

    private void markInvalid() {
        List<PatternProject.Template> broken = templates.stream()
                .filter(t -> !t.problems().isEmpty() && !TemplateStatus.INVALID.equals(TemplateStatus.of(t.owner()))).toList();
        if(broken.isEmpty()) {
            MessageDialog.openInformation(getShell(), TITLE, "No template with problems is left to mark invalid.");
            return;
        }
        StringBuilder names = new StringBuilder();
        broken.stream().limit(15).forEach(t -> names.append("\n  ").append(t.name()).append(": ").append(t.problems().get(0)));
        if(broken.size() > 15) {
            names.append("\n  ... and ").append(broken.size() - 15).append(" more");
        }
        if(MessageDialog.openQuestion(getShell(), TITLE, "Set the status of these " + broken.size() + " templates to invalid (one undo step)?" + names)) {
            SetTemplateStatusHandler.apply(broken.stream().map(PatternProject.Template::owner).toList(), TemplateStatus.INVALID);
            refresh();
        }
    }

    private void openView() {
        List<PatternProject.Template> selected = selected();
        if(selected.size() == 1) {
            try {
                EditorManager.openDiagramEditor(selected.get(0).view());
            }
            catch(RuntimeException ex) {
                MessageDialog.openError(getShell(), TITLE, "Could not open the view: " + ex.getMessage());
            }
        }
    }

    private void disposePictures() {
        pictures.values().forEach(image -> {
            if(image != null && !image.isDisposed()) {
                image.dispose();
            }
        });
        pictures.clear();
    }
}
