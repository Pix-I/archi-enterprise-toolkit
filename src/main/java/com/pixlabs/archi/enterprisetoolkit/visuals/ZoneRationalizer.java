package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.draw2d.geometry.Rectangle;
import org.eclipse.emf.ecore.EObject;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.ICommunicationNetwork;
import com.archimatetool.model.IConnectable;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.ViewGeometry;

/**
 * Rationalize networking zones: when a view draws the same networking zone (communication
 * network) more than once, keeps one figure of it and moves everything nested in the others
 * into it, laid out in rows under what it already holds; the kept zone grows to fit and the
 * figures beside or below it move out of its way. Connections to the other figures go to the
 * kept one (dropped when it already has the same one), and the other figures are removed.
 * <p>
 * Only the view changes: no element or relationship is added, changed or removed.
 */
public final class ZoneRationalizer {

    /** Space between figures, and around them inside the zone. */
    static final int GAP = 20;
    /** Room for the zone's name above what it holds. */
    static final int TOP = 30;

    /** What was done on the views (all zero when nothing was drawn twice). */
    public record Result(List<EditsCommand.Edit> edits, int zones, int removed, int moved, int reattached, int dropped) {
        public boolean changed() {
            return !edits.isEmpty();
        }
    }

    private ZoneRationalizer() {
    }

    /** The edits that rationalize the views, worked out without changing anything. */
    public static Result plan(List<IArchimateDiagramModel> views) {
        Planner planner = new Planner();
        for(IArchimateDiagramModel view : views) {
            planner.view(view);
        }
        return new Result(planner.edits, planner.zones, planner.removed, planner.moved, planner.reattached, planner.dropped);
    }

    private static final class Planner {
        final List<EditsCommand.Edit> edits = new ArrayList<>();
        int zones;
        int removed;
        int moved;
        int reattached;
        int dropped;

        void view(IArchimateDiagramModel view) {
            // the figures of each networking zone, in the order they are drawn
            Map<EObject, List<IDiagramModelArchimateObject>> byZone = new LinkedHashMap<>();
            for(var it = view.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() instanceof ICommunicationNetwork zone) {
                    byZone.computeIfAbsent(zone, z -> new ArrayList<>()).add(figure);
                }
            }
            for(List<IDiagramModelArchimateObject> figures : byZone.values()) {
                if(figures.size() > 1) {
                    zone(figures);
                }
            }
        }

