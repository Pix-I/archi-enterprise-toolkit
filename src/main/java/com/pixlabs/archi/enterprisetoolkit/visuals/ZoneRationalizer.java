package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.draw2d.geometry.Rectangle;
import org.eclipse.emf.ecore.EObject;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IConnectable;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.ViewGeometry;

/**
 * Prettify diagram (formerly Rationalize networking zones). First it tidies the view: when a view draws the same
 * element more than once and one of its figures holds others (a networking zone, a node, a
 * grouping...), keeps one figure of it (the outermost, top-left) and moves everything nested
 * in the others into it. All the kept figure then holds (what it had, then what came in,
 * each in reading order) is laid out in a grid with room around each figure, and it is sized
 * to fit. Elements drawn twice with nothing inside are left alone. Connections to the other figures go
 * to the kept one (dropped when it already has the same one), the other figures are removed,
 * and the bendpoints of connections whose figures moved are cleared.
 * <p>
 * Then it lays the whole view out ({@link LayeredLayout}): linked figures close by, in rows
 * that follow the ArchiMate layers and the connections' direction, with as few crossing
 * connections as it can, everything packed into a block shaped like a screen. Each figure
 * holding others is laid out inside first, then sized to fit what it holds. A connection
 * crossing rows bends in a lane kept for it. Before that, each element holding nothing is
 * sized to show its name ({@link TextFit}), never below Archi's default size (an empty
 * grouping or location is only grown: it may be an area left to fill); a figure holding
 * others is wide enough for its name. The view's layout starts at its top-left corner;
 * notes with no connection (titles, legends) go in a row above the rest.
 * <p>
 * Only the view changes: no element or relationship is added, changed or removed.
 */
public final class ZoneRationalizer {

    /** Space between figures, and around them inside the zone. */
    static final int GAP = 30;
    /** Room for the zone's name above what it holds. */
    static final int TOP = 40;
    /** Where the layout starts on the view (its top-left corner). */
    static final int VIEW_MARGIN = 20;

    /**
     * What was done on the views (all zero when nothing was drawn twice); placed: the figures
     * the layout moved; fitted: the elements resized to fit their name.
     */
    public record Result(List<EditsCommand.Edit> edits, int zones, int removed, int moved, int reattached, int dropped, int grown, int notes,
            int nested, int duplicates, int placed, int routed, int fitted) {

        public Result(List<EditsCommand.Edit> edits, int zones, int removed, int moved, int reattached, int dropped, int grown, int notes) {
            this(edits, zones, removed, moved, reattached, dropped, grown, notes, 0, 0, 0, 0, 0);
        }

        public boolean changed() {
            return !edits.isEmpty();
        }
    }

    private ZoneRationalizer() {
    }

    /** The edits that rationalize the views, worked out without changing anything. */
    public static Result plan(List<IArchimateDiagramModel> views) {
        Planner planner = new Planner();
        try {
            for(IArchimateDiagramModel view : views) {
                planner.view(view);
            }
        }
        finally {
            planner.disposeMeasuring();
        }
        return new Result(planner.edits, planner.zones, planner.removed, planner.moved, planner.reattached, planner.dropped, planner.grown.size(),
                planner.notesPlaced, planner.nested, planner.duplicates, planner.placed.size(), planner.routes.size(), planner.fitted.size());
    }

    private static final class Planner {
        final List<EditsCommand.Edit> edits = new ArrayList<>();
        int zones;
        int removed;
        int moved;
        int reattached;
        int dropped;
        /** The figures that grew to fit what they hold (zones excluded). */
        final Set<IDiagramModelObject> grown = new HashSet<>();

        // the view as the edits will leave it (nothing changes while planning)
        final Map<IDiagramModelObject, Rectangle> planned = new HashMap<>();
        final Map<IDiagramModelObject, IDiagramModelContainer> movedTo = new LinkedHashMap<>();
        final Set<IDiagramModelObject> gone = new HashSet<>();
        final Set<IDiagramModelConnection> straightened = new HashSet<>();
        // the view's connections, with their ends as the edits will leave them, and those taken off
        final List<IDiagramModelConnection> connections = new ArrayList<>();
        final Map<IDiagramModelConnection, IConnectable[]> ends = new HashMap<>();
        final Set<IDiagramModelConnection> droppedConnections = new HashSet<>();
        /** Status notes put back in their corner, moved to a kept figure or removed. */
        int notesPlaced;
        /** Parts moved into their whole (composition or aggregation drawn as a connection). */
        int nested;
        /** Connections drawn twice (same relationship, or same plain line, between the same two ends) taken off. */
        int duplicates;
        /** The figure kept for each element merged. */
        final Map<EObject, IDiagramModelArchimateObject> keptFor = new HashMap<>();

