package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

import org.eclipse.core.runtime.ILog;
import org.eclipse.draw2d.IFigure;
import org.eclipse.draw2d.SWTGraphics;
import org.eclipse.draw2d.geometry.Rectangle;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.gef.GraphicalEditPart;
import org.eclipse.gef.GraphicalViewer;
import org.eclipse.gef.LayerConstants;
import org.eclipse.gef.editparts.LayerManager;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.archimatetool.editor.diagram.util.DiagramUtils;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;

/**
 * The top menu's Patterns... and Technology stacks... windows: the templates of the patterns
 * model in a list (a search box filters it), and Import, which asks the element(s) standing
 * for {source} (and {target}) and pastes the selected template onto the open view as drawn
 * (see {@link TemplatePaste}). A pane on the right of the list previews the selected template
 * as it is drawn in the patterns model, with its view's documentation below.
 */
final class TemplateListDialog extends Dialog {

    enum Kind {
        PATTERNS("Patterns", new String[] {"Name", "{source}", "{target}", "Adds"}),
        STACKS("Technology stacks", new String[] {"Name", "Element types", "Technology stack", "Access channel"});

        final String title;
        final String[] columns;

        Kind(String title, String[] columns) {
            this.title = title;
            this.columns = columns;
        }
    }

    /**
     * One row: what it shows, and what it pastes; for a technology stack, the element types it
     * fits and its matching rules (what Import source element gives the new element).
     */
    record Row(String[] cells, IDiagramModelContainer root, EClass sourceType, EClass targetType, List<EClass> types, List<Patterns.Match> rules) {

        Row(String[] cells, IDiagramModelContainer root, EClass sourceType, EClass targetType) {
            this(cells, root, sourceType, targetType, sourceType == null ? List.of() : List.of(sourceType), List.of());
        }
    }

    private static final int IMPORT = IDialogConstants.CLIENT_ID + 1;
    private static final int APPLY = IDialogConstants.CLIENT_ID + 2;
    private static final int IMPORT_AS_IS = IDialogConstants.CLIENT_ID + 3;

    private final Kind kind;
    private final List<Row> rows;
    private final IArchimateDiagramModel view;
    private Table table;
    private Text search;
    private final List<Row> shown = new ArrayList<>();
    private Canvas preview;
    private Text documentation;
    /** The previews drawn so far, by row; disposed with the window. */
    private final Map<Row, Image> previews = new IdentityHashMap<>();
    /** White space around a previewed template. */
    private static final int PREVIEW_MARGIN = 10;

