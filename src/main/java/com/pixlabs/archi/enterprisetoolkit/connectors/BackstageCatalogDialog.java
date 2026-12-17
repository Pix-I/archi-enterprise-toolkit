package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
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
import com.archimatetool.model.IArchimateModel;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Entity;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Ref;
import com.pixlabs.archi.enterprisetoolkit.PropertyValues;

/**
 * "Backstage catalog...": searches the catalog's Components and APIs (by name or title,
 * kind, system and owner), lists them with a check box each, and imports the ticked ones
 * into the model of the open view (or of the selection in the model tree). Options: bring
 * in the linked APIs and components, import the APIs' endpoints, draw on the open view.
 * The pane on the right of the list previews the clicked entity (kind, type, lifecycle,
 * system, owner, description, links, Backstage page), behind a draggable divider.
 * Read only: nothing is sent to Backstage.
 */
public class BackstageCatalogDialog extends Dialog {

    static final String TITLE = "Backstage catalog";
    private static final String NOTHING_SELECTED = "Click a result to preview it here.";
    private static final int IMPORT = IDialogConstants.CLIENT_ID + 1;
    /** The Search button: the dialog's default button. */
    private Button go;

    private final Backstage backstage;
    private final IArchimateModel model;
    private final IArchimateDiagramModel view;

    private Text text;
    private Combo kind;
    private Text system;
    private Text owner;
    private Table table;
    private Text preview;
    private Label status;
    private Button more;
    private Button linked;
    private Button endpoints;
    private Button draw;

    private Backstage.Query query;
    private String nextCursor;
    private int total;
    private final List<Entity> shown = new ArrayList<>();
    private final Set<Ref> ticked = new HashSet<>();
    /** The model's elements by reference and by name, for the "In model" column. */
    private final Map<String, String> inModel = new LinkedHashMap<>();