        void view(IArchimateDiagramModel view) {
            // the figures of each element, in the order they are drawn (outer ones first)
            Map<EObject, List<IDiagramModelArchimateObject>> byElement = new LinkedHashMap<>();
            for(var it = view.eAllContents(); it.hasNext();) {
                EObject next = it.next();
                if(next instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
                    byElement.computeIfAbsent(figure.getArchimateElement(), z -> new ArrayList<>()).add(figure);
                }
                if(next instanceof IDiagramModelConnection c) {
                    connections.add(c);
                }
            }
            boolean merged = false;
            for(List<IDiagramModelArchimateObject> figures : byElement.values()) {
                // an element drawn more than once, one of its figures holding others (a zone, a
                // node, a grouping...); figures holding nothing are often drawn twice on purpose
                List<IDiagramModelArchimateObject> left = figures.stream().filter(f -> !gone.contains(f)).toList();
                if(left.size() > 1 && left.stream().anyMatch(f -> !children(f).isEmpty())) {
                    zone(left);
                    merged = true;
                }
            }
            if(merged) {
                // safety net: a connection still reaching into a removed figure goes too
                for(IDiagramModelConnection c : new ArrayList<>(connections)) {
                    if(!droppedConnections.contains(c) && (removedEnd(source(c)) || removedEnd(target(c)))) {
                        disconnect(c);
                        dropped++;
                    }
                }
            }
            nest();
            duplicateConnections();
            layout(view);
            statusNotes(view);
        }

        // ------------------------------------------------------------ layout

        /** The elements resized to fit their name. */
        final Set<IDiagramModelObject> fitted = new HashSet<>();
        /** Measures text on the screen (made when first needed, disposed at the end), or roughly outside Archi. */
        private org.eclipse.swt.graphics.Image measureImage;
        private org.eclipse.swt.graphics.GC measureGC;
        private boolean noScreen;

        /** Measures text in the figure's font (its own, else the view font set in Archi's preferences). */
        TextFit.Measure measure(IDiagramModelObject figure) {
            if(noScreen) {
                return TextFit.ROUGH;
            }
            try {
                org.eclipse.swt.widgets.Display display = org.eclipse.swt.widgets.Display.getCurrent();
                if(display == null) {
                    noScreen = true;
                    return TextFit.ROUGH;
                }
                if(measureGC == null) {
                    measureImage = new org.eclipse.swt.graphics.Image(display, 1, 1);
                    measureGC = new org.eclipse.swt.graphics.GC(measureImage);
                }
                String own = figure instanceof com.archimatetool.model.IFontAttribute f ? f.getFont() : null;
                org.eclipse.swt.graphics.Font chosen = own == null || own.isBlank() ? null : com.archimatetool.editor.ui.FontFactory.getViewFont(own);
                org.eclipse.swt.graphics.Font font = chosen != null ? chosen : com.archimatetool.editor.ui.FontFactory.getDefaultUserViewFont();
                org.eclipse.swt.graphics.GC gc = measureGC;
                gc.setFont(font);
                int lineHeight = gc.getFontMetrics().getHeight();
                return new TextFit.Measure() {
                    @Override
                    public int width(String text) {
                        gc.setFont(font);
                        return gc.textExtent(text).x;
                    }

                    @Override
                    public int lineHeight() {
                        return lineHeight;
                    }
                };
            }
            catch(RuntimeException | LinkageError ex) {
                noScreen = true; // outside Archi
                return TextFit.ROUGH;
            }
        }

        void disposeMeasuring() {
            if(measureGC != null) {
                measureGC.dispose();
                measureImage.dispose();
            }
        }

        /** The figures the layout moved, the containers it resized, and the connections it routed (their points, absolute). */
        final Set<IDiagramModelObject> placed = new HashSet<>();
        final Map<IDiagramModelConnection, List<int[]>> routes = new LinkedHashMap<>();
        /** The routes as the layout gives them: in the content of their container, made absolute once all is placed. */
        private final Map<IDiagramModelConnection, Object[]> localRoutes = new LinkedHashMap<>();

        /**
         * Lays out the whole view with {@link LayeredLayout}: the figures each figure holds first
         * (it is then sized to fit them, with room for its name), then the view's own figures,
         * from the top-left corner of where they were. Connections crossing rows bend in the lane
         * kept for them; the others are drawn straight.
         */
        void layout(IArchimateDiagramModel view) {
            localRoutes.clear(); // the planner may lay out several views
            arrange(view);
            Map<IDiagramModelConnection, List<int[]>> viewRoutes = new LinkedHashMap<>();
            for(Map.Entry<IDiagramModelConnection, Object[]> entry : localRoutes.entrySet()) {
                IDiagramModelContainer container = (IDiagramModelContainer)entry.getValue()[0];
                Rectangle origin = container instanceof IDiagramModelObject o ? absolute(o) : new Rectangle(0, 0, 0, 0);
                List<int[]> points = new ArrayList<>();
                for(int[] point : (int[][])entry.getValue()[1]) {
                    points.add(new int[] {origin.x + point[0], origin.y + point[1]});
                }
                viewRoutes.put(entry.getKey(), points);
            }
            for(Map.Entry<IDiagramModelConnection, List<int[]>> entry : viewRoutes.entrySet()) {
                bend(entry.getKey(), entry.getValue());
            }
            routes.putAll(viewRoutes);
        }

