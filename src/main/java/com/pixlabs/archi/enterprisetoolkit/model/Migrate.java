package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.draw2d.geometry.Point;
import org.eclipse.draw2d.geometry.Rectangle;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IConnectable;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelBendpoint;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IIdentifier;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.Features;
import com.pixlabs.archi.enterprisetoolkit.ViewGeometry;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.Match;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.Stack;
import com.pixlabs.archi.enterprisetoolkit.visuals.StatusNotes;

/**
 * Migrate: moves an application component to another technology stack, for everything attached to
 * it ({@link #all}: the component's own properties change) or only for some of it
 * ({@link #selected}: a new component on the new stack takes over their relationships and is drawn
 * next to the old one, which stays as it is with the others). What is attached to the component
 * keeps its own properties either way. One undo step.
 */
final class Migrate {

    /**
     * On the new component: the id of the component it was migrated from (the first one, for a
     * component migrated again). Kept as an Archi feature, so it is saved but not shown among the
     * properties. {@link DuplicateNames} doesn't take components of one migration for duplicates
     * because of the text in brackets they share.
     */
    static final String FEATURE = "com.pixlabs.archi.enterprisetoolkit.migratedFrom";

    /** Space left between the old figure and the new one, and around the figures in the way. */
    private static final int GAP = 40;
    private static final int MARGIN = 10;

    /** A stack to choose: its technology-stack value, and its template (null for a value without one). */
    record Option(String value, Stack stack) {

        String label() {
            return stack == null ? value : value + "  (" + stack.name() + ")";
        }
    }

    /** What is attached to the component, with its relationships to it. */
    record Attached(IArchimateConcept concept, List<IArchimateRelationship> relationships) {
    }

    /** The undo step, and the new component (null when the component itself changes). */
    record Planned(EditsCommand command, IArchimateElement added) {
    }

    private Migrate() {
    }

    // ---------------------------------------------------------------- what can be chosen

    /** The component's technology-stack, however its key is written; "" when it has none. */
    static String current(IArchimateElement component) {
        return String.join(", ", component.getProperties().stream()
                .filter(p -> PatternApply.isTechnologyStack(p.getKey()) && p.getValue() != null && !p.getValue().isBlank())
                .map(p -> p.getValue().strip()).toList());
    }

    /**
     * The stacks to migrate to: those of the technology stack templates for the component's type
     * and access channel, then the other values its model has on elements of that type. Not the
     * one it has.
     */
    static List<Option> options(IArchimateElement component, List<Stack> stacks) {
        List<Option> result = new ArrayList<>();
        Set<String> known = new LinkedHashSet<>(Set.of(DuplicateNames.normalise(current(component))));
        boolean hasChannel = component.getProperties().stream()
                .anyMatch(p -> Channels.isChannel(p.getKey()) && p.getValue() != null && !p.getValue().isBlank());
        for(Stack stack : stacks) {
            if(!stack.types().contains(component.eClass().getName()) || hasChannel && stack.match().stream()
                    .anyMatch(m -> Channels.isChannel(m.key()) && !Channels.fitsRule(component.getProperties(), m.key(), m.value()))) {
                continue;
            }
            for(Match match : stack.match()) {
                if(PatternApply.isTechnologyStack(match.key())) {
                    for(String value : items(match.value())) {
                        if(!isCurrent(component, value)) {
                            result.add(new Option(value, stack));
                            known.add(DuplicateNames.normalise(value));
                        }
                    }
                }
            }
        }
        Set<String> used = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if(component.getArchimateModel() != null) {
            for(var it = component.getArchimateModel().eAllContents(); it.hasNext();) {
                if(it.next() instanceof IArchimateElement other && other.eClass() == component.eClass()) {
                    for(IProperty property : other.getProperties()) {
                        if(PatternApply.isTechnologyStack(property.getKey())) {
                            used.addAll(items(property.getValue()));
                        }
                    }
                }
            }
        }
        for(String value : used) {
            if(known.add(DuplicateNames.normalise(value))) {
                result.add(new Option(value, null));
            }
        }
        return result;
    }

