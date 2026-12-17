package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.EClass;

import com.archimatetool.model.IApplicationComponent;
import com.archimatetool.model.IApplicationInterface;
import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Entity;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Ref;
import com.pixlabs.archi.enterprisetoolkit.PropertyValues;

/**
 * Brings Backstage catalog entities into a model, as one undoable step (read only: the
 * catalog is never changed).
 * <ul>
 * <li>A Component becomes an application component, an API an application interface,
 * named after its title (else its name). An element is found by its reference property
 * (e.g. catalogRef = component:default/crm), else by type and name (or title), case
 * ignored; otherwise it is created.</li>
 * <li>Properties: the reference, owner (ownedBy's group, else spec.owner), tribe (hasTribe's
 * group), lifecycle, type and system, and for an API the
 * status its lifecycle gives (sourceConfig "lifecycleStatus"); the description
 * becomes the documentation.</li>
 * <li>providesApis: component composition interface. consumesApis: interface serving
 * component. dependsOn: the component depended on serves the one depending on it.
 * system: only the "system" property (no grouping).
 * A relationship the model already has is reused.</li>
 * <li>On a view: the elements not on it yet are drawn below everything, each component
 * holding the APIs it provides, with the other relationships'
 * connections.</li>
 * <li>Endpoints: for the APIs given a Swagger, {@link SwaggerImport} runs on the interface
 * as part of the same step (services assigned from it, drawn inside it).</li>
 * </ul>
 */
public final class BackstageImport {

    static final int WIDTH = 160;
    static final int HEIGHT = 55;
    static final int GAP = 30;
    static final int PAD = 20;
    static final int HEADER = 30;
    static final int ROW_WIDTH = 1600;

    private static final IArchimateFactory F = IArchimateFactory.eINSTANCE;

    /** What the import does; endpoints is filled in when the command runs. */
    public record Plan(EditsCommand command, List<String> created, List<String> updated, int relationships, int drawn,
            List<String> notes, List<SwaggerImport.Plan> endpoints) {
    }

    private final IArchimateModel model;
    private final String refProperty;
    /** The status notes drawn on the new figures (null: the Status notes feature is off). */
    private final com.pixlabs.archi.enterprisetoolkit.visuals.StatusNotes statusNotes =
            com.pixlabs.archi.enterprisetoolkit.Features.isEnabled(com.pixlabs.archi.enterprisetoolkit.Features.Feature.STATUS_NOTES)
                    ? com.pixlabs.archi.enterprisetoolkit.visuals.StatusNotes.load() : null;

    /** An API's lifecycle (as Backstage.lifecycleKey) -> the status it gets. */
    private final Map<String, String> lifecycleStatus;
    private final List<EditsCommand.Edit> edits = new ArrayList<>();
    private final List<String> created = new ArrayList<>();
    private final List<String> updated = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    private int relationships;
    private int drawn;

    /** Elements of the model and those created here: by reference, and by type and name. */
    private final Map<String, IArchimateElement> byRef = new HashMap<>();
    private final Map<String, IArchimateElement> byName = new HashMap<>();
    /** The element of each imported entity. */
    private final Map<Ref, IArchimateElement> elements = new LinkedHashMap<>();
    /** Relationships created here, "type from to" -> relationship. */
    private final Map<List<Object>, IArchimateRelationship> createdLinks = new HashMap<>();
    /** Every relationship of the import (created or reused), for drawing. */
    private final Set<IArchimateRelationship> links = new LinkedHashSet<>();