        /** Lays out what the container holds (status notes stay in their corner); for a figure, sizes it to fit. */
        private void arrange(IDiagramModelContainer container) {
            List<IDiagramModelObject> items = new ArrayList<>(children(container));
            items.removeIf(StatusNotes::isStatusNote);
            for(IDiagramModelObject item : items) {
                if(item instanceof IDiagramModelContainer inner && children(inner).stream().anyMatch(c -> !StatusNotes.isStatusNote(c))) {
                    arrange(inner);
                }
            }
            if(items.isEmpty()) {
                return;
            }
            items.sort(READING); // the first order: as they were read
            // each element holding nothing sized to show its name (never below Archi's default size)
            for(IDiagramModelObject item : items) {
                if(item instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                        && !(figure.getArchimateElement() instanceof com.archimatetool.model.IJunction)
                        && children(figure).stream().allMatch(StatusNotes::isStatusNote)) {
                    Rectangle b = rect(item);
                    org.eclipse.draw2d.geometry.Dimension size = TextFit.fit(figure.getArchimateElement().getName(), measure(figure),
                            ViewGeometry.defaultSize(figure));
                    if(figure.getArchimateElement() instanceof com.archimatetool.model.IGrouping
                            || figure.getArchimateElement() instanceof com.archimatetool.model.ILocation) {
                        // an area drawn large to be filled: only grown
                        size = new org.eclipse.draw2d.geometry.Dimension(Math.max(size.width, b.width), Math.max(size.height, b.height));
                    }
                    if(size.width != b.width || size.height != b.height) {
                        resize(item, b.x, b.y, size.width, size.height);
                        straighten(item);
                        fitted.add(item);
                    }
                }
            }
            // notes with no connection (titles, legends...) go in a row above the rest, in reading order
            List<IDiagramModelObject> header = new ArrayList<>();
            for(IDiagramModelObject item : items) {
                if(item instanceof IDiagramModelNote && !linked(item)) {
                    header.add(item);
                }
            }
            if(!header.isEmpty() && header.size() < items.size()) {
                items.removeAll(header);
            }
            else {
                header.clear(); // only notes: laid out as the rest
            }
            List<LayeredLayout.Node> nodes = new ArrayList<>();
            for(IDiagramModelObject item : items) {
                Rectangle b = rect(item);
                nodes.add(new LayeredLayout.Node(b.width, b.height, b.x + b.width / 2.0, b.y + b.height / 2.0, rank(item)));
            }
            // the connections between two of them, or between figures they hold
            List<LayeredLayout.Edge> edges = new ArrayList<>();
            List<IDiagramModelConnection> edgeConnections = new ArrayList<>();
            List<Boolean> turned = new ArrayList<>();
            for(IDiagramModelConnection c : connections) {
                if(droppedConnections.contains(c) || !(source(c) instanceof IDiagramModelObject s) || !(target(c) instanceof IDiagramModelObject t)
                        || removedEnd(s) || removedEnd(t)) {
                    continue;
                }
                int a = items.indexOf(lift(s, container));
                int b = items.indexOf(lift(t, container));
                if(a < 0 || b < 0 || a == b) {
                    continue;
                }
                boolean row;
                boolean down;
                // side by side only between the connection's own ends: one between figures they hold
                // (e.g. software in two servers) would put all the servers in one long row
                boolean own = items.get(a) == s && items.get(b) == t;
                if(own && undirected(c, items.get(a), items.get(b))) {
                    // as it was drawn: side by side when mostly across, else the upper one above
                    Rectangle from = absolute(items.get(a));
                    Rectangle to = absolute(items.get(b));
                    int dx = to.getCenter().x - from.getCenter().x;
                    int dy = to.getCenter().y - from.getCenter().y;
                    row = Math.abs(dx) > Math.abs(dy);
                    down = row ? dx >= 0 : dy >= 0;
                }
                else {
                    row = own && sameRow(c, items.get(a), items.get(b));
                    down = row || downwards(c, items.get(a), items.get(b));
                }
                // between figures nested in two figures of one layer (software in two servers): keeps
                // those two close, sets no rows (else such figures make a long chain)
                int ra = rank(items.get(a));
                int rb = rank(items.get(b));
                boolean weak = !own && (ra == rb || ra < 0 || rb < 0);
                edges.add(down ? new LayeredLayout.Edge(a, b, row, weak) : new LayeredLayout.Edge(b, a, row, weak));
                edgeConnections.add(c);
                turned.add(!down);
            }
            LayeredLayout.Placement p = LayeredLayout.layout(nodes, edges);

            int ox;
            int oy;
            if(container instanceof IDiagramModelObject) {
                ox = GAP;
                oy = TOP;
            }
            else {
                // the view: from its top-left corner, so it all shows on the screen
                ox = VIEW_MARGIN;
                oy = VIEW_MARGIN;
            }
            // the header row, wrapped at the width of the rest
            int hx = 0;
            int hy = 0;
            int rowHeight = 0;
            int headerWidth = 0;
            for(IDiagramModelObject note : header) {
                Rectangle b = rect(note);
                if(hx > 0 && hx + b.width > Math.max(p.width(), b.width)) {
                    hx = 0;
                    hy += rowHeight + GAP;
                    rowHeight = 0;
                }
                if(b.x != ox + hx || b.y != oy + hy) {
                    resize(note, ox + hx, oy + hy, b.width, b.height);
                    straighten(note);
                    placed.add(note);
                }
                headerWidth = Math.max(headerWidth, hx + b.width);
                rowHeight = Math.max(rowHeight, b.height);
                hx += b.width + GAP;
            }
            int headerHeight = header.isEmpty() ? 0 : hy + rowHeight + GAP;
            oy += headerHeight;
            for(int i = 0; i < items.size(); i++) {
                IDiagramModelObject item = items.get(i);
                Rectangle b = rect(item);
                if(b.x != ox + p.x()[i] || b.y != oy + p.y()[i]) {
                    resize(item, ox + p.x()[i], oy + p.y()[i], b.width, b.height);
                    straighten(item);
                    placed.add(item);
                }
            }
            for(int k = 0; k < edges.size(); k++) {
                int[][] points = p.bends()[k];
                if(points.length == 0) {
                    continue;
                }
                int[][] local = new int[points.length][];
                for(int j = 0; j < points.length; j++) {
                    int[] point = points[turned.get(k) ? points.length - 1 - j : j]; // from the connection's source
                    local[j] = new int[] {ox + point[0], oy + point[1]};
                }
                localRoutes.put(edgeConnections.get(k), new Object[] {container, local});
            }
            if(container instanceof IDiagramModelObject figure) {
                Rectangle b = rect(figure);
                // wide enough for its name on one line too, and never below Archi's default size
                org.eclipse.draw2d.geometry.Dimension least = ViewGeometry.defaultSize(figure);
                int name = figure instanceof com.archimatetool.model.INameable named ? TextFit.nameWidth(named.getName(), measure(figure)) : 0;
                int width = Math.max(Math.max(least.width, name), GAP + Math.max(p.width(), headerWidth) + GAP);
                int height = Math.max(least.height, TOP + headerHeight + p.height() + GAP);
                if(width != b.width || height != b.height) {
                    resize(figure, b.x, b.y, width, height);
                    straighten(figure);
                    grown.add(figure);
                }
            }
        }

