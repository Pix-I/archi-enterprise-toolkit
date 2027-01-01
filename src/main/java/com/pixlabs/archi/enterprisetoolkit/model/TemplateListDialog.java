package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.runtime.ILog;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.gef.commands.CommandStack;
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
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IDocumentable;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;

/**
 * Menu bar > Rules & patterns > Search patterns...: the technical patterns, technology stacks and
 * application patterns the plugin uses (built into it, or downloaded by Sync patterns; never those
 * of an open patterns project), filtered by kind and text. The selected one's picture, properties
 * and documentation show on the right. With a view open, Apply template pastes it as drawn around
 * the element(s) chosen for {source} (and {target}) (see {@link TemplatePaste}); Import source
 * element and Import template are for technology stacks. Application patterns are only shown.
 */
final class TemplateListDialog extends Dialog {

    static final String TITLE = "Search patterns";
    private static final String ALL = "All";

    enum Kind {
        PATTERNS, STACKS
    }

    /**
     * One row: what it shows, and what it pastes; for a technology stack, the element types it
     * fits and its matching rules (what Import source element gives the new element).
     */
    record Row(String[] cells, IDiagramModelContainer root, EClass sourceType, EClass targetType, List<EClass> types, List<Patterns.Match> rules,
            java.util.LinkedHashMap<String, EClass> targets) {

        Row(String[] cells, IDiagramModelContainer root, EClass sourceType, EClass targetType, List<EClass> types, List<Patterns.Match> rules) {
            this(cells, root, sourceType, targetType, types, rules, targets(targetType));
        }

        Row(String[] cells, IDiagramModelContainer root, EClass sourceType, EClass targetType) {
            this(cells, root, sourceType, targetType, sourceType == null ? List.of() : List.of(sourceType), List.of());
        }

        private static java.util.LinkedHashMap<String, EClass> targets(EClass targetType) {
            java.util.LinkedHashMap<String, EClass> targets = new java.util.LinkedHashMap<>();
            if(targetType != null) {
                targets.put("target", targetType);
            }
            return targets;
        }
    }

    private static final int IMPORT = IDialogConstants.CLIENT_ID + 1;
    private static final int APPLY = IDialogConstants.CLIENT_ID + 2;
    private static final int IMPORT_AS_IS = IDialogConstants.CLIENT_ID + 3;

    /** A pattern in the list. stack: a technology stack; row: what it applies, or null for an application pattern; linked: to the application selected. */
    record Entry(String name, String kind, boolean stack, Row row, IDiagramModelContainer root, String folder, String appliesTo, boolean linked) {

        /** What has the template's properties: the view, or the grouping holding it. */
        IProperties owner() {
            return root instanceof IDiagramModelArchimateObject figure ? figure.getArchimateElement() : (IProperties)root;
        }

        boolean contains(String text) {
            StringBuilder all = new StringBuilder(name).append(' ').append(folder).append(' ').append(appliesTo);
            if(row != null) {
                all.append(' ').append(String.join(" ", row.cells()));
            }
            for(IProperty property : owner().getProperties()) {
                all.append(' ').append(property.getKey()).append(' ').append(property.getValue());
            }
            return all.toString().toLowerCase(Locale.ROOT).contains(text);
        }
    }

    private final List<Entry> entries;
    private final IArchimateDiagramModel view;
    /** The application component selected, or null: its linked patterns can be listed alone. */
    private final IArchimateElement application;
    private Combo kindFilter;
    private Button onlyLinked;
    private Text search;
    private Label counts;
    private Table table;
    private final List<Entry> shown = new ArrayList<>();
    private Canvas preview;
    private Text details;
    private MarkdownView documentation;
    /** The previews drawn so far; disposed with the window. */
    private final Map<Entry, Image> previews = new IdentityHashMap<>();

    TemplateListDialog(Shell shell, List<Entry> entries, IArchimateDiagramModel view, IArchimateElement application) {
        super(shell);
        this.entries = entries;
        this.view = view;
        this.application = application;
        setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
    }