    /** A comma list's values; "default" (no technology stack, in a matching rule) is not one. */
    private static List<String> items(String list) {
        List<String> result = new ArrayList<>();
        for(String item : (list == null ? "" : list).split(",")) {
            if(!item.isBlank() && !item.strip().equalsIgnoreCase(Channels.DEFAULT)) {
                result.add(item.strip());
            }
        }
        return result;
    }

    /** The option the text names (its label, or its value, case ignored), else one for the text itself; null without text. */
    static Option option(String text, List<Option> options) {
        String wanted = text == null ? "" : text.strip();
        if(wanted.isEmpty()) {
            return null;
        }
        for(Option option : options) {
            if(option.label().equals(wanted)) {
                return option;
            }
        }
        for(Option option : options) {
            if(option.value().equalsIgnoreCase(wanted)) {
                return option;
            }
        }
        return new Option(wanted, null);
    }

    static boolean isCurrent(IArchimateElement component, String value) {
        return DuplicateNames.normalise(current(component)).equals(DuplicateNames.normalise(value));
    }

    /**
     * The elements (or relationships) related to the component, each once with all its
     * relationships to it. The component's relationships to itself are left out: they are its own.
     */
    static List<Attached> attached(IArchimateElement component) {
        Map<IArchimateConcept, List<IArchimateRelationship>> found = new LinkedHashMap<>();
        for(IArchimateRelationship relationship : component.getSourceRelationships()) {
            if(relationship.getTarget() != component && relationship.getTarget() != null) {
                found.computeIfAbsent(relationship.getTarget(), k -> new ArrayList<>()).add(relationship);
            }
        }
        for(IArchimateRelationship relationship : component.getTargetRelationships()) {
            if(relationship.getSource() != component && relationship.getSource() != null) {
                found.computeIfAbsent(relationship.getSource(), k -> new ArrayList<>()).add(relationship);
            }
        }
        List<Attached> result = new ArrayList<>();
        found.forEach((concept, relationships) -> result.add(new Attached(concept, relationships)));
        result.sort(Comparator.comparing(a -> DuplicateNames.normalise(a.concept().getName())));
        return result;
    }

    /** "Payments - java", numbered when the model has that component already. */
    static String newName(IArchimateElement component, Option option) {
        String name = component.getName() == null || component.getName().isBlank() ? RuleFixes.type(component.eClass()) : component.getName().strip();
        String wanted = name + " - " + option.value();
        String free = wanted;
        for(int n = 2; isTaken(component, free); n++) {
            free = wanted + " " + n;
        }
        return free;
    }