        /** Whether a connection of the view (still on it) starts or ends on the figure. */
        private boolean linked(IDiagramModelObject figure) {
            for(IDiagramModelConnection c : connections) {
                if(!droppedConnections.contains(c) && (source(c) == figure || target(c) == figure)) {
                    return true;
                }
            }
            return false;
        }

        /** The figure holding it that is one of the container's own figures (itself when it is one); null when outside. */
        private IDiagramModelObject lift(IDiagramModelObject figure, IDiagramModelContainer container) {
            for(IDiagramModelObject f = figure; f != null; f = parent(f) instanceof IDiagramModelObject o ? o : null) {
                if(parent(f) == container) {
                    return f;
                }
            }
            return null;
        }

        /**
         * Whether the connection is drawn from its source down to its target. Between two ArchiMate
         * layers, the upper layer is above (motivation, strategy, business, application, technology,
         * implementation); in one layer, what serves, realizes or specializes is below what it
         * serves, realizes or specializes; anything else (triggering, flow, composition...) goes down.
         */
        private boolean downwards(IDiagramModelConnection c, IDiagramModelObject source, IDiagramModelObject target) {
            int from = rank(source);
            int to = rank(target);
            if(from >= 0 && to >= 0 && from != to) {
                return from < to;
            }
            if(c instanceof IDiagramModelArchimateConnection a) {
                var relationship = a.getArchimateRelationship();
                return !(relationship instanceof com.archimatetool.model.IServingRelationship
                        || relationship instanceof com.archimatetool.model.IRealizationRelationship
                        || relationship instanceof com.archimatetool.model.ISpecializationRelationship);
            }
            return true;
        }

        /** An association (or a plain line) in one ArchiMate layer, or with an element outside the layers: it says nothing of which goes where. */
        private static boolean undirected(IDiagramModelConnection c, IDiagramModelObject source, IDiagramModelObject target) {
            boolean association = c instanceof IDiagramModelArchimateConnection a
                    ? a.getArchimateRelationship() instanceof com.archimatetool.model.IAssociationRelationship : true;
            int from = rank(source);
            int to = rank(target);
            return association && (from == to || from < 0 || to < 0);
        }

        /**
         * Whether the connection is a flow or triggering in one ArchiMate layer (or with a
         * junction or other element outside the layers): drawn left to right in one row, as a
         * process flow is.
         */
        private static boolean sameRow(IDiagramModelConnection c, IDiagramModelObject source, IDiagramModelObject target) {
            if(!(c instanceof IDiagramModelArchimateConnection a) || !(a.getArchimateRelationship() instanceof com.archimatetool.model.IFlowRelationship
                    || a.getArchimateRelationship() instanceof com.archimatetool.model.ITriggeringRelationship)) {
                return false;
            }
            int from = rank(source);
            int to = rank(target);
            return from == to || from < 0 || to < 0;
        }

        /** The ArchiMate layer of the figure's element, from the top; -1 for other figures and elements (location, grouping, junction). */
        private static int rank(IDiagramModelObject figure) {
            if(!(figure instanceof IDiagramModelArchimateObject f) || f.getArchimateElement() == null) {
                return -1;
            }
            EObject e = f.getArchimateElement();
            if(e instanceof com.archimatetool.model.IMotivationElement) {
                return 0;
            }
            if(e instanceof com.archimatetool.model.IStrategyElement) {
                return 1;
            }
            if(e instanceof com.archimatetool.model.IBusinessElement) {
                return 2;
            }
            if(e instanceof com.archimatetool.model.IApplicationElement) {
                return 3;
            }
            if(e instanceof com.archimatetool.model.ITechnologyElement || e instanceof com.archimatetool.model.IPhysicalElement) {
                return 4;
            }
            if(e instanceof com.archimatetool.model.IImplementationMigrationElement) {
                return 5;
            }
            return -1;
        }