    TemplateListDialog(Shell shell, Kind kind, List<Row> rows, IArchimateDiagramModel view) {
        super(shell);
        this.kind = kind;
        this.rows = rows;
        this.view = view;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    /** The rows of the kind, from the patterns model built into the plugin. */
    static List<Row> rows(Kind kind) throws Exception {
        List<Row> result = new ArrayList<>();
        if(kind == Kind.PATTERNS) {
            for(Patterns.Pattern p : Patterns.get()) {
                IDiagramModelContainer root = Patterns.root(p);
                result.add(new Row(new String[] {p.name(), label(type(p.sourceType())), label(type(p.targetType())), adds(root)},
                        root, type(p.sourceType()), type(p.targetType())));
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
                types.sort((a, b) -> label(a).compareToIgnoreCase(label(b)));
                List<String> labels = types.stream().map(TemplateListDialog::label).toList();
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
                if(!name.equals("{source}") && !name.equals("{target}") && !names.contains(name)) {
                    names.add(name);
                }
            }
        }
        return String.join(", ", names);
    }

    private static EClass type(String name) {
        return name == null || name.isBlank() ? null : (EClass)IArchimatePackage.eINSTANCE.getEClassifier(name);
    }

    static String label(EClass type) {
        return type == null ? "" : RuleFixes.type(type);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(kind.title);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));
        Label note = new Label(area, SWT.WRAP);
        if(kind == Kind.STACKS) {
            note.setText(view == null
                    ? "Open a view to work on: the buttons below add the selected technology stack to it."
                    : "On \"" + view.getName() + "\":\n"
                            + "Import source element: a new element fitting the stack (its type, and its matching rules as properties).\n"
                            + "Import template: the template pasted as it is drawn, below what the view holds.\n"
                            + "Apply template: the template pasted around an element of the view you pick.");
        }
        else {
            note.setText(view == null
                    ? "Open a view to work on: Apply template pastes the selected template onto it."
                    : "Apply template: the template pasted onto \"" + view.getName() + "\", below what it holds, around elements you pick (or name).");
        }
        note.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        search = new Text(area, SWT.SEARCH | SWT.ICON_SEARCH | SWT.ICON_CANCEL);
        search.setMessage("Search");
        search.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        search.addModifyListener(e -> fill());
        SashForm sash = new SashForm(area, SWT.HORIZONTAL);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 1180;
        data.heightHint = 420;
        sash.setLayoutData(data);
        table = new Table(sash, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        Composite right = new Composite(sash, SWT.NONE);
        GridLayout rightLayout = new GridLayout(1, false);
        rightLayout.marginWidth = 0;
        rightLayout.marginHeight = 0;
        right.setLayout(rightLayout);
        preview = new Canvas(right, SWT.BORDER | SWT.DOUBLE_BUFFERED);
        preview.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        preview.setBackground(preview.getDisplay().getSystemColor(SWT.COLOR_WHITE));
        preview.addPaintListener(e -> paintPreview(e.gc));
        preview.addListener(SWT.Resize, e -> preview.redraw());
        preview.addDisposeListener(e -> {
            previews.values().forEach(image -> {
                if(image != null) {
                    image.dispose();
                }
            });
            previews.clear();
        });
        new Label(right, SWT.NONE).setText("Documentation:");
        documentation = new Text(right, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL | SWT.READ_ONLY);
        GridData documentationData = new GridData(SWT.FILL, SWT.FILL, true, false);
        documentationData.heightHint = 110;
        documentationData.widthHint = 200; // wraps to the pane instead of widening it
        documentation.setLayoutData(documentationData);
        sash.setWeights(new int[] {65, 35});
        int[] widths = kind == Kind.PATTERNS ? new int[] {200, 150, 150, 260} : new int[] {220, 200, 160, 160};
        for(int i = 0; i < kind.columns.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(kind.columns[i]);
            column.setWidth(widths[i]);
        }
        table.addListener(SWT.Selection, e -> update());
        table.addListener(SWT.DefaultSelection, e -> applySelected());
        fill();
        return area;
    }

    private void fill() {
        String wanted = search.getText().strip().toLowerCase(Locale.ROOT);
        table.removeAll();
        shown.clear();
        for(Row row : rows) {
            if(!wanted.isEmpty() && !String.join(" ", row.cells()).toLowerCase(Locale.ROOT).contains(wanted)) {
                continue;
            }
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(row.cells());
            shown.add(row);
        }
        update();
    }

    private void update() {
        for(int id : new int[] {IMPORT, IMPORT_AS_IS, APPLY}) {
            if(getButton(id) != null) {
                getButton(id).setEnabled(view != null && table.getSelectionIndex() >= 0);
            }
        }
        if(preview != null) {
            preview.redraw();
        }
        if(documentation != null) {
            int index = table.getSelectionIndex();
            documentation.setText(index < 0 ? "" : documentationOf(shown.get(index)));
        }
    }

    /** The documentation of the template's view in the patterns model (for a grouping, of the view holding it). */
    private static String documentationOf(Row row) {
        IDiagramModelContainer root = row.root();
        IDiagramModel diagram = root instanceof IDiagramModel whole ? whole
                : root instanceof IDiagramModelObject figure ? figure.getDiagramModel() : null;
        String text = diagram == null ? null : diagram.getDocumentation();
        return text == null || text.isBlank() ? "(The view has no documentation.)" : text.strip();
    }