    /** Whether an element of the component's type (itself included) has the name, as Duplicate names compares them. */
    private static boolean isTaken(IArchimateElement component, String name) {
        String wanted = DuplicateNames.comparable(name);
        for(var it = component.getArchimateModel().eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement other && other.eClass() == component.eClass()
                    && DuplicateNames.comparable(other.getName()).equals(wanted)) {
                return true;
            }
        }
        return false;
    }

    /** Why the migration can't be done as chosen, or null when it can. ticked: null for everything attached. */
    static String problem(IArchimateElement component, Option option, List<Attached> ticked, String name) {
        if(option == null) {
            return "Choose the new technology stack, or type one.";
        }
        if(isCurrent(component, option.value())) {
            return RuleFixes.label(component) + " is already on " + option.value() + ": choose another technology stack.";
        }
        if(ticked != null) {
            if(ticked.isEmpty()) {
                return "Tick at least one attached component to move to the new one.";
            }
            if(DuplicateNames.comparable(name).isEmpty()) {
                return "Give the new component a name.";
            }
            if(isTaken(component, name)) {
                return "The model already has " + (RuleFixes.type(component.eClass()).matches("[AEIOU].*") ? "an " : "a ")
                        + RuleFixes.type(component.eClass()) + " named \"" + name.strip() + "\": give the new one another name.";
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- the stack's properties

    /**
     * The properties the stack sets on the component: its technology-stack, its template's other
     * matching rules that the component doesn't fit yet, and the properties of the template's
     * {source}. Never the access channel, which says who uses the component.
     */
    static Map<String, String> changes(IArchimateElement component, Option option) {
        Map<String, String> result = new LinkedHashMap<>();
        result.put(TechnologyStackMenuItems.PROPERTY, option.value());
        if(option.stack() == null) {
            return result;
        }
        for(Match match : option.stack().match()) {
            if(!PatternApply.isTechnologyStack(match.key()) && !Channels.isChannel(match.key()) && !items(match.value()).isEmpty()
                    && !Channels.fitsRule(component.getProperties(), match.key(), match.value())) {
                result.put(match.key(), items(match.value()).get(0));
            }
        }
        IDiagramModelArchimateObject source;
        try {
            source = PatternApply.firstSource(Patterns.root(option.stack()));
        }
        catch(Exception ex) {
            throw new IllegalStateException("The technology stack \"" + option.stack().name() + "\" could not be read: " + ex.getMessage(), ex);
        }
        if(source != null) {
            PatternApply.Ends ends = new PatternApply.Ends(component.getName() == null ? "" : component.getName(), "", component, null);
            for(IProperty property : source.getArchimateElement().getProperties()) {
                String key = property.getKey() == null ? "" : property.getKey().strip();
                String value = ends.fill(property.getValue() == null ? "" : property.getValue());
                if(!key.isEmpty() && !PatternApply.isTechnologyStack(key) && !Channels.isChannel(key)
                        && result.keySet().stream().noneMatch(key::equalsIgnoreCase)
                        && component.getProperties().stream().noneMatch(p -> sameKey(key, p.getKey()) && value.equals(p.getValue()))) {
                    result.put(key, value);
                }
            }
        }
        return result;
    }

    private static boolean sameKey(String key, String other) {
        return other != null && (key.equalsIgnoreCase(other.strip()) || PatternApply.isTechnologyStack(key) && PatternApply.isTechnologyStack(other));
    }

    /** Sets the properties: the first one with the key changes (a second technology stack goes), or it is added. */
    private static List<EditsCommand.Edit> set(IArchimateElement element, Map<String, String> changes) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        changes.forEach((key, value) -> {
            List<IProperty> there = element.getProperties().stream().filter(p -> sameKey(key, p.getKey())).toList();
            if(there.isEmpty()) {
                IProperty added = IArchimateFactory.eINSTANCE.createProperty(key, value);
                edits.add(new EditsCommand.Edit(() -> element.getProperties().add(added), () -> element.getProperties().remove(added)));
                return;
            }
            IProperty first = there.get(0);
            String old = first.getValue();
            edits.add(new EditsCommand.Edit(() -> first.setValue(value), () -> first.setValue(old)));
            if(PatternApply.isTechnologyStack(key)) {
                for(IProperty other : there.subList(1, there.size())) {
                    int[] index = new int[1];
                    edits.add(new EditsCommand.Edit(() -> {
                        index[0] = element.getProperties().indexOf(other);
                        element.getProperties().remove(other);
                    }, () -> element.getProperties().add(index[0], other)));
                }
            }
        });
        return edits;
    }

    // ---------------------------------------------------------------- the migration

    /** Everything attached: the component itself moves to the stack. */
    static Planned all(IArchimateElement component, Option option) {
        Map<String, String> changes = changes(component, option);
        List<EditsCommand.Edit> edits = new ArrayList<>(set(component, changes));
        String status = changes.get(StatusProperty.get().propertyName());
        if(status != null && Features.isEnabled(Features.Feature.STATUS_NOTES)) {
            edits.addAll(StatusNotes.load().editsFor(List.of(component), status)); // as Set status does
        }
        return new Planned(new EditsCommand("Migrate to " + option.value(), edits), null);
    }

    /**
     * Only the ticked ones: a copy of the component, with the name and the stack's properties,
     * takes over their relationships, in the model and on every view showing the component.
     */
    static Planned selected(IArchimateElement component, Option option, Collection<Attached> ticked, String name) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        IFolder folder = (IFolder)component.eContainer();
        IArchimateElement added = ReplaceWithCopy.copyOf(component);
        added.setName(name.strip());
        set(added, changes(component, option)).forEach(edit -> edit.apply().run()); // not in the model yet
        added.getFeatures().putString(FEATURE, family(component));
        edits.add(new EditsCommand.Edit(() -> folder.getElements().add(folder.getElements().indexOf(component) + 1, added),
                () -> folder.getElements().remove(added)));

        Set<IArchimateRelationship> moved = new LinkedHashSet<>();
        Set<IArchimateConcept> concepts = new LinkedHashSet<>();
        for(Attached each : ticked) {
            concepts.add(each.concept());
            moved.addAll(each.relationships());
        }
        for(IArchimateRelationship relationship : moved) {
            IArchimateConcept source = relationship.getSource();
            IArchimateConcept target = relationship.getTarget();
            edits.add(new EditsCommand.Edit(() -> relationship.connect(source == component ? added : source, target == component ? added : target),
                    () -> relationship.connect(source, target)));
        }

        Map<IDiagramModel, List<IDiagramModelArchimateObject>> figures = new LinkedHashMap<>();
        IArchimateModel model = component.getArchimateModel();
        for(IDiagramModelArchimateComponent drawn : component.getReferencingDiagramComponents()) {
            if(drawn instanceof IDiagramModelArchimateObject figure && figure.getDiagramModel() != null && figure.getArchimateModel() == model) {
                figures.computeIfAbsent(figure.getDiagramModel(), k -> new ArrayList<>()).add(figure);
            }
        }
        for(List<IDiagramModelArchimateObject> onView : figures.values()) {
            new OnView(added, moved, concepts, edits).draw(onView);
        }
        return new Planned(new EditsCommand("Migrate selected to " + option.value(), edits), added);
    }

    /** The id shared by a component and those migrated from it. */
    private static String family(IArchimateElement element) {
        return element.getFeatures().getString(FEATURE, ((IIdentifier)element).getId());
    }

    /** Whether one was migrated from the other, or both from the same one. */
    static boolean related(IArchimateElement a, IArchimateElement b) {
        return a != b && family(a).equals(family(b));
    }

    /** The changes to one view: the new figures next to the old ones, with what moves to them. */
    private static final class OnView {

        private final IArchimateElement added;
        private final Set<IArchimateRelationship> moved;
        private final Set<IArchimateConcept> ticked;
        private final List<EditsCommand.Edit> edits;
        /** The new figure of each old one that gets one. */
        private final Map<IConnectable, IDiagramModelArchimateObject> figures = new LinkedHashMap<>();
        /** Where the new figures go, and the holders that must grow for them. */
        private final Map<IDiagramModelArchimateObject, Rectangle> places = new LinkedHashMap<>();
        private final Map<IDiagramModelObject, Rectangle> grown = new LinkedHashMap<>();
        /** How far the centre of each connection end moves. */
        private final Map<IConnectable, Point> shifts = new HashMap<>();

        OnView(IArchimateElement added, Set<IArchimateRelationship> moved, Set<IArchimateConcept> ticked, List<EditsCommand.Edit> edits) {
            this.added = added;
            this.moved = moved;
            this.ticked = ticked;
            this.edits = edits;
        }

        void draw(List<IDiagramModelArchimateObject> olds) {
            // drawn several times: next to each figure holding or linked to a ticked one, else next to the first
            List<IDiagramModelArchimateObject> anchors = olds.stream().filter(o -> !connections(o).isEmpty() || !children(o).isEmpty()).toList();
            Set<IDiagramModelConnection> bent = new LinkedHashSet<>();
            for(IDiagramModelArchimateObject old : anchors.isEmpty() ? olds.subList(0, 1) : anchors) {
                bent.addAll(add(old));
            }
            for(IConnectable old : figures.keySet()) {
                for(IDiagramModelConnection connection : connections(old)) {
                    IConnectable source = connection.getSource();
                    IConnectable target = connection.getTarget();
                    edits.add(new EditsCommand.Edit(() -> connection.connect(newEnd(source), newEnd(target)), () -> connection.connect(source, target)));
                    bent.add(connection);
                }
            }
            for(IDiagramModelConnection connection : bent) {
                keepRoute(connection);
            }
            grown.forEach((holder, bounds) -> {
                IBounds before = holder.getBounds();
                edits.add(new EditsCommand.Edit(() -> holder.setBounds(bounds.x, bounds.y, bounds.width, bounds.height), () -> holder.setBounds(before)));
            });
        }

        private IConnectable newEnd(IConnectable end) {
            return figures.containsKey(end) ? figures.get(end) : end;
        }

        /** The figure's connections showing a relationship that moves. */
        private List<IDiagramModelConnection> connections(IConnectable figure) {
            List<IDiagramModelConnection> all = new ArrayList<>(figure.getSourceConnections());
            all.addAll(figure.getTargetConnections());
            return all.stream().filter(c -> c instanceof IDiagramModelArchimateConnection a && moved.contains(a.getArchimateRelationship())).distinct().toList();
        }

        /** The ticked elements' figures directly inside the figure: nested in the component, they go with it. */
        private List<IDiagramModelObject> children(IDiagramModelArchimateObject figure) {
            return figure.getChildren().stream()
                    .filter(c -> c instanceof IDiagramModelArchimateObject a && ticked.contains(a.getArchimateElement())).toList();
        }

        /** Draws the new component next to the old figure. Returns the connections of what was inside and moves. */
        private Set<IDiagramModelConnection> add(IDiagramModelArchimateObject old) {
            IDiagramModelContainer holder = (IDiagramModelContainer)old.eContainer();
            List<IDiagramModelObject> inside = children(old);
            // {source} and {target} stay as written
            IDiagramModelArchimateObject figure = (IDiagramModelArchimateObject)PatternApply.copyLook(old, new PatternApply.Ends("{source}", "{target}"));
            figure.setArchimateElement(added);
            if(old.getChildren().stream().anyMatch(StatusNotes::isStatusNote)) {
                StatusNotes.load().addNoteNow(figure);
            }
            Rectangle from = ViewGeometry.bounds(old);
            // an empty copy of a figure holding others doesn't need their room
            boolean small = inside.isEmpty() && old.getChildren().stream().anyMatch(c -> !StatusNotes.isStatusNote(c));
            Rectangle place = place(holder, old, from,
                    small ? new Rectangle(new Point(), ViewGeometry.defaultSize(old)) : new Rectangle(0, 0, from.width, from.height));
            figure.setBounds(place.x, place.y, place.width, place.height);
            edits.add(new EditsCommand.Edit(() -> holder.getChildren().add(holder.getChildren().indexOf(old) + 1, figure),
                    () -> holder.getChildren().remove(figure)));
            places.put(figure, place);
            figures.put(old, figure);
            shifts.put(old, new Point(place.getCenter().x - from.getCenter().x, place.getCenter().y - from.getCenter().y));

            Point by = new Point(place.x - from.x, place.y - from.y);
            Set<IDiagramModelConnection> connections = new LinkedHashSet<>();
            for(IDiagramModelObject child : inside) {
                int[] index = new int[1];
                edits.add(new EditsCommand.Edit(() -> {
                    index[0] = old.getChildren().indexOf(child);
                    old.getChildren().remove(child);
                    figure.getChildren().add(child);
                }, () -> {
                    figure.getChildren().remove(child);
                    old.getChildren().add(index[0], child);
                }));
                shift(child, by, connections);
                for(var it = child.eAllContents(); it.hasNext();) {
                    if(it.next() instanceof IDiagramModelObject object) {
                        shift(object, by, connections);
                    }
                }
            }
            return connections;
        }

        private void shift(IDiagramModelObject object, Point by, Set<IDiagramModelConnection> connections) {
            shifts.put(object, by);
            connections.addAll(object.getSourceConnections());
            connections.addAll(object.getTargetConnections());
        }

        /** Bendpoints are kept relative to the two ends: where an end moves, they are changed to stay where they are. */
        private void keepRoute(IDiagramModelConnection connection) {
            boolean moves = connection instanceof IDiagramModelArchimateConnection a && moved.contains(a.getArchimateRelationship());
            Point source = shift(connection.getSource(), moves);
            Point target = shift(connection.getTarget(), moves);
            if(source.equals(target)) {
                return; // the line moves as a whole, or not at all
            }
            for(IDiagramModelBendpoint bendpoint : connection.getBendpoints()) {
                int sx = bendpoint.getStartX();
                int sy = bendpoint.getStartY();
                int ex = bendpoint.getEndX();
                int ey = bendpoint.getEndY();
                edits.add(new EditsCommand.Edit(() -> bend(bendpoint, sx - source.x, sy - source.y, ex - target.x, ey - target.y),
                        () -> bend(bendpoint, sx, sy, ex, ey)));
            }
        }

        /** How far the connection's end moves: an old figure's end only for the connections that go to the new one. */
        private Point shift(IConnectable end, boolean moves) {
            return !moves && figures.containsKey(end) ? new Point() : shifts.getOrDefault(end, new Point());
        }

        private static void bend(IDiagramModelBendpoint bendpoint, int startX, int startY, int endX, int endY) {
            bendpoint.setStartX(startX);
            bendpoint.setStartY(startY);
            bendpoint.setEndX(endX);
            bendpoint.setEndY(endY);
        }

        /**
         * The nearest free place beside the old figure (right, below, left, above), inside the
         * figure or group holding them when there is one; that one grows when it has no room.
         */
        private Rectangle place(IDiagramModelContainer holder, IDiagramModelObject old, Rectangle from, Rectangle size) {
            List<Rectangle> others = new ArrayList<>();
            for(IDiagramModelObject sibling : holder.getChildren()) {
                Rectangle bounds = grown.getOrDefault(sibling, ViewGeometry.bounds(sibling));
                if(sibling == old || !bounds.intersects(from)) { // what is under the old figure already can be under the new one
                    others.add(bounds);
                }
            }
            places.forEach((figure, place) -> {
                if(figures.entrySet().stream().anyMatch(e -> e.getValue() == figure && ((IDiagramModelObject)e.getKey()).eContainer() == holder)) {
                    others.add(place);
                }
            });
            Rectangle room = holder instanceof IDiagramModelObject object ? grown.getOrDefault(object, ViewGeometry.bounds(object)) : null;
            Rectangle best = null;
            int bestCost = Integer.MAX_VALUE;
            int[][] ways = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
            for(int i = 0; i < ways.length; i++) {
                int dx = ways[i][0];
                int dy = ways[i][1];
                Rectangle at = new Rectangle(dx > 0 ? from.right() + GAP : dx < 0 ? from.x - GAP - size.width : from.x,
                        dy > 0 ? from.bottom() + GAP : dy < 0 ? from.y - GAP - size.height : from.y, size.width, size.height);
                Rectangle start = at.getCopy();
                for(Rectangle in; (in = blocking(others, at)) != null;) {
                    if(dx != 0) {
                        at.x = dx > 0 ? in.right() + 2 * MARGIN : in.x - 2 * MARGIN - at.width;
                    }
                    else {
                        at.y = dy > 0 ? in.bottom() + 2 * MARGIN : in.y - 2 * MARGIN - at.height;
                    }
                }
                if(i > 1 && (at.x < MARGIN || at.y < MARGIN)) {
                    continue; // left or above, off the view or its holder
                }
                boolean outside = room != null && (at.right() + MARGIN > room.width || at.bottom() + MARGIN > room.height);
                int cost = Math.abs(at.x - start.x) + Math.abs(at.y - start.y) + (outside ? 1_000_000 : 0);
                if(cost < bestCost) {
                    best = at;
                    bestCost = cost;
                }
            }
            Rectangle inside = best;
            for(Object parent = holder; parent instanceof IDiagramModelObject object; parent = object.eContainer()) {
                Rectangle bounds = grown.getOrDefault(object, ViewGeometry.bounds(object)).getCopy();
                int width = Math.max(bounds.width, inside.right() + MARGIN);
                int height = Math.max(bounds.height, inside.bottom() + MARGIN);
                if(width == bounds.width && height == bounds.height) {
                    break;
                }
                bounds.setSize(width, height);
                grown.put(object, bounds);
                inside = bounds;
            }
            return best;
        }

        private static Rectangle blocking(List<Rectangle> others, Rectangle at) {
            Rectangle around = at.getCopy().expand(MARGIN, MARGIN);
            return others.stream().filter(around::intersects).findFirst().orElse(null);
        }
    }
}