        /** Where the figure will be on the view (its planned bounds, through the figures holding it). */
        private Rectangle absolute(IDiagramModelObject figure) {
            Rectangle result = rect(figure);
            for(IDiagramModelContainer p = parent(figure); p instanceof IDiagramModelObject o; p = parent(o)) {
                Rectangle b = rect(o);
                result.translate(b.x, b.y);
            }
            return result;
        }

        /** Gives the connection bendpoints at the points (absolute), replacing those it has. */
        private void bend(IDiagramModelConnection c, List<int[]> points) {
            if(!(source(c) instanceof IDiagramModelObject s) || !(target(c) instanceof IDiagramModelObject t)) {
                return;
            }
            org.eclipse.draw2d.geometry.Point from = absolute(s).getCenter();
            org.eclipse.draw2d.geometry.Point to = absolute(t).getCenter();
            List<com.archimatetool.model.IDiagramModelBendpoint> wanted = new ArrayList<>();
            for(int[] point : points) {
                com.archimatetool.model.IDiagramModelBendpoint bendpoint = com.archimatetool.model.IArchimateFactory.eINSTANCE.createDiagramModelBendpoint();
                bendpoint.setStartX(point[0] - from.x);
                bendpoint.setStartY(point[1] - from.y);
                bendpoint.setEndX(point[0] - to.x);
                bendpoint.setEndY(point[1] - to.y);
                wanted.add(bendpoint);
            }
            List<com.archimatetool.model.IDiagramModelBendpoint> old = new ArrayList<>();
            edits.add(new EditsCommand.Edit(() -> {
                old.clear();
                old.addAll(c.getBendpoints());
                c.getBendpoints().clear();
                c.getBendpoints().addAll(wanted);
            }, () -> {
                c.getBendpoints().clear();
                c.getBendpoints().addAll(old);
            }));
        }

        /**
         * A composition or aggregation drawn as a connection is drawn nested instead: the part
         * (the target) moves into the whole (the source), below what it holds, and the connection
         * leaves the view (the relationship stays in the model). A part already inside its whole is
         * left as it is; a part goes into the first whole only; a whole inside its part is skipped.
         */
        boolean nest() {
            Set<IDiagramModelObject> placed = new HashSet<>();
            boolean any = false;
            for(IDiagramModelConnection c : new ArrayList<>(connections)) {
                if(droppedConnections.contains(c) || !(c instanceof IDiagramModelArchimateConnection archimate)
                        || !(archimate.getArchimateRelationship() instanceof com.archimatetool.model.ICompositionRelationship
                                || archimate.getArchimateRelationship() instanceof com.archimatetool.model.IAggregationRelationship)
                        || !(source(c) instanceof IDiagramModelArchimateObject whole) || !(target(c) instanceof IDiagramModelArchimateObject part)
                        || whole == part || removedEnd(whole) || removedEnd(part) || placed.contains(part)
                        || inside(part, whole) || inside(whole, part)) {
                    continue;
                }
                int bottom = TOP - GAP;
                for(IDiagramModelObject held : children(whole)) {
                    if(!StatusNotes.isStatusNote(held)) {
                        bottom = Math.max(bottom, rect(held).bottom());
                    }
                }
                Rectangle b = rect(part);
                move(part, whole, GAP, bottom + GAP, b.width, b.height);
                straighten(part);
                disconnect(c);
                placed.add(part);
                nested++;
                any = true;
            }
            return any;
        }

        /**
         * A relationship drawn more than once between the same two ends (either way), or the same
         * kind of plain line drawn twice between them: the first is kept, the others leave the view.
         */
        void duplicateConnections() {
            Set<String> seen = new HashSet<>();
            for(IDiagramModelConnection c : new ArrayList<>(connections)) {
                if(droppedConnections.contains(c)) {
                    continue;
                }
                IConnectable s = source(c);
                IConnectable t = target(c);
                if(s == null || t == null || removedEnd(s) || removedEnd(t)) {
                    continue;
                }
                Object what = c instanceof IDiagramModelArchimateConnection a && a.getArchimateRelationship() != null
                        ? a.getArchimateRelationship() : c.eClass().getName() + ":" + (c.getName() == null ? "" : c.getName());
                String a = System.identityHashCode(s) + "-" + System.identityHashCode(t);
                String b = System.identityHashCode(t) + "-" + System.identityHashCode(s);
                String id = what instanceof EObject e ? String.valueOf(System.identityHashCode(e)) : what.toString();
                if(seen.contains(id + "|" + a) || seen.contains(id + "|" + b)) {
                    disconnect(c);
                    duplicates++;
                }
                else {
                    seen.add(id + "|" + a);
                }
            }
        }

        /** Whether the figure is (as planned) somewhere inside the container. */
        boolean inside(IDiagramModelObject figure, IDiagramModelObject container) {
            for(IDiagramModelContainer p = parent(figure); p != null; p = p instanceof IDiagramModelObject o ? parent(o) : null) {
                if(p == container) {
                    return true;
                }
            }
            return false;
        }