    /** The patterns the plugin uses, by folder then name. application: the names of the application selected (none: empty). */
    static List<Entry> entries(List<String> application) throws Exception {
        Set<String> names = new HashSet<>();
        application.forEach(name -> names.add(DuplicateNames.normalise(name)));
        List<Entry> result = new ArrayList<>();
        for(Kind kind : Kind.values()) {
            for(Row row : rows(kind)) {
                String types = String.join(", ", row.types().stream().map(TemplateViews::label).toList());
                String targets = String.join(", ", row.targets().entrySet().stream()
                        .map(t -> TemplateViews.label(t.getValue()) + (row.targets().size() > 1 ? " ({" + t.getKey() + "})" : "")).toList());
                String linked = LinkedPatterns.applicationOf(row.root());
                result.add(new Entry(row.cells()[0], TemplateKind.KINDS.get(kind == Kind.STACKS ? TemplateViews.STACK : TemplateViews.PATTERN),
                        kind == Kind.STACKS, row, row.root(), folder(row.root()), targets.isEmpty() ? types : types + " \u2192 " + targets,
                        linked != null && names.contains(DuplicateNames.normalise(linked))));
            }
        }
        for(Patterns.ApplicationPattern pattern : Patterns.applicationPatterns()) {
            IDiagramModelContainer root = Patterns.root(pattern);
            result.add(new Entry(pattern.name(), TemplateKind.KINDS.get(TemplateViews.APPLICATION_PATTERN), false, null, root, folder(root),
                    String.join(", ", PatternProject.named(root, "{source}").stream().map(e -> TemplateViews.label(e.eClass())).distinct().toList()), false));
        }
        result.sort(Comparator.comparing((Entry e) -> e.folder() + "/" + e.name(), String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    private static String folder(IDiagramModelContainer root) {
        IDiagramModel diagram = root instanceof IDiagramModelObject figure ? figure.getDiagramModel() : (IDiagramModel)root;
        return diagram instanceof IArchimateDiagramModel in ? PatternProject.folderOf(in) : "";
    }

    /** The rows of the kind, from the patterns model built into the plugin. */
    static List<Row> rows(Kind kind) throws Exception {
        List<Row> result = new ArrayList<>();
        if(kind == Kind.PATTERNS) {
            for(Patterns.Pattern p : Patterns.get()) {
                IDiagramModelContainer root = Patterns.root(p);
                // the targets: {target}, or {target1}, {target2}... each with its type
                java.util.LinkedHashMap<String, EClass> targets = new java.util.LinkedHashMap<>();
                for(Patterns.Target t : p.targets()) {
                    targets.put(t.key(), type(t.type()));
                }
                String targetCell = p.multi() ? String.join(", ", p.targets().stream().map(t -> TemplateViews.label(type(t.type())) + " ({" + t.key() + "})").toList())
                        : TemplateViews.label(type(p.targetType()));
                EClass sourceType = type(p.sourceType());
                result.add(new Row(new String[] {p.name(), TemplateViews.label(sourceType), targetCell, adds(root)},
                        root, sourceType, type(p.targetType()), sourceType == null ? List.of() : List.of(sourceType), List.of(), targets));
            }
        }
        else {
            for(Patterns.Stack s : Patterns.stacks()) {
                List<EClass> types = new ArrayList<>();
                for(String t : s.types()) {
                    if(type(t) != null) {
                        types.add(type(t));
                    }
                }
                types.sort((a, b) -> TemplateViews.label(a).compareToIgnoreCase(TemplateViews.label(b)));
                List<String> labels = types.stream().map(TemplateViews::label).toList();
                result.add(new Row(new String[] {s.name(), String.join(", ", labels), rule(s, "technology-stack"), rule(s, StatusProperty.accessChannel().propertyName())},
                        Patterns.root(s), type(s.sourceType()), null, List.copyOf(types), s.match()));
            }
        }
        return result;
    }

    private static String rule(Patterns.Stack stack, String key) {
        List<String> values = new ArrayList<>();
        for(Patterns.Match m : stack.match()) {
            if(m.key() != null && m.key().strip().equalsIgnoreCase(key)) {
                values.add(m.value());
            }
        }
        return String.join(", ", values);
    }

    /** The names of the elements the template adds besides {source} and {target}. */
    private static String adds(IDiagramModelContainer root) {
        List<String> names = new ArrayList<>();
        for(var it = root.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
                String name = figure.getArchimateElement().getName() == null ? "" : figure.getArchimateElement().getName().strip();
                if(TemplateViews.endKey(name) == null && !names.contains(name)) {
                    names.add(name);
                }
            }
        }
        return String.join(", ", names);
    }

    private static EClass type(String name) {
        return name == null || name.isBlank() ? null : (EClass)IArchimatePackage.eINSTANCE.getEClassifier(name);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE);
        shell.addDisposeListener(e -> {
            previews.values().forEach(image -> {
                if(image != null) {
                    image.dispose();
                }
            });
            previews.clear();
        });
    }

    @Override
    protected Point getInitialSize() {
        return new Point(1150, 720);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        Label note = new Label(area, SWT.WRAP);
        PatternFiles.Source source = PatternFiles.source();
        note.setText((source == null ? "The patterns built into the plugin." : "The patterns downloaded by Sync patterns (" + source.branch() + ", " + source.synced() + ").")
                + (view == null ? " Open a view to apply one: the buttons below need it." : " Apply template pastes the selected one onto \"" + view.getName()
                        + "\", below what it holds, around elements you choose. For a technology stack, Import source element creates an element that fits it,"
                        + " and Import template pastes it as it is drawn."));
        GridData noteData = new GridData(SWT.FILL, SWT.TOP, true, false);
        noteData.widthHint = 900;
        note.setLayoutData(noteData);

        Composite filters = new Composite(area, SWT.NONE);
        filters.setLayout(new GridLayout(application == null ? 5 : 6, false));
        filters.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        new Label(filters, SWT.NONE).setText("Kind:");
        kindFilter = new Combo(filters, SWT.READ_ONLY);
        kindFilter.add(ALL);
        for(String kind : List.of(TemplateViews.PATTERN, TemplateViews.APPLICATION_PATTERN, TemplateViews.STACK)) {
            kindFilter.add(TemplateKind.KINDS.get(kind));
        }
        kindFilter.select(0);
        new Label(filters, SWT.NONE).setText("Search:");
        search = new Text(filters, SWT.BORDER | SWT.SEARCH | SWT.ICON_CANCEL);
        search.setMessage("name, folder or property");
        search.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        if(application != null) {
            boolean any = entries.stream().anyMatch(Entry::linked);
            onlyLinked = new Button(filters, SWT.CHECK);
            onlyLinked.setText(("Only linked to " + application.getName().strip() + (any ? "" : " (none)")).replace("&", "&&"));
            onlyLinked.setSelection(any);
            onlyLinked.setEnabled(any);
            onlyLinked.addListener(SWT.Selection, e -> fill());
        }
        counts = new Label(filters, SWT.NONE);
        counts.setLayoutData(new GridData(SWT.END, SWT.CENTER, false, false));
        kindFilter.addListener(SWT.Selection, e -> fill());
        search.addListener(SWT.Modify, e -> fill());

        SashForm sash = new SashForm(area, SWT.HORIZONTAL);
        sash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        table = new Table(sash, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        for(String[] column : new String[][] {{"Name", "210"}, {"Kind", "130"}, {"Folder", "130"}, {"Applies to", "220"}}) {
            TableColumn c = new TableColumn(table, SWT.NONE);
            c.setText(column[0]);
            c.setWidth(Integer.parseInt(column[1]));
        }
        table.addListener(SWT.Selection, e -> update());
        table.addListener(SWT.DefaultSelection, e -> applySelected());

        SashForm right = new SashForm(sash, SWT.VERTICAL);
        preview = new Canvas(right, SWT.BORDER | SWT.DOUBLE_BUFFERED);
        preview.setBackground(preview.getDisplay().getSystemColor(SWT.COLOR_WHITE));
        preview.addPaintListener(e -> {
            Entry entry = selected();
            Image image = entry == null ? null : previews.computeIfAbsent(entry, t -> TemplateImages.render(preview.getDisplay(), t.root()));
            TemplateImages.paint(e.gc, preview.getClientArea(), image, entry == null ? "Select a pattern to see it." : "No picture for this pattern.");
        });
        preview.addListener(SWT.Resize, e -> preview.redraw());
        details = new Text(right, SWT.BORDER | SWT.MULTI | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL);
        documentation = new MarkdownView(right);
        right.setWeights(45, 25, 30);
        sash.setWeights(60, 40);
        fill();
        search.setFocus();
        return area;
    }

    private void fill() {
        Entry before = selected();
        String kind = kindFilter.getText();
        String text = search.getText().strip().toLowerCase(Locale.ROOT);
        shown.clear();
        table.removeAll();
        for(Entry entry : entries) {
            if((ALL.equals(kind) || kind.equals(entry.kind())) && (onlyLinked == null || !onlyLinked.getSelection() || entry.linked())
                    && (text.isEmpty() || entry.contains(text))) {
                shown.add(entry);
                new TableItem(table, SWT.NONE).setText(new String[] {entry.name(), entry.kind(), entry.folder(), entry.appliesTo()});
            }
        }
        table.setSelection(shown.indexOf(before));
        counts.setText(shown.size() + " of " + entries.size() + " patterns");
        counts.getParent().layout();
        update();
    }

    private Entry selected() {
        int index = table.getSelectionIndex();
        return index < 0 || index >= shown.size() ? null : shown.get(index);
    }

    private void update() {
        Entry entry = selected();
        boolean applies = view != null && entry != null && entry.row() != null;
        for(int id : new int[] {IMPORT, IMPORT_AS_IS, APPLY}) {
            if(getButton(id) != null) {
                getButton(id).setEnabled(applies && (id == APPLY || entry.stack()));
            }
        }
        preview.redraw();
        if(entry == null) {
            details.setText("");
            documentation.set("");
            return;
        }
        StringBuilder text = new StringBuilder(entry.name()).append(" (").append(entry.kind()).append(")\n");
        PatternToolboxDialog.describe(text, entry.owner(), entry.root(),
                entry.owner().getProperties().stream().filter(p -> !TemplateStatus.isKey(p.getKey())).toList());
        details.setText(text.toString());
        documentation.set(documentationOf(entry));
    }

    /** The documentation of the template: that of its grouping, else of its view. */
    private static String documentationOf(Entry entry) {
        String own = entry.owner() instanceof IDocumentable d ? d.getDocumentation() : null;
        if(own != null && !own.isBlank()) {
            return own.strip();
        }
        IDiagramModel diagram = entry.root() instanceof IDiagramModelObject figure ? figure.getDiagramModel() : (IDiagramModel)entry.root();
        String text = diagram.getDocumentation();
        return text == null || text.isBlank() ? "*No documentation.*" : text.strip();
    }

    /** The documentation of the template's view in the patterns model (for a grouping, of the view holding it). */
    static String documentationOf(Row row) {
        IDiagramModelContainer root = row.root();
        IDiagramModel diagram = root instanceof IDiagramModel whole ? whole
                : root instanceof IDiagramModelObject figure ? figure.getDiagramModel() : null;
        String text = diagram == null ? null : diagram.getDocumentation();
        return text == null || text.isBlank() ? "(The view has no documentation.)" : text.strip();
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IMPORT, "Import source element", false);
        createButton(parent, IMPORT_AS_IS, "Import template", false);
        createButton(parent, APPLY, "Apply template", false);
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, true);
        update();
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == IMPORT) {
            importSelected();
        }
        else if(buttonId == IMPORT_AS_IS) {
            importAsIs();
        }
        else if(buttonId == APPLY) {
            applySelected();
        }
        else if(buttonId == IDialogConstants.CLOSE_ID) {
            close();
        }
        else {
            super.buttonPressed(buttonId);
        }
    }

    /** Import template (technology stacks): the template pasted onto the open view as it is drawn, nothing filled. */
    private void importAsIs() {
        Entry entry = selected();
        if(view == null || entry == null || !entry.stack()) {
            return;
        }
        Row row = entry.row();
        try {
            run(TemplatePaste.planAsIs(row.root(), view), row);
        }
        catch(RuntimeException ex) {
            ILog.of(TemplateListDialog.class).error("Could not paste " + row.cells()[0], ex);
            MessageDialog.openError(getShell(), TITLE, "Could not paste \"" + row.cells()[0] + "\":\n" + ex.getMessage());
        }
    }

    /**
     * Import source element (technology stacks): a new element that fits the stack's matching rules
     * (its type, and each rule as a property), added to the model and drawn on the open view.
     * The stack itself is not drawn.
     */
    private void importSelected() {
        Entry entry = selected();
        if(view == null || entry == null || !entry.stack()) {
            return;
        }
        Row row = entry.row();
        TemplateNewDialog dialog = new TemplateNewDialog(getShell(), row);
        if(dialog.open() != OK) {
            return;
        }
        IArchimateElement element = (IArchimateElement)IArchimateFactory.eINSTANCE.create(dialog.sourceType());
        element.setName(dialog.sourceName());
        dialog.properties().forEach((key, value) -> element.getProperties().add(IArchimateFactory.eINSTANCE.createProperty(key, value)));
        TemplatePaste.NewElement planned = TemplatePaste.newElement(view, element);
        if(view.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(planned.command());
        }
        else {
            planned.command().execute();
        }
        for(var reference : org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage().getEditorReferences()) {
            if(reference.getEditor(false) instanceof com.archimatetool.editor.diagram.IDiagramModelEditor editor && editor.getModel() == view) {
                editor.selectObjects(new Object[] {planned.figure()});
            }
        }
        StringBuilder properties = new StringBuilder();
        dialog.properties().forEach((key, value) -> properties.append("\n  ").append(key).append(" = ").append(value));
        MessageDialog.openInformation(getShell(), TITLE, "\"" + element.getName() + "\" (" + TemplateViews.label(element.eClass()) + ") was created on \""
                + view.getName() + "\", fitting \"" + row.cells()[0] + "\":" + properties + "\n\nEdit > Undo removes it.");
    }

    /** Apply template: the template around elements picked in the model (or named, then created). */
    private void applySelected() {
        Entry entry = selected();
        if(view == null || entry == null || entry.row() == null) {
            return;
        }
        Row row = entry.row();
        if(entry.linked()) {
            // linked to the application selected: that is its source
            LinkedPatternsDialog.apply(getShell(), TITLE, new LinkedPatterns.Linked(entry.stack(), row), application.getName().strip(), application, view);
            return;
        }
        if(entry.stack()) {
            // the stack goes on an element already drawn on the view
            List<EClass> types = row.types().isEmpty() && row.sourceType() != null ? List.of(row.sourceType()) : row.types();
            List<IArchimateElement> candidates = TemplateComponentDialog.candidates(view, types);
            if(candidates.isEmpty()) {
                MessageDialog.openInformation(getShell(), TITLE, "\"" + view.getName() + "\" has no element that \"" + row.cells()[0]
                        + "\" can be applied to (" + String.join(", ", types.stream().map(TemplateViews::label).toList())
                        + ").\n\nImport source element creates one.");
                return;
            }
            IArchimateElement component = TemplateComponentDialog.ask(getShell(), row.cells()[0], candidates);
            if(component != null) {
                paste(row, component, java.util.Map.of());
            }
            return;
        }
        TemplateEndsDialog ends = new TemplateEndsDialog(getShell(), row.cells()[0], view, row.sourceType(), row.targets());
        if(ends.open() != OK) {
            return;
        }
        IArchimateElement source = TemplatePaste.end(view.getArchimateModel(), row.sourceType(), ends.sourceName());
        java.util.Map<String, IArchimateElement> targets = new java.util.LinkedHashMap<>();
        row.targets().forEach((key, type) -> targets.put(key, TemplatePaste.end(view.getArchimateModel(), type, ends.targetNames().get(key))));
        paste(row, source, targets);
    }

    /** Runs the paste as one undo step and says what it did. */
    private void run(TemplatePaste.Planned planned, Row row) {
        if(view.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(planned.command());
        }
        else {
            planned.command().execute();
        }
        MessageDialog.openInformation(getShell(), TITLE, "\"" + row.cells()[0] + "\" was pasted onto \"" + view.getName() + "\"."
                + (planned.created().isEmpty() ? "" : "\n\nCreated in the model: " + String.join(", ", planned.created()) + ".")
                + "\n\nEdit > Undo removes it.");
    }

    private void paste(Row row, IArchimateElement source, java.util.Map<String, IArchimateElement> targets) {
        try {
            run(TemplatePaste.plan(row.root(), view, source, targets), row);
        }
        catch(java.util.concurrent.CancellationException ex) {
            // the user cancelled at a technology stack change: nothing pasted
        }
        catch(RuntimeException ex) {
            ILog.of(TemplateListDialog.class).error("Could not paste " + row.cells()[0], ex);
            MessageDialog.openError(getShell(), TITLE, "Could not paste \"" + row.cells()[0] + "\":\n" + ex.getMessage());
        }
    }
}