    public BackstageCatalogDialog(Shell parent, Backstage backstage, IArchimateModel model, IArchimateDiagramModel view) {
        super(parent);
        this.backstage = backstage;
        this.model = model;
        this.view = view;
        setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
        if(model != null) {
            for(var it = model.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IArchimateElement element && Backstage.kindOf(element) != null) {
                    String ref = PropertyValues.of(element, backstage.config().refProperty());
                    if(ref != null && !ref.isBlank()) {
                        inModel.putIfAbsent(Ref.parse(ref, Backstage.kindOf(element)).toString(), element.getName());
                    }
                    inModel.putIfAbsent(Backstage.kindOf(element) + "#" + norm(element.getName()), element.getName());
                }
            }
        }
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE + " - " + backstage.catalog());
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        Composite search = new Composite(area, SWT.NONE);
        search.setLayout(new GridLayout(9, false));
        search.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        new Label(search, SWT.NONE).setText("Name:");
        text = new Text(search, SWT.BORDER | SWT.SEARCH);
        text.setMessage("part of the name or title");
        text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        new Label(search, SWT.NONE).setText("Kind:");
        kind = new Combo(search, SWT.READ_ONLY);
        kind.setItems("Components and APIs", "Components", "APIs");
        kind.select(0);
        new Label(search, SWT.NONE).setText("System:");
        system = new Text(search, SWT.BORDER);
        system.setLayoutData(new GridData(110, SWT.DEFAULT));
        new Label(search, SWT.NONE).setText("Owner:");
        owner = new Text(search, SWT.BORDER);
        owner.setLayoutData(new GridData(110, SWT.DEFAULT));
        go = new Button(search, SWT.PUSH);
        go.setText("Search");
        go.addListener(SWT.Selection, e -> search());
        for(Text field : List.of(text, system, owner)) {
            field.addListener(SWT.DefaultSelection, e -> search());
        }

        // The results on the left, the clicked one previewed on the right
        SashForm results = new SashForm(area, SWT.HORIZONTAL);
        GridData resultsData = new GridData(SWT.FILL, SWT.FILL, true, true);
        resultsData.widthHint = 1250;
        resultsData.heightHint = 360;
        results.setLayoutData(resultsData);
        table = new Table(results, SWT.CHECK | SWT.BORDER | SWT.FULL_SELECTION | SWT.MULTI | SWT.V_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        preview = new Text(results, SWT.MULTI | SWT.READ_ONLY | SWT.BORDER | SWT.WRAP | SWT.V_SCROLL);
        preview.setFont(JFaceResources.getTextFont());
        preview.setText(NOTHING_SELECTED);
        results.setWeights(new int[] {72, 28});
        String[] headers = {"Name", "Kind", "Type", "System", "Owner", "Lifecycle", "In the model as"};
        int[] widths = {220, 90, 90, 130, 130, 90, 160};
        for(int i = 0; i < headers.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(headers[i]);
            column.setWidth(widths[i]);
        }
        table.addListener(SWT.Selection, e -> {
            if(e.item instanceof TableItem item && item.getData() instanceof Entity entity) {
                showPreview(entity);
            }
            if(e.detail == SWT.CHECK && e.item instanceof TableItem item && item.getData() instanceof Entity entity) {
                if(item.getChecked()) {
                    ticked.add(entity.ref());
                }
                else {
                    ticked.remove(entity.ref());
                }
                update();
            }
        });

        Composite below = new Composite(area, SWT.NONE);
        below.setLayout(new GridLayout(4, false));
        below.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        status = new Label(below, SWT.NONE);
        status.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        more = new Button(below, SWT.PUSH);
        more.setText("More results");
        more.addListener(SWT.Selection, e -> load(nextCursor));
        Button all = new Button(below, SWT.PUSH);
        all.setText("Tick all");
        all.addListener(SWT.Selection, e -> tick(true));
        Button none = new Button(below, SWT.PUSH);
        none.setText("Tick none");
        none.addListener(SWT.Selection, e -> tick(false));

        linked = new Button(area, SWT.CHECK);
        linked.setText("Also bring in the APIs and components they are linked to (provides, consumes, depends on)");
        linked.setSelection(true);
        endpoints = new Button(area, SWT.CHECK);
        endpoints.setText("Import the APIs' endpoints (from their definitions) as application services");
        endpoints.setSelection(true);
        draw = new Button(area, SWT.CHECK);
        draw.setText(view == null ? "Draw on a view (open a view first)" : "Draw on the open view \"" + view.getName() + "\"");
        draw.setSelection(view != null);
        draw.setEnabled(view != null);
        if(model == null) {
            Label hint = new Label(area, SWT.WRAP);
            hint.setText("To import, open a view of the model, or select something of it in the model tree, before opening this window.");
        }
        status.setText("Press Search to list the catalog's Components and APIs.");
        return area;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IMPORT, "Import", false);
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, false);
        // Enter searches: Search is the default button, not Close
        getShell().setDefaultButton(go);
        update();
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == IMPORT) {
            importTicked();
        }
        else if(buttonId == IDialogConstants.CLOSE_ID) {
            close();
        }
        else {
            super.buttonPressed(buttonId);
        }
    }

    private void search() {
        int k = kind.getSelectionIndex();
        query = new Backstage.Query(k == 1 ? "component" : k == 2 ? "api" : null, text.getText(), system.getText(), owner.getText());
        shown.clear();
        table.removeAll();
        preview.setText(NOTHING_SELECTED);
        load(null);
    }

    private void load(String cursor) {
        Backstage.Query q = query;
        Object result = BackstageRun.busy(getShell(), () -> backstage.search(q, cursor));
        if(result instanceof Exception ex) {
            status.setText("Error: " + ex.getMessage());
            return;
        }
        Backstage.Page page = (Backstage.Page)result;
        if(page.error() != null) {
            status.setText("");
            MessageDialog.openError(getShell(), TITLE, "Could not search the catalog: " + page.error());
            update();
            return;
        }
        for(Entity entity : page.entities()) {
            shown.add(entity);
            TableItem item = new TableItem(table, SWT.NONE);
            item.setData(entity);
            String there = inModelAs(entity);
            item.setText(new String[] {entity.displayName(), entity.isApi() ? "API" : "Component", nz(entity.type()), nz(entity.system()),
                    nz(entity.owner()), nz(entity.lifecycle()), nz(there)});
            item.setChecked(ticked.contains(entity.ref()));
        }
        nextCursor = page.nextCursor();
        total = Math.max(page.total(), shown.size());
        update();
    }

    /** The name of the model's element for the entity (by reference, else by name); null if none. */
    private String inModelAs(Entity entity) {
        return inModel.getOrDefault(entity.ref().toString(),
                inModel.getOrDefault(entity.ref().kind() + "#" + norm(entity.displayName()), inModel.get(entity.ref().kind() + "#" + norm(entity.name()))));
    }

    private void showPreview(Entity entity) {
        preview.setText(preview(entity, inModelAs(entity), backstage.webPage(entity.ref())));
        preview.setTopIndex(0);
    }

    /** The preview pane's text for an entity: what the import would use of it. */
    static String preview(Entity entity, String inModelAs, String webPage) {
        StringBuilder out = new StringBuilder();
        out.append(entity.displayName()).append("\n");
        out.append(entity.ref()).append("\n\n");
        line(out, "Kind", entity.isApi() ? "API" : "Component");
        line(out, "Type", entity.type());
        line(out, "Lifecycle", entity.lifecycle());
        line(out, "System", entity.system());
        line(out, "Owner", entity.owner());
        line(out, "Tribe", entity.tribe());
        line(out, "Tags", entity.tags() == null || entity.tags().isEmpty() ? null : String.join(", ", entity.tags()));
        line(out, "In the model as", inModelAs == null ? "(not in the model)" : inModelAs);
        if(entity.description() != null && !entity.description().isBlank()) {
            out.append("\nDescription:\n").append(entity.description().strip()).append("\n");
        }
        refs(out, "Provides APIs", entity.providesApis());
        refs(out, "Consumes APIs", entity.consumesApis());
        refs(out, "Depends on", entity.dependsOn());
        refs(out, "Provided by", entity.providedBy());
        if(entity.isApi()) {
            out.append("\nDefinition: ").append(entity.definition() == null ? "none"
                    : entity.definition() instanceof String text ? text.lines().count() + " lines" : "yes").append("\n");
        }
        if(webPage != null) {
            out.append("\nBackstage page:\n").append(webPage).append("\n");
        }
        return out.toString();
    }

    private static void line(StringBuilder out, String label, String value) {
        if(value != null && !value.isBlank()) {
            out.append(label).append(": ").append(value.strip()).append("\n");
        }
    }

    private static void refs(StringBuilder out, String label, List<Ref> refs) {
        if(refs != null && !refs.isEmpty()) {
            out.append("\n").append(label).append(":\n");
            for(Ref ref : refs) {
                out.append("  ").append(ref).append("\n");
            }
        }
    }

    private void tick(boolean on) {
        for(TableItem item : table.getItems()) {
            item.setChecked(on);
            if(item.getData() instanceof Entity entity) {
                if(on) {
                    ticked.add(entity.ref());
                }
                else {
                    ticked.remove(entity.ref());
                }
            }
        }
        update();
    }

    private void update() {
        if(status == null || status.isDisposed()) {
            return;
        }
        if(query != null) {
            status.setText(shown.size() + " of " + total + " shown" + (ticked.isEmpty() ? "" : ", " + ticked.size() + " ticked"));
        }
        more.setEnabled(nextCursor != null);
        Button importButton = getButton(IMPORT);
        if(importButton != null) {
            importButton.setEnabled(model != null && !ticked.isEmpty());
        }
    }

    private void importTicked() {
        List<Entity> chosen = shown.stream().filter(e -> ticked.contains(e.ref())).toList();
        if(chosen.isEmpty() || model == null) {
            return;
        }
        boolean withLinked = linked.getSelection();
        boolean withEndpoints = endpoints.getSelection();
        List<String> notes = new ArrayList<>();
        SwaggerImport.Config config;
        try {
            config = SwaggerImport.config();
        }
        catch(Exception ex) {
            MessageDialog.openError(getShell(), TITLE, "Could not read the Swagger import configuration:\n" + ex.getMessage());
            return;
        }
        Object result = BackstageRun.busy(getShell(), () -> {
            List<Entity> entities = BackstageRun.complete(backstage, withLinked ? BackstageRun.withLinked(backstage, chosen, notes) : chosen, notes);
            Map<Ref, Swagger> swaggers = withEndpoints ? BackstageRun.swaggers(BackstageRun.withDefinition(entities), config, notes) : Map.of();
            return new Object[] {entities, swaggers};
        });
        if(result instanceof Exception ex) {
            MessageDialog.openError(getShell(), TITLE, "Could not read the catalog:\n" + ex.getMessage());
            return;
        }
        Object[] parts = (Object[])result;
        @SuppressWarnings("unchecked")
        List<Entity> entities = (List<Entity>)parts[0];
        @SuppressWarnings("unchecked")
        Map<Ref, Swagger> swaggers = (Map<Ref, Swagger>)parts[1];
        BackstageRun.importInto(getShell(), TITLE, model, entities, draw.getSelection() ? view : null, swaggers, backstage, notes);
        close();
    }

    private static String nz(String text) {
        return text == null ? "" : text;
    }

    private static String norm(String name) {
        return name == null ? "" : name.strip().replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
    }
}