        /** Keeps the outermost, top-left figure of the element and folds the others into it. */
        void zone(List<IDiagramModelArchimateObject> figures) {
            IDiagramModelArchimateObject kept = figures.stream()
                    .min(Comparator.<IDiagramModelArchimateObject>comparingInt(this::plannedDepth)
                            .thenComparingInt(f -> ViewGeometry.absoluteBounds(f).y)
                            .thenComparingInt(f -> ViewGeometry.absoluteBounds(f).x))
                    .orElseThrow();
            Set<IDiagramModelArchimateObject> others = new HashSet<>(figures);
            others.remove(kept);
            keptFor.put(kept.getArchimateElement(), kept);
            zones++;

            // what the kept zone holds, then what the others hold (a duplicate nested in another
            // one isn't moved: it goes too), each in reading order
            // status notes stay in their element's top-left corner: never laid out nor moved
            List<IDiagramModelObject> items = new ArrayList<>(children(kept));
            items.removeIf(others::contains);
            items.removeIf(StatusNotes::isStatusNote);
            items.sort(READING);
            int own = items.size();
            List<IDiagramModelObject> incoming = new ArrayList<>();
            for(IDiagramModelArchimateObject figure : figures.stream().sorted(Comparator.comparingInt(f -> ViewGeometry.absoluteBounds(f).y)).toList()) {
                if(figure != kept) {
                    List<IDiagramModelObject> held = new ArrayList<>(children(figure));
                    held.removeIf(others::contains);
                    held.removeIf(StatusNotes::isStatusNote); // they go with their figure
                    held.sort(READING);
                    incoming.addAll(held);
                }
            }
            items.addAll(incoming);

            // a grid: about as many columns as rows, each row as wide as the widest needs
            Rectangle zone = rect(kept);
            int widest = 0;
            int widths = 0;
            for(IDiagramModelObject item : items) {
                widest = Math.max(widest, rect(item).width);
                widths += rect(item).width;
            }
            int columns = Math.max(1, (int)Math.ceil(Math.sqrt(items.size())));
            int average = items.isEmpty() ? 0 : widths / items.size();
            int rowLimit = GAP + Math.max(widest, columns * average + (columns - 1) * GAP);
            int x = GAP;
            int y = TOP;
            int rowHeight = 0;
            int right = 0;
            int bottom = 0;
            for(int i = 0; i < items.size(); i++) {
                IDiagramModelObject item = items.get(i);
                Rectangle b = rect(item);
                if(x > GAP && x + b.width > rowLimit) {
                    x = GAP;
                    y += rowHeight + GAP;
                    rowHeight = 0;
                }
                if(i < own) {
                    place(item, x, y, b.width, b.height);
                }
                else {
                    move(item, kept, x, y, b.width, b.height);
                    moved++;
                }
                straighten(item);
                right = Math.max(right, x + b.width);
                bottom = Math.max(bottom, y + b.height);
                rowHeight = Math.max(rowHeight, b.height);
                x += b.width + GAP;
            }
            int width = Math.max(zone.width, right + GAP);
            int height = Math.max(zone.height, bottom + GAP);
            if(width != zone.width || height != zone.height) {
                resize(kept, zone.x, zone.y, width, height);
                makeRoom(kept, others, zone, width - zone.width, height - zone.height);
            }

            // connections of the other figures go to the kept one (their ends as earlier merges left them)
            Set<String> keptConnections = new HashSet<>();
            for(IDiagramModelConnection c : connections) {
                if(!droppedConnections.contains(c) && (source(c) == kept || target(c) == kept)) {
                    keptConnections.add(key(c, source(c), target(c)));
                }
            }
            for(IDiagramModelConnection c : new ArrayList<>(connections)) {
                if(droppedConnections.contains(c) || !others.contains(source(c)) && !others.contains(target(c))) {
                    continue;
                }
                IConnectable source = others.contains(source(c)) ? kept : source(c);
                IConnectable target = others.contains(target(c)) ? kept : target(c);
                // one between two figures of the element would loop on the kept one: dropped
                if(source != target && keptConnections.add(key(c, source, target))) {
                    reconnect(c, source, target);
                    clearBendpoints(c);
                    reattached++;
                }
                else {
                    disconnect(c);
                    dropped++;
                }
            }

            // the other figures go, the nested ones first
            List<IDiagramModelArchimateObject> goneFigures = new ArrayList<>(others);
            goneFigures.sort(Comparator.comparingInt(Planner::depth).reversed());
            for(IDiagramModelArchimateObject figure : goneFigures) {
                remove(figure);
                gone.add(figure);
                removed++;
            }
        }

        /**
         * Puts every status note of the view in its element's top-left corner, at its size and
         * drawn above what the figure holds. A note on a figure merged away goes to the kept
         * figure when that one has none; a second note on a figure, or a note not on its
         * element's figure, is removed.
         */
        void statusNotes(IArchimateDiagramModel view) {
            List<IDiagramModelNote> notes = new ArrayList<>();
            for(var it = view.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelNote note && StatusNotes.isStatusNote(note)) {
                    notes.add(note);
                }
            }
            Set<IDiagramModelContainer> claimed = new HashSet<>();
            List<IDiagramModelNote> homeless = new ArrayList<>();
            // first the notes on their own figure, kept
            for(IDiagramModelNote note : notes) {
                IDiagramModelContainer parent = parent(note);
                if(!removedEnd(note) && ownFigure(note, parent) && claimed.add(parent)) {
                    if(corner(note, parent)) {
                        notesPlaced++;
                    }
                }
                else {
                    homeless.add(note);
                }
            }
            // then the others: to the kept figure of their element when it has none, else removed
            for(IDiagramModelNote note : homeless) {
                IDiagramModelArchimateObject kept = keptFor.get(elementOf(note));
                if(kept != null && !gone.contains(kept) && claimed.add(kept)) {
                    move(note, kept, StatusNotes.INSET, StatusNotes.INSET, StatusNotes.SIZE, StatusNotes.SIZE);
                    notesPlaced++;
                }
                else if(!removedEnd(note)) {
                    remove(note);
                    gone.add(note);
                    notesPlaced++;
                }
            }
        }