    /** The selected template, shrunk to fit the pane (never enlarged) and centred; or a hint. */
    private void paintPreview(GC gc) {
        org.eclipse.swt.graphics.Rectangle area = preview.getClientArea();
        int index = table.getSelectionIndex();
        Image image = index < 0 ? null : previews.computeIfAbsent(shown.get(index), row -> render(preview.getDisplay(), row));
        if(image == null) {
            String hint = index < 0 ? "Select a template to preview it." : "No preview for this template.";
            gc.setForeground(preview.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
            Point size = gc.textExtent(hint);
            gc.drawText(hint, Math.max(0, (area.width - size.x) / 2), Math.max(0, (area.height - size.y) / 2), true);
            return;
        }
        org.eclipse.swt.graphics.Rectangle bounds = image.getBounds();
        double scale = Math.min(1, Math.min(area.width / (double)bounds.width, area.height / (double)bounds.height));
        int width = Math.max(1, (int)(bounds.width * scale));
        int height = Math.max(1, (int)(bounds.height * scale));
        gc.setAntialias(SWT.ON);
        gc.setInterpolation(SWT.HIGH);
        gc.drawImage(image, 0, 0, bounds.width, bounds.height, (area.width - width) / 2, (area.height - height) / 2, width, height);
    }

    /**
     * The template as drawn in the patterns model: its whole view, or only the part of the view
     * its grouping covers (connections included). Null when it can't be drawn.
     */
    // DiagramUtils is deprecated since Archi 5.12, but its replacement (DiagramImageFactory) does not
    // exist before 5.12; DiagramUtils works on every Archi 5.x.
    @SuppressWarnings("deprecation")
    private static Image render(Display display, Row row) {
        IDiagramModelContainer root = row.root();
        IDiagramModel diagram = root instanceof IDiagramModel whole ? whole
                : root instanceof IDiagramModelObject figure ? figure.getDiagramModel() : null;
        if(diagram == null) {
            return null;
        }
        Shell shell = new Shell(display); // never shown: hosts the off-screen viewer
        try {
            GraphicalViewer viewer = DiagramUtils.createViewer(diagram, shell);
            IFigure layer = ((LayerManager)viewer.getEditPartRegistry().get(LayerManager.ID)).getLayer(LayerConstants.PRINTABLE_LAYERS);
            Rectangle crop;
            if(root == diagram) {
                crop = DiagramUtils.getMinimumBounds(layer);
                crop = crop == null ? new Rectangle(0, 0, 100, 100) : crop.getCopy();
            }
            else if(viewer.getEditPartRegistry().get(root) instanceof GraphicalEditPart part && part.getFigure().getParent() != null) {
                crop = part.getFigure().getBounds().getCopy();
                part.getFigure().getParent().translateToAbsolute(crop); // bounds are in the parent's coordinates
            }
            else {
                return null;
            }
            crop.expand(PREVIEW_MARGIN, PREVIEW_MARGIN);
            Image image = new Image(display, Math.max(1, crop.width), Math.max(1, crop.height));
            GC gc = new GC(image);
            SWTGraphics graphics = new SWTGraphics(gc);
            try {
                graphics.setBackgroundColor(display.getSystemColor(SWT.COLOR_WHITE));
                graphics.fillRectangle(0, 0, crop.width, crop.height);
                graphics.translate(-crop.x, -crop.y);
                layer.paint(graphics);
            }
            finally {
                graphics.dispose();
                gc.dispose();
            }
            return image;
        }
        catch(RuntimeException ex) {
            ILog.of(TemplateListDialog.class).error("Could not preview " + row.cells()[0], ex);
            return null;
        }
        finally {
            shell.dispose();
        }
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        if(kind == Kind.STACKS) {
            createButton(parent, IMPORT, "Import source element", false);
            createButton(parent, IMPORT_AS_IS, "Import template", false);
        }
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
        int index = table.getSelectionIndex();
        if(view == null || index < 0) {
            return;
        }
        Row row = shown.get(index);
        try {
            run(TemplatePaste.planAsIs(row.root(), view), row);
        }
        catch(RuntimeException ex) {
            ILog.of(TemplateListDialog.class).error("Could not paste " + row.cells()[0], ex);
            MessageDialog.openError(getShell(), kind.title, "Could not paste \"" + row.cells()[0] + "\":\n" + ex.getMessage());
        }
    }

    /**
     * Import source element (technology stacks): a new element that fits the stack's matching rules
     * (its type, and each rule as a property), added to the model and drawn on the open view.
     * The stack itself is not drawn.
     */
    private void importSelected() {
        int index = table.getSelectionIndex();
        if(view == null || index < 0 || kind != Kind.STACKS) {
            return;
        }
        Row row = shown.get(index);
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
        MessageDialog.openInformation(getShell(), kind.title, "\"" + element.getName() + "\" (" + label(element.eClass()) + ") was created on \""
                + view.getName() + "\", fitting \"" + row.cells()[0] + "\":" + properties + "\n\nEdit > Undo removes it.");
    }

    /** Apply template: the template around elements picked in the model (or named, then created). */
    private void applySelected() {
        int index = table.getSelectionIndex();
        if(view == null || index < 0) {
            return;
        }
        Row row = shown.get(index);
        if(kind == Kind.STACKS) {
            // the stack goes on an element already drawn on the view
            List<EClass> types = row.types().isEmpty() && row.sourceType() != null ? List.of(row.sourceType()) : row.types();
            List<IArchimateElement> candidates = TemplateComponentDialog.candidates(view, types);
            if(candidates.isEmpty()) {
                MessageDialog.openInformation(getShell(), kind.title, "\"" + view.getName() + "\" has no element that \"" + row.cells()[0]
                        + "\" can be applied to (" + String.join(", ", types.stream().map(TemplateListDialog::label).toList())
                        + ").\n\nImport source element creates one.");
                return;
            }
            IArchimateElement component = TemplateComponentDialog.ask(getShell(), row.cells()[0], candidates);
            if(component != null) {
                paste(row, component, null);
            }
            return;
        }
        TemplateEndsDialog ends = new TemplateEndsDialog(getShell(), row.cells()[0], view, row.sourceType(), row.targetType());
        if(ends.open() != OK) {
            return;
        }
        IArchimateElement source = TemplatePaste.end(view.getArchimateModel(), row.sourceType(), ends.sourceName());
        IArchimateElement target = row.targetType() == null ? null
                : TemplatePaste.end(view.getArchimateModel(), row.targetType(), ends.targetName());
        paste(row, source, target);
    }

    /** Runs the paste as one undo step and says what it did. */
    private void run(TemplatePaste.Planned planned, Row row) {
        if(view.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(planned.command());
        }
        else {
            planned.command().execute();
        }
        MessageDialog.openInformation(getShell(), kind.title, "\"" + row.cells()[0] + "\" was pasted onto \"" + view.getName() + "\"."
                + (planned.created().isEmpty() ? "" : "\n\nCreated in the model: " + String.join(", ", planned.created()) + ".")
                + "\n\nEdit > Undo removes it.");
    }

    private void paste(Row row, IArchimateElement source, IArchimateElement target) {
        try {
            run(TemplatePaste.plan(row.root(), view, source, target), row);
        }
        catch(java.util.concurrent.CancellationException ex) {
            // the user cancelled at a technology stack change: nothing pasted
        }
        catch(RuntimeException ex) {
            ILog.of(TemplateListDialog.class).error("Could not paste " + row.cells()[0], ex);
            MessageDialog.openError(getShell(), kind.title, "Could not paste \"" + row.cells()[0] + "\":\n" + ex.getMessage());
        }
    }
}
