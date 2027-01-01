package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IConnectable;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IDiagramModelReference;
import com.archimatetool.model.IIdentifier;
import com.archimatetool.model.util.UUIDFactory;
import com.pixlabs.archi.enterprisetoolkit.visuals.StatusNotes;

/**
 * Combine diagrams of the same type: one new view with what is on several views. The views are
 * copied side by side, then the figures of one element are made one: those in the same figure
 * (or directly on the view), and those directly on the view when the element is also nested in
 * another figure. An element nested in different figures is kept in each. The views combined and
 * the model's elements and relationships are not changed.
 */
final class CombineViews {

    /** Between the copies of two views, and between what is put together in one figure. */
    private static final int GAP = 40;
    private static final int MARGIN = 10;

    private final IArchimateDiagramModel view;

    private CombineViews(IArchimateDiagramModel view) {
        this.view = view;
    }

    /** The views of the model by diagram type (as written on the first one), for the types with several views, in the model tree's order. */
    static Map<String, List<IArchimateDiagramModel>> byType(IArchimateModel model) {
        Map<String, String> names = new HashMap<>();
        Map<String, List<IArchimateDiagramModel>> byType = new LinkedHashMap<>();
        for(var diagram : model.getDiagramModels()) {
            String type = diagram instanceof IArchimateDiagramModel v ? DiagramTypes.typeOf(v) : null;
            if(type != null) {
                byType.computeIfAbsent(names.computeIfAbsent(DuplicateNames.normalise(type), k -> type), k -> new ArrayList<>())
                        .add((IArchimateDiagramModel)diagram);
            }
        }
        byType.values().removeIf(views -> views.size() < 2);
        return byType;
    }