        /** The element the note is for: its statusNoteFor id, else the element of the figure it is on (as drawn). */
        private EObject elementOf(IDiagramModelNote note) {
            String id = StatusNotes.elementOf(note);
            if(note.eContainer() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                    && (id == null || id.equals(figure.getArchimateElement().getId()))) {
                return figure.getArchimateElement();
            }
            for(EObject element : keptFor.keySet()) {
                if(element instanceof com.archimatetool.model.IIdentifier i && i.getId().equals(id)) {
                    return element;
                }
            }
            return null;
        }

        private static boolean ownFigure(IDiagramModelNote note, IDiagramModelContainer parent) {
            String id = StatusNotes.elementOf(note);
            return parent instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                    && (id == null || id.equals(figure.getArchimateElement().getId()));
        }

        /** In the top-left corner, at its size, last of the figure's children (drawn on top). */
        private boolean corner(IDiagramModelNote note, IDiagramModelContainer parent) {
            Rectangle b = rect(note);
            List<IDiagramModelObject> held = children(parent);
            boolean onTop = !held.isEmpty() && held.get(held.size() - 1) == note && parent.getChildren().get(parent.getChildren().size() - 1) == note;
            if(b.x != StatusNotes.INSET || b.y != StatusNotes.INSET || b.width != StatusNotes.SIZE || b.height != StatusNotes.SIZE || !onTop) {
                move(note, parent, StatusNotes.INSET, StatusNotes.INSET, StatusNotes.SIZE, StatusNotes.SIZE);
                return true;
            }
            return false;
        }

        /**
         * Moves the figures beside or below the grown figure (in the same container) by as much
         * as it grew: below it and across its new width down, to its right and across its new
         * height right.
         */
        void makeRoom(IDiagramModelObject kept, Set<? extends IDiagramModelObject> others, Rectangle old, int dx, int dy) {
            IDiagramModelContainer container = parent(kept);
            if(container == null) {
                return;
            }
            for(IDiagramModelObject sibling : children(container)) {
                if(sibling == kept || others.contains(sibling) || StatusNotes.isStatusNote(sibling)) {
                    continue;
                }
                Rectangle b = rect(sibling);
                if(dy > 0 && b.y >= old.bottom() && b.x < old.x + old.width + dx && b.right() > old.x) {
                    resize(sibling, b.x, b.y + dy, b.width, b.height);
                    straighten(sibling);
                }
                else if(dx > 0 && b.x >= old.right() && b.y < old.y + old.height + dy && b.bottom() > old.y) {
                    resize(sibling, b.x + dx, b.y, b.width, b.height);
                    straighten(sibling);
                }
            }
        }

        // ------------------------------------------------------------ the view as planned

        static final Comparator<IDiagramModelObject> READING = Comparator.<IDiagramModelObject>comparingInt(f -> f.getBounds().getY())
                .thenComparingInt(f -> f.getBounds().getX());

        Rectangle rect(IDiagramModelObject figure) {
            Rectangle r = planned.get(figure);
            return r != null ? r.getCopy() : ViewGeometry.bounds(figure);
        }

        IDiagramModelContainer parent(IDiagramModelObject figure) {
            IDiagramModelContainer to = movedTo.get(figure);
            return to != null ? to : figure.eContainer() instanceof IDiagramModelContainer c ? c : null;
        }

        /** What the container holds once the edits are done. */
        List<IDiagramModelObject> children(IDiagramModelContainer container) {
            List<IDiagramModelObject> result = new ArrayList<>();
            for(IDiagramModelObject child : container.getChildren()) {
                if(!gone.contains(child) && parent(child) == container) {
                    result.add(child);
                }
            }
            for(Map.Entry<IDiagramModelObject, IDiagramModelContainer> entry : movedTo.entrySet()) {
                if(entry.getValue() == container && !result.contains(entry.getKey()) && !gone.contains(entry.getKey())) {
                    result.add(entry.getKey());
                }
            }
            return result;
        }

        int plannedDepth(IDiagramModelObject figure) {
            int depth = 0;
            for(IDiagramModelContainer p = parent(figure); p instanceof IDiagramModelObject o; p = parent(o)) {
                depth++;
            }
            return depth;
        }

        /** Clears the bendpoints of the connections of the figure and of what it holds: they would point where it was. */
        void straighten(IDiagramModelObject figure) {
            List<IDiagramModelConnection> connections = new ArrayList<>(figure.getSourceConnections());
            connections.addAll(figure.getTargetConnections());
            for(IDiagramModelConnection c : connections) {
                clearBendpoints(c);
            }
            if(figure instanceof IDiagramModelContainer container) {
                for(IDiagramModelObject child : container.getChildren()) {
                    straighten(child);
                }
            }
        }