    private BackstageImport(IArchimateModel model, String refProperty, Map<String, String> lifecycleStatus) {
        this.model = model;
        this.refProperty = refProperty;
        this.lifecycleStatus = lifecycleStatus == null ? Map.of() : lifecycleStatus;
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement element) {
                String kind = Backstage.kindOf(element);
                String ref = kind == null ? null : PropertyValues.of(element, refProperty);
                if(ref != null && !ref.isBlank()) {
                    byRef.putIfAbsent(Ref.parse(ref, kind).toString(), element);
                }
                byName.putIfAbsent(nameKey(element.eClass(), element.getName()), element);
            }
        }
    }

    /**
     * Plans the import of the entities (Components and APIs; others are left out) into the
     * model. view: where to draw them (null: nowhere). swaggers: the APIs whose endpoints
     * to import, with their Swagger.
     */
    public static Plan plan(IArchimateModel model, List<Entity> entities, IArchimateDiagramModel view, Map<Ref, Swagger> swaggers,
            String refProperty, SwaggerImport.Config swaggerConfig) {
        return plan(model, entities, view, swaggers, refProperty, Map.of(), swaggerConfig);
    }

    /** As above; lifecycleStatus: the status an API gets from its lifecycle (keys as Backstage.lifecycleKey). */
    public static Plan plan(IArchimateModel model, List<Entity> entities, IArchimateDiagramModel view, Map<Ref, Swagger> swaggers,
            String refProperty, Map<String, String> lifecycleStatus, SwaggerImport.Config swaggerConfig) {
        BackstageImport planner = new BackstageImport(model, refProperty, lifecycleStatus);
        List<Entity> used = new ArrayList<>();
        Set<Ref> seen = new LinkedHashSet<>();
        for(Entity entity : entities) {
            if(!seen.add(entity.ref())) {
                continue;
            }
            if(!entity.isComponent() && !entity.isApi()) {
                planner.notes.add(entity.ref() + ": only Components and APIs are imported, left out.");
                continue;
            }
            planner.element(entity);
            used.add(entity);
        }
        for(Entity entity : used) {
            planner.relationships(entity);
        }
        if(view != null) {
            planner.draw(view, used, swaggers);
        }
        List<SwaggerImport.Plan> endpoints = new ArrayList<>();
        for(Entity entity : used) {
            Swagger swagger = swaggers.get(entity.ref());
            if(swagger != null && planner.elements.get(entity.ref()) instanceof IApplicationInterface api) {
                planner.endpoints(api, swagger, view, swaggerConfig, endpoints);
            }
        }
        String label = used.size() == 1 ? "Import " + used.get(0).displayName() + " from Backstage" : "Import from Backstage";
        return new Plan(new EditsCommand(label, planner.edits), List.copyOf(planner.created), List.copyOf(planner.updated),
                planner.relationships, planner.drawn, List.copyOf(planner.notes), endpoints);
    }

    // ---------------------------------------------------------------- elements

    private IArchimateElement element(Entity entity) {
        EClass type = entity.isComponent() ? IArchimatePackage.Literals.APPLICATION_COMPONENT : IArchimatePackage.Literals.APPLICATION_INTERFACE;
        IArchimateElement element = byRef.get(entity.ref().toString());
        if(element == null) {
            element = byName.get(nameKey(type, entity.displayName()));
        }
        if(element == null) {
            element = byName.get(nameKey(type, entity.name()));
        }
        boolean isNew = element == null;
        if(isNew) {
            element = (IArchimateElement)F.create(type);
            element.setName(entity.displayName());
            IArchimateElement add = element;
            IFolder folder = model.getDefaultFolderForObject(add);
            edits.add(new EditsCommand.Edit(() -> folder.getElements().add(add), () -> folder.getElements().remove(add)));
            created.add(entity.displayName());
            byName.put(nameKey(type, entity.displayName()), element);
        }
        byRef.put(entity.ref().toString(), element);
        elements.put(entity.ref(), element);

        int before = edits.size();
        setProperty(element, refProperty, entity.ref().toString());
        setProperty(element, "owner", entity.owner());
        setProperty(element, "tribe", entity.tribe());
        setProperty(element, "lifecycle", entity.lifecycle());
        setProperty(element, "type", entity.type());
        setProperty(element, "system", entity.system());
        if(entity.isApi() && entity.lifecycle() != null && !entity.lifecycle().isBlank()) {
            String status = lifecycleStatus.get(Backstage.lifecycleKey(entity.lifecycle()));
            if(status != null) {
                setProperty(element, com.pixlabs.archi.enterprisetoolkit.model.StatusProperty.get().propertyName(), status);
            }
        }
        String description = entity.description() == null ? null : entity.description().strip();
        if(description != null && !description.isEmpty() && !description.equals(element.getDocumentation())) {
            IArchimateElement e = element;
            String old = e.getDocumentation();
            edits.add(new EditsCommand.Edit(() -> e.setDocumentation(description), () -> e.setDocumentation(old)));
        }
        if(!isNew && edits.size() > before) {
            updated.add(element.getName());
        }
        return element;
    }

    /** The element for a reference: imported here, or in the model (by reference, else by name). */
    private IArchimateElement elementOf(Ref ref) {
        IArchimateElement element = byRef.get(ref.toString());
        if(element != null) {
            return element;
        }
        EClass type = "api".equals(ref.kind()) ? IArchimatePackage.Literals.APPLICATION_INTERFACE
                : "component".equals(ref.kind()) ? IArchimatePackage.Literals.APPLICATION_COMPONENT : null;
        return type == null ? null : byName.get(nameKey(type, ref.name()));
    }

    // ---------------------------------------------------------------- relationships

    private void relationships(Entity entity) {
        IArchimateElement element = elements.get(entity.ref());
        for(Ref api : entity.providesApis()) {
            link(IArchimatePackage.Literals.COMPOSITION_RELATIONSHIP, element, elementOf(api), entity, "provides", api);
        }
        for(Ref provider : entity.providedBy()) {
            link(IArchimatePackage.Literals.COMPOSITION_RELATIONSHIP, elementOf(provider), element, entity, "is provided by", provider);
        }
        for(Ref api : entity.consumesApis()) {
            link(IArchimatePackage.Literals.SERVING_RELATIONSHIP, elementOf(api), element, entity, "consumes", api);
        }
        for(Ref dependency : entity.dependsOn()) {
            if(dependency.kind().equals("component")) {
                link(IArchimatePackage.Literals.SERVING_RELATIONSHIP, elementOf(dependency), element, entity, "depends on", dependency);
            }
        }
    }

    private void link(EClass type, IArchimateElement from, IArchimateElement to, Entity entity, String verb, Ref other) {
        if(from == null || to == null) {
            if(other != null) {
                notes.add(entity.displayName() + " " + verb + " " + other + ", which is not in the model: no relationship for it.");
            }
            return;
        }
        for(IArchimateRelationship relationship : from.getSourceRelationships()) {
            if(relationship.eClass() == type && relationship.getTarget() == to) {
                links.add(relationship);
                return;
            }
        }
        List<Object> key = List.of(type, from, to);
        if(createdLinks.containsKey(key)) {
            return;
        }
        IArchimateRelationship relationship = (IArchimateRelationship)F.create(type);
        IFolder folder = model.getDefaultFolderForObject(relationship);
        edits.add(new EditsCommand.Edit(() -> {
            folder.getElements().add(relationship);
            relationship.connect(from, to);
        }, () -> {
            relationship.disconnect();
            folder.getElements().remove(relationship);
        }));
        // ends kept apart until the command runs (connecting changes the elements)
        createdLinks.put(key, relationship);
        links.add(relationship);
        relationships++;
    }

    private IArchimateConcept source(IArchimateRelationship relationship) {
        for(var entry : createdLinks.entrySet()) {
            if(entry.getValue() == relationship) {
                return (IArchimateConcept)entry.getKey().get(1);
            }
        }
        return relationship.getSource();
    }

    private IArchimateConcept target(IArchimateRelationship relationship) {
        for(var entry : createdLinks.entrySet()) {
            if(entry.getValue() == relationship) {
                return (IArchimateConcept)entry.getKey().get(2);
            }
        }
        return relationship.getTarget();
    }

    // ---------------------------------------------------------------- the view

    /**
     * Draws the elements not on the view yet, below everything: each component holding the
     * APIs it provides (composition), each API sized to hold its endpoints (drawn inside it
     * by {@link #endpoints}), the other APIs on their own; a new API whose component is
     * already on the view goes inside that component's figure, which grows to hold it.
     */
    private void draw(IArchimateDiagramModel view, List<Entity> entities, Map<Ref, Swagger> swaggers) {
        Map<IArchimateConcept, IDiagramModelArchimateObject> figures = new HashMap<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure) {
                figures.putIfAbsent(figure.getArchimateElement(), figure);
            }
        }
        List<Entity> fresh = entities.stream().filter(e -> !figures.containsKey(elements.get(e.ref()))).toList();
        if(fresh.isEmpty()) {
            return;
        }
        Map<IArchimateElement, Entity> entityOf = new HashMap<>();
        entities.forEach(e -> entityOf.put(elements.get(e.ref()), e));

        // the component each new API goes in: the source of a composition to it
        Map<IArchimateElement, IArchimateElement> providerOf = new HashMap<>();
        for(IArchimateRelationship relationship : links) {
            if(relationship instanceof com.archimatetool.model.ICompositionRelationship
                    && source(relationship) instanceof IApplicationComponent component
                    && target(relationship) instanceof IApplicationInterface api) {
                providerOf.putIfAbsent(api, component);
            }
        }
        Map<IArchimateElement, List<IArchimateElement>> apisOf = new LinkedHashMap<>();
        List<IArchimateElement> alone = new ArrayList<>();
        for(Entity entity : fresh) {
            IArchimateElement element = elements.get(entity.ref());
            if(entity.isComponent()) {
                apisOf.computeIfAbsent(element, c -> new ArrayList<>());
            }
        }
        for(Entity entity : fresh) {
            IArchimateElement element = elements.get(entity.ref());
            if(!entity.isApi()) {
                continue;
            }
            IArchimateElement provider = providerOf.get(element);
            if(provider != null && (apisOf.containsKey(provider) || figures.containsKey(provider))) {
                apisOf.computeIfAbsent(provider, c -> new ArrayList<>()).add(element);
            }
            else {
                alone.add(element);
            }
        }

        // first the new APIs of components already on the view (their figures grow), then
        // the new figures below everything
        Map<IDiagramModelObject, int[]> sizes = new HashMap<>();
        for(var entry : apisOf.entrySet()) {
            IDiagramModelArchimateObject existing = figures.get(entry.getKey());
            if(existing != null && !entry.getValue().isEmpty()) {
                // new APIs of a component already on the view: inside it, below what it holds
                int top = HEADER;
                for(IDiagramModelObject child : existing.getChildren()) {
                    top = Math.max(top, child.getBounds().getY() + Math.max(child.getBounds().getHeight(), HEIGHT) + GAP);
                }
                int ax = PAD;
                int needWidth = 0;
                int needHeight = 0;
                for(IArchimateElement api : entry.getValue()) {
                    int[] size = apiSize(entityOf.get(api), swaggers);
                    IDiagramModelArchimateObject figure = figure(api, ax, top, size[0], size[1]);
                    add(existing, figure);
                    figures.put(api, figure);
                    drawn++;
                    ax += size[0] + GAP;
                    needWidth = ax - GAP + PAD;
                    needHeight = Math.max(needHeight, top + size[1] + PAD);
                }
                grow(existing, needWidth, needHeight, sizes);
            }
        }
        int bottom = 0;
        for(IDiagramModelObject child : view.getChildren()) {
            IBounds b = child.getBounds();
            int[] size = sizes.get(child);
            int height = size != null ? size[1] : b.getHeight() > 0 ? b.getHeight() : HEIGHT;
            bottom = Math.max(bottom, b.getY() + height);
        }
        int x = PAD;
        int y = bottom + (bottom > 0 ? 60 : PAD);
        int rowBottom = y;
        for(var entry : apisOf.entrySet()) {
            IArchimateElement component = entry.getKey();
            if(figures.get(component) != null) {
                continue;
            }
            List<int[]> apiSizes = new ArrayList<>();
            int width = PAD;
            int inner = 0;
            for(IArchimateElement api : entry.getValue()) {
                int[] size = apiSize(entityOf.get(api), swaggers);
                apiSizes.add(size);
                width += size[0] + GAP;
                inner = Math.max(inner, size[1]);
            }
            width = entry.getValue().isEmpty() ? WIDTH : Math.max(WIDTH, width - GAP + PAD);
            int height = entry.getValue().isEmpty() ? HEIGHT : HEADER + inner + PAD;
            if(x > PAD && x + width > ROW_WIDTH) {
                x = PAD;
                y = rowBottom + 60;
            }
            IDiagramModelArchimateObject frame = figure(component, x, y, width, height);
            add(view, frame);
            figures.put(component, frame);
            drawn++;
            int ax = PAD;
            for(int i = 0; i < entry.getValue().size(); i++) {
                IArchimateElement api = entry.getValue().get(i);
                IDiagramModelArchimateObject figure = figure(api, ax, HEADER, apiSizes.get(i)[0], apiSizes.get(i)[1]);
                add(frame, figure);
                figures.put(api, figure);
                drawn++;
                ax += apiSizes.get(i)[0] + GAP;
            }
            x += width + 60;
            rowBottom = Math.max(rowBottom, y + height);
        }
        for(IArchimateElement api : alone) {
            int[] size = apiSize(entityOf.get(api), swaggers);
            if(x > PAD && x + size[0] > ROW_WIDTH) {
                x = PAD;
                y = rowBottom + 60;
            }
            IDiagramModelArchimateObject figure = figure(api, x, y, size[0], size[1]);
            add(view, figure);
            figures.put(api, figure);
            drawn++;
            x += size[0] + 60;
            rowBottom = Math.max(rowBottom, y + size[1]);
        }

        // the connections of the import's relationships, between figures on the view (not
        // the compositions shown by an API drawn inside its component)
        Map<IDiagramModelArchimateObject, IArchimateElement> holder = new HashMap<>();
        for(var entry : apisOf.entrySet()) {
            for(IArchimateElement api : entry.getValue()) {
                holder.put(figures.get(api), entry.getKey());
            }
        }
        for(IArchimateRelationship relationship : links) {
            IDiagramModelArchimateObject from = figures.get(source(relationship));
            IDiagramModelArchimateObject to = figures.get(target(relationship));
            if(from == null || to == null || from == to) {
                continue;
            }
            if(relationship instanceof com.archimatetool.model.ICompositionRelationship
                    && (holder.get(to) == source(relationship) || to.eContainer() == from)) {
                continue; // shown by the nesting
            }
            boolean there = from.getSourceConnections().stream().anyMatch(c -> c instanceof IDiagramModelArchimateConnection a
                    && a.getArchimateRelationship() == relationship && c.getTarget() == to);
            if(there) {
                continue;
            }
            IDiagramModelArchimateConnection connection = F.createDiagramModelArchimateConnection();
            connection.setArchimateRelationship(relationship);
            edits.add(EditsCommand.connect(connection, from, to));
        }
    }

    /** An API figure's size: room for its endpoints (as SwaggerImport lays them inside), else the usual size. */
    private static int[] apiSize(Entity entity, Map<Ref, Swagger> swaggers) {
        Swagger swagger = entity == null ? null : swaggers.get(entity.ref());
        int count = swagger == null ? 0 : swagger.endpoints().size();
        return count == 0 ? new int[] {WIDTH, HEIGHT} : SwaggerImport.insideSize(count);
    }

    /**
     * Grows a figure on the view (never shrinks it), and each figure holding it to fit, as
     * part of the step; sizes: the planned sizes.
     */
    private void grow(IDiagramModelObject figure, int width, int height, Map<IDiagramModelObject, int[]> sizes) {
        while(figure != null) {
            IBounds b = figure.getBounds();
            int[] planned = sizes.get(figure);
            int cw = planned != null ? planned[0] : b.getWidth() > 0 ? b.getWidth() : WIDTH;
            int ch = planned != null ? planned[1] : b.getHeight() > 0 ? b.getHeight() : HEIGHT;
            int w = Math.max(cw, width);
            int h = Math.max(ch, height);
            if(w != cw || h != ch) {
                IDiagramModelObject f = figure;
                int x = b.getX();
                int y = b.getY();
                int ow = b.getWidth();
                int oh = b.getHeight();
                edits.add(new EditsCommand.Edit(() -> f.setBounds(x, y, w, h), () -> f.setBounds(x, y, ow, oh)));
                sizes.put(figure, new int[] {w, h});
            }
            if(!(figure.eContainer() instanceof IDiagramModelObject parent)) {
                break;
            }
            width = b.getX() + w + PAD;
            height = b.getY() + h + PAD;
            figure = parent;
        }
    }

    private static int rows(int count, int columns) {
        return (count + columns - 1) / columns;
    }

    private static IDiagramModelArchimateObject figure(IArchimateElement element, int x, int y, int width, int height) {
        IDiagramModelArchimateObject figure = F.createDiagramModelArchimateObject();
        figure.setArchimateElement(element);
        figure.setBounds(x, y, width, height);
        return figure;
    }

    private void add(com.archimatetool.model.IDiagramModelContainer container, IDiagramModelObject figure) {
        edits.add(new EditsCommand.Edit(() -> container.getChildren().add(figure), () -> container.getChildren().remove(figure)));
        if(figure instanceof IDiagramModelArchimateObject drawn && statusNotes != null) {
            // the status note (e.g. N for New), as Set status draws it: chosen when the step runs,
            // once the element has the status the import gives it (set earlier in the step)
            com.archimatetool.model.IDiagramModelNote[] note = new com.archimatetool.model.IDiagramModelNote[1];
            boolean[] decided = new boolean[1];
            edits.add(new EditsCommand.Edit(() -> {
                if(!decided[0]) {
                    decided[0] = true;
                    // none when the figure has one already (a new element's default Status adds it)
                    note[0] = drawn.getChildren().stream().anyMatch(com.pixlabs.archi.enterprisetoolkit.visuals.StatusNotes::isStatusNote)
                            ? null : statusNotes.newNoteFor(drawn.getArchimateElement());
                }
                if(note[0] != null) {
                    drawn.getChildren().add(0, note[0]);
                }
            }, () -> {
                if(note[0] != null) {
                    drawn.getChildren().remove(note[0]);
                }
            }));
        }
    }

    // ---------------------------------------------------------------- endpoints

    /**
     * The interface's endpoints: planned by {@link SwaggerImport} when the command runs (the
     * interface and its figure exist only then), and kept for undo and redo.
     */
    private void endpoints(IApplicationInterface api, Swagger swagger, IArchimateDiagramModel view, SwaggerImport.Config config,
            List<SwaggerImport.Plan> plans) {
        List<EditsCommand.Edit> done = new ArrayList<>();
        edits.add(new EditsCommand.Edit(() -> {
            if(done.isEmpty()) {
                IDiagramModelArchimateObject figure = null;
                if(view != null) {
                    for(IDiagramModelArchimateComponent component : api.getReferencingDiagramComponents()) {
                        if(component.getDiagramModel() == view && component instanceof IDiagramModelArchimateObject object) {
                            figure = object;
                            break;
                        }
                    }
                }
                SwaggerImport.Plan plan = SwaggerImport.plan(api, swagger, figure, config, true);
                plans.add(plan);
                done.addAll(plan.edits());
                if(done.isEmpty()) {
                    done.add(new EditsCommand.Edit(() -> { }, () -> { }));
                }
            }
            done.forEach(edit -> edit.apply().run());
        }, () -> {
            for(int i = done.size() - 1; i >= 0; i--) {
                done.get(i).revert().run();
            }
        }));
    }

    // ---------------------------------------------------------------- helpers

    private void setProperty(IArchimateElement element, String key, String value) {
        if(value == null || value.isBlank()) {
            return;
        }
        String v = value.strip();
        for(IProperty property : element.getProperties()) {
            if(key.equals(property.getKey())) {
                if(!v.equals(property.getValue())) {
                    String old = property.getValue();
                    edits.add(new EditsCommand.Edit(() -> property.setValue(v), () -> property.setValue(old)));
                }
                return;
            }
        }
        IProperty added = F.createProperty(key, v);
        edits.add(new EditsCommand.Edit(() -> element.getProperties().add(added), () -> element.getProperties().remove(added)));
    }

    static String nameKey(EClass type, String name) {
        return type.getName() + "/" + (name == null ? "" : name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT));
    }

    /** "Name (Application Component)" */
    static String label(IArchimateElement element) {
        return element.getName() + " (" + element.eClass().getName().replaceAll("(?<=[a-z])(?=[A-Z])", " ") + ")";
    }

    /** Elements of the selection that the catalog can know: application components and interfaces. */
    public static List<IArchimateElement> catalogElements(java.util.Collection<IArchimateElement> elements) {
        return elements.stream().filter(e -> e instanceof IApplicationComponent || e instanceof IApplicationInterface).toList();
    }
}