    /** The new view (not in the model yet), with the diagram type and what is on the views. */
    static IArchimateDiagramModel build(String name, String diagramType, List<IArchimateDiagramModel> views) {
        IArchimateDiagramModel view = IArchimateFactory.eINSTANCE.createArchimateDiagramModel();
        view.setName(name);
        view.getProperties().add(IArchimateFactory.eINSTANCE.createProperty(DiagramTypes.PROPERTY, diagramType));
        view.setConnectionRouterType(views.get(0).getConnectionRouterType());
        if(views.stream().map(IArchimateDiagramModel::getViewpoint).distinct().count() == 1) {
            view.setViewpoint(views.get(0).getViewpoint()); // another one could grey out elements of the other views
        }
        CombineViews combine = new CombineViews(view);
        int right = 0;
        for(IArchimateDiagramModel source : views) {
            right = combine.copy(source, right);
        }
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IIdentifier identifier) {
                UUIDFactory.generateNewID(identifier);
            }
        }
        combine.mergeChildren(view);
        combine.nest();
        combine.dropRepeatedConnections();
        return view;
    }

    /** Copies the view's figures and connections to the right of what is there; returns the new right side. */
    private int copy(IArchimateDiagramModel source, int left) {
        EcoreUtil.Copier copier = new EcoreUtil.Copier();
        Collection<EObject> copies = copier.copyAll(source.getChildren());
        copier.copyReferences();
        int from = source.getChildren().stream().mapToInt(o -> o.getBounds().getX()).min().orElse(0);
        int right = left;
        for(EObject copy : copies) {
            IDiagramModelObject figure = (IDiagramModelObject)copy;
            IBounds b = figure.getBounds();
            figure.setBounds(b.getX() - from + left, b.getY(), b.getWidth(), b.getHeight());
            right = Math.max(right, b.getX() - from + left + width(figure) + GAP);
            view.getChildren().add(figure);
        }
        return right;
    }

    // ---------------------------------------------------------------- figures

    /** What makes two figures in the same place the same one, or null when it is always kept. */
    private static Object key(IDiagramModelObject figure) {
        if(figure instanceof IDiagramModelArchimateObject object) {
            return object.getArchimateElement();
        }
        if(figure instanceof IDiagramModelGroup group) {
            String name = DuplicateNames.normalise(group.getName());
            return name.isEmpty() || name.equals("group") ? null : List.of("group", name); // "Group": not named by anyone
        }
        if(figure instanceof IDiagramModelReference reference) {
            return reference.getReferencedModel();
        }
        if(figure instanceof IDiagramModelNote note) {
            if(StatusNotes.isStatusNote(note)) {
                return "status";
            }
            return note.getContent() == null || note.getContent().isBlank() ? null : List.of("note", note.getContent().strip());
        }
        return null;
    }

    /** Makes one of the figures of the same thing in the container, then in each figure left. */
    private void mergeChildren(IDiagramModelContainer container) {
        Map<Object, IDiagramModelObject> kept = new HashMap<>();
        for(IDiagramModelObject child : List.copyOf(container.getChildren())) {
            Object key = key(child);
            IDiagramModelObject same = key == null ? null : kept.putIfAbsent(key, child);
            if(same != null) {
                fold(child, same);
            }
        }
        for(IDiagramModelObject child : List.copyOf(container.getChildren())) {
            if(child instanceof IDiagramModelContainer inner) {
                mergeChildren(inner);
            }
        }
    }

    /** An element directly on the view that is also nested in a figure: only the nested one is kept. */
    private void nest() {
        boolean changed = true;
        while(changed) {
            changed = false;
            for(IDiagramModelObject child : List.copyOf(view.getChildren())) {
                if(child instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
                    IDiagramModelArchimateObject nested = nested(figure);
                    if(nested != null) {
                        fold(figure, nested);
                        mergeChildren(nested);
                        changed = true;
                    }
                }
            }
        }
    }

    /** The first figure of the same element nested in another figure than this one, or null. */
    private IDiagramModelArchimateObject nested(IDiagramModelArchimateObject figure) {
        IArchimateElement element = figure.getArchimateElement();
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject other && other != figure && other.getArchimateElement() == element
                    && other.eContainer() != view && !EcoreUtil.isAncestor(figure, other)) {
                return other;
            }
        }
        return null;
    }

    /** Takes the figure off the view: what it holds and its connections go to the kept one. */
    private void fold(IDiagramModelObject figure, IDiagramModelObject kept) {
        if(figure instanceof IDiagramModelContainer from && kept instanceof IDiagramModelContainer to) {
            List<IDiagramModelObject> children = List.copyOf(from.getChildren());
            List<IDiagramModelObject> there = to.getChildren().stream().filter(c -> !StatusNotes.isStatusNote(c)).toList();
            int top = children.stream().filter(c -> !StatusNotes.isStatusNote(c)).mapToInt(c -> c.getBounds().getY()).min().orElse(0);
            int down = there.isEmpty() ? 0 : there.stream().mapToInt(c -> c.getBounds().getY() + height(c)).max().orElse(0) + MARGIN - top;
            int right = 0;
            int bottom = 0;
            for(IDiagramModelObject child : children) {
                from.getChildren().remove(child);
                IBounds b = child.getBounds();
                if(!StatusNotes.isStatusNote(child)) {
                    child.setBounds(b.getX(), b.getY() + down, b.getWidth(), b.getHeight());
                }
                to.getChildren().add(child);
                right = Math.max(right, b.getX() + width(child) + MARGIN);
                bottom = Math.max(bottom, child.getBounds().getY() + height(child) + MARGIN);
            }
            if(!children.isEmpty()) {
                grow(kept, right, bottom);
            }
        }
        attach(figure, kept);
        ((IDiagramModelContainer)figure.eContainer()).getChildren().remove(figure);
    }

    /** Makes the figure, and those it is in, large enough. */
    private static void grow(IDiagramModelObject figure, int width, int height) {
        for(IDiagramModelObject at = figure; at != null;) {
            IBounds b = at.getBounds();
            int w = Math.max(width(at), width);
            int h = Math.max(height(at), height);
            if(w == width(at) && h == height(at)) {
                return;
            }
            at.setBounds(b.getX(), b.getY(), w, h);
            width = b.getX() + w + MARGIN;
            height = b.getY() + h + MARGIN;
            at = at.eContainer() instanceof IDiagramModelObject outer ? outer : null;
        }
    }

    /** A figure of Archi's default size has -1. */
    private static int width(IDiagramModelObject figure) {
        return figure.getBounds().getWidth() > 0 ? figure.getBounds().getWidth() : 120;
    }

    private static int height(IDiagramModelObject figure) {
        return figure.getBounds().getHeight() > 0 ? figure.getBounds().getHeight() : 55;
    }

    // ---------------------------------------------------------------- connections

    /** The connections to and from one end go to the other; their bends, made for the old place, are removed. */
    private static void attach(IConnectable old, IConnectable kept) {
        for(IDiagramModelConnection connection : List.copyOf(old.getSourceConnections())) {
            connection.getBendpoints().clear();
            connection.connect(kept, connection.getTarget());
        }
        for(IDiagramModelConnection connection : List.copyOf(old.getTargetConnections())) {
            connection.getBendpoints().clear();
            connection.connect(connection.getSource(), kept);
        }
    }

    /** One connection of a relationship (or plain line of a name) between the same two ends; no plain line from a figure to itself. */
    private void dropRepeatedConnections() {
        boolean changed = true;
        while(changed) { // taking one off can make those attached to it the same as others
            changed = false;
            Map<List<Object>, IDiagramModelConnection> kept = new HashMap<>();
            List<IDiagramModelConnection> all = new ArrayList<>();
            for(var it = view.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelConnection connection) {
                    all.add(connection);
                }
            }
            for(IDiagramModelConnection connection : all) {
                boolean plain = !(connection instanceof IDiagramModelArchimateConnection);
                Object what = connection instanceof IDiagramModelArchimateConnection c ? c.getArchimateRelationship()
                        : Objects.toString(connection.getName(), "") + "/" + connection.getType();
                if(what == null || connection.getSource() == null || connection.getTarget() == null) {
                    continue;
                }
                if(plain && connection.getSource() == connection.getTarget()) {
                    ImportIntoModel.removeConnection(connection);
                    changed = true;
                    break;
                }
                IDiagramModelConnection same = kept.putIfAbsent(List.of(what, connection.getSource(), connection.getTarget()), connection);
                if(same != null) {
                    attach(connection, same);
                    ImportIntoModel.removeConnection(connection);
                    changed = true;
                    break;
                }
            }
        }
    }
}