        IConnectable source(IDiagramModelConnection c) {
            IConnectable[] e = ends.get(c);
            return e != null ? e[0] : c.getSource();
        }

        IConnectable target(IDiagramModelConnection c) {
            IConnectable[] e = ends.get(c);
            return e != null ? e[1] : c.getTarget();
        }

        /** Whether the end is a figure removed, or inside one, or a connection taken off. */
        boolean removedEnd(IConnectable end) {
            if(end instanceof IDiagramModelConnection c) {
                return droppedConnections.contains(c);
            }
            if(end instanceof IDiagramModelObject figure) {
                for(IDiagramModelObject f = figure; f != null; f = parent(f) instanceof IDiagramModelObject p ? p : null) {
                    if(gone.contains(f)) {
                        return true;
                    }
                }
            }
            return false;
        }

        /** Same relationship (or same kind of plain connection) between the same figures. */
        static String key(IDiagramModelConnection c, IConnectable source, IConnectable target) {
            Object what = c instanceof IDiagramModelArchimateConnection a ? a.getArchimateRelationship() : c.eClass();
            return System.identityHashCode(what) + ":" + System.identityHashCode(source) + ">" + System.identityHashCode(target);
        }

        static int depth(EObject object) {
            int depth = 0;
            for(EObject o = object.eContainer(); o instanceof IDiagramModelObject; o = o.eContainer()) {
                depth++;
            }
            return depth;
        }

        // ------------------------------------------------------------ undoable edits

        void move(IDiagramModelObject child, IDiagramModelContainer to, int x, int y, int width, int height) {
            movedTo.put(child, to);
            planned.put(child, new Rectangle(x, y, width, height));
            int[] index = new int[1];
            IDiagramModelContainer[] from = new IDiagramModelContainer[1];
            IBounds[] old = new IBounds[1];
            edits.add(new EditsCommand.Edit(() -> {
                from[0] = (IDiagramModelContainer)child.eContainer();
                index[0] = from[0].getChildren().indexOf(child);
                old[0] = child.getBounds().getCopy();
                from[0].getChildren().remove(child);
                child.setBounds(x, y, child.getBounds().getWidth() > 0 ? width : -1, child.getBounds().getHeight() > 0 ? height : -1);
                to.getChildren().add(child);
            }, () -> {
                to.getChildren().remove(child);
                child.setBounds(old[0]);
                from[0].getChildren().add(index[0], child);
            }));
        }

        void place(IDiagramModelObject figure, int x, int y, int width, int height) {
            Rectangle now = rect(figure);
            if(now.x != x || now.y != y) {
                resize(figure, x, y, width, height);
            }
        }

        void resize(IDiagramModelObject figure, int x, int y, int width, int height) {
            planned.put(figure, new Rectangle(x, y, width, height));
            // a figure at Archi's default size (-1) keeps it when only moved
            boolean defaultSize = figure.getBounds().getWidth() <= 0 || figure.getBounds().getHeight() <= 0;
            Rectangle size = ViewGeometry.bounds(figure);
            boolean keepDefault = defaultSize && width == size.width && height == size.height;
            IBounds[] old = new IBounds[1];
            edits.add(new EditsCommand.Edit(() -> {
                old[0] = figure.getBounds().getCopy();
                figure.setBounds(x, y, keepDefault ? -1 : width, keepDefault ? -1 : height);
            }, () -> figure.setBounds(old[0])));
        }

        void reconnect(IDiagramModelConnection c, IConnectable source, IConnectable target) {
            ends.put(c, new IConnectable[] { source, target });
            IConnectable[] old = new IConnectable[2];
            edits.add(new EditsCommand.Edit(() -> {
                old[0] = c.getSource();
                old[1] = c.getTarget();
                c.connect(source, target);
            }, () -> c.connect(old[0], old[1])));
        }

        void clearBendpoints(IDiagramModelConnection c) {
            if(c.getBendpoints().isEmpty() || !straightened.add(c)) {
                return;
            }
            List<com.archimatetool.model.IDiagramModelBendpoint> old = new ArrayList<>();
            edits.add(new EditsCommand.Edit(() -> {
                old.clear();
                old.addAll(c.getBendpoints());
                c.getBendpoints().clear();
            }, () -> c.getBendpoints().addAll(old)));
        }

        /**
         * Takes the connection off the view, and the connections drawn to or from it before it;
         * it keeps its ends, so undo hooks it back on them (in the reverse order).
         */
        void disconnect(IDiagramModelConnection c) {
            if(!droppedConnections.add(c)) {
                return;
            }
            for(IDiagramModelConnection other : connections) {
                if(!droppedConnections.contains(other) && (source(other) == c || target(other) == c)) {
                    disconnect(other);
                }
            }
            edits.add(new EditsCommand.Edit(c::disconnect, c::reconnect));
        }

        void remove(IDiagramModelObject figure) {
            int[] index = new int[1];
            IDiagramModelContainer[] parent = new IDiagramModelContainer[1];
            edits.add(new EditsCommand.Edit(() -> {
                parent[0] = (IDiagramModelContainer)figure.eContainer();
                index[0] = parent[0].getChildren().indexOf(figure);
                parent[0].getChildren().remove(figure);
            }, () -> parent[0].getChildren().add(index[0], figure)));
        }
    }
}