        /** Keeps the outermost, top-left figure of the zone and folds the others into it. */
        void zone(List<IDiagramModelArchimateObject> figures) {
            IDiagramModelArchimateObject kept = figures.stream()
                    .min(Comparator.<IDiagramModelArchimateObject>comparingInt(Planner::depth)
                            .thenComparingInt(f -> ViewGeometry.absoluteBounds(f).y)
                            .thenComparingInt(f -> ViewGeometry.absoluteBounds(f).x))
                    .orElseThrow();
            Set<IDiagramModelArchimateObject> others = new HashSet<>(figures);
            others.remove(kept);
            zones++;

            // what the others hold (a duplicate nested in another one isn't moved: it goes too)
            List<IDiagramModelObject> incoming = new ArrayList<>();
            for(IDiagramModelArchimateObject figure : figures) {
                if(figure != kept) {
                    for(IDiagramModelObject child : figure.getChildren()) {
                        if(!others.contains(child)) {
                            incoming.add(child);
                        }
                    }
                }
            }

            // laid out in rows under what the kept zone already holds
            Rectangle zone = ViewGeometry.bounds(kept);
            int contentBottom = TOP - GAP;
            int contentRight = 0;
            for(IDiagramModelObject child : kept.getChildren()) {
                Rectangle b = ViewGeometry.bounds(child);
                contentBottom = Math.max(contentBottom, b.bottom());
                contentRight = Math.max(contentRight, b.right());
            }
            int widest = 0;
            int total = 0;
            for(IDiagramModelObject child : incoming) {
                widest = Math.max(widest, ViewGeometry.bounds(child).width);
                total += ViewGeometry.bounds(child).width + GAP;
            }
            int columns = (int)Math.ceil(Math.sqrt(incoming.size()));
            int rowLimit = Math.max(zone.width - GAP, Math.max(contentRight, GAP + Math.min(total, columns * (widest + GAP))));
            int x = GAP;
            int y = contentBottom + GAP;
            int rowHeight = 0;
            int right = contentRight;
            int bottom = contentBottom;
            for(IDiagramModelObject child : incoming) {
                Rectangle b = ViewGeometry.bounds(child);
                if(x > GAP && x + b.width > rowLimit) {
                    x = GAP;
                    y += rowHeight + GAP;
                    rowHeight = 0;
                }
                move(child, kept, x, y, b.width, b.height);
                moved++;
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

            // connections of the other figures go to the kept one
            Set<String> keptConnections = new HashSet<>();
            for(IDiagramModelConnection c : kept.getSourceConnections()) {
                keptConnections.add(key(c, kept, c.getTarget()));
            }
            for(IDiagramModelConnection c : kept.getTargetConnections()) {
                keptConnections.add(key(c, c.getSource(), kept));
            }
            Set<IDiagramModelConnection> seen = new HashSet<>();
            for(IDiagramModelArchimateObject figure : figures) {
                if(figure == kept) {
                    continue;
                }
                List<IDiagramModelConnection> connections = new ArrayList<>(figure.getSourceConnections());
                connections.addAll(figure.getTargetConnections());
                for(IDiagramModelConnection c : connections) {
                    if(!seen.add(c)) {
                        continue;
                    }
                    IConnectable source = others.contains(c.getSource()) ? kept : c.getSource();
                    IConnectable target = others.contains(c.getTarget()) ? kept : c.getTarget();
                    // one between two figures of the zone would loop on the kept one: dropped
                    if(source != target && keptConnections.add(key(c, source, target))) {
                        reconnect(c, source, target);
                        reattached++;
                    }
                    else {
                        disconnect(c);
                        dropped++;
                    }
                }
            }

            // the other figures go, the nested ones first
            List<IDiagramModelArchimateObject> gone = new ArrayList<>(others);
            gone.sort(Comparator.comparingInt(Planner::depth).reversed());
            for(IDiagramModelArchimateObject figure : gone) {
                remove(figure);
                removed++;
            }
        }

        /**
         * Moves the figures beside or below the grown zone (in the same container) by as much as
         * it grew: below it and across its new width down, to its right and across its new
         * height right.
         */
        void makeRoom(IDiagramModelObject kept, Set<? extends IDiagramModelObject> others, Rectangle old, int dx, int dy) {
            if(!(kept.eContainer() instanceof IDiagramModelContainer container)) {
                return;
            }
            for(IDiagramModelObject sibling : container.getChildren()) {
                if(sibling == kept || others.contains(sibling)) {
                    continue;
                }
                Rectangle b = ViewGeometry.bounds(sibling);
                if(dy > 0 && b.y >= old.bottom() && b.x < old.x + old.width + dx && b.right() > old.x) {
                    resize(sibling, b.x, b.y + dy, sibling.getBounds().getWidth(), sibling.getBounds().getHeight());
                }
                else if(dx > 0 && b.x >= old.right() && b.y < old.y + old.height + dy && b.bottom() > old.y) {
                    resize(sibling, b.x + dx, b.y, sibling.getBounds().getWidth(), sibling.getBounds().getHeight());
                }
            }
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

        void resize(IDiagramModelObject figure, int x, int y, int width, int height) {
            IBounds[] old = new IBounds[1];
            edits.add(new EditsCommand.Edit(() -> {
                old[0] = figure.getBounds().getCopy();
                figure.setBounds(x, y, width, height);
            }, () -> figure.setBounds(old[0])));
        }

        void reconnect(IDiagramModelConnection c, IConnectable source, IConnectable target) {
            IConnectable[] old = new IConnectable[2];
            edits.add(new EditsCommand.Edit(() -> {
                old[0] = c.getSource();
                old[1] = c.getTarget();
                c.connect(source, target);
            }, () -> c.connect(old[0], old[1])));
        }

        /** Takes the connection off the view; it keeps its ends, so undo hooks it back on them. */
        void disconnect(IDiagramModelConnection c) {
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
