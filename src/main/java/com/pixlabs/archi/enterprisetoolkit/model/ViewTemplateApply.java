package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.util.EcoreUtil;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IConnectable;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Copies a view template (a view of the patterns model with "template" = view) onto a view
 * Generate built, before the view is added to the model: the template's figures (elements,
 * groups, notes) and connections are drawn at their places on the template, and what the
 * view already holds moves down below them.
 * <ul>
 * <li>Each element on the template is the model's element of the same type and name, or
 * a new one (created when the command runs).</li>
 * <li>An element the view already shows, drawn on the template with nothing inside it, is
 * not drawn again: the template's connections go to the figure already there.</li>
 * <li>Each relationship drawn on the template is the model's one of that type between the
 * two elements, or a new one.</li>
 * <li>Images and view references are left out.</li>
 * </ul>
 * The view is changed directly (it isn't in the model yet); the model changes are returned
 * as edits, run with the rest of Generate's step.
 */
final class ViewTemplateApply {

    private static final int GAP = 60;
    private static final PatternApply.Ends KEEP = new PatternApply.Ends("{source}", "{target}");

    private final IArchimateDiagramModel view;
    private final IArchimateModel model;
    private final List<EditsCommand.Edit> edits = new ArrayList<>();
    private final Map<String, IArchimateElement> elements = new HashMap<>();
    private final Map<List<Object>, IArchimateRelationship> createdLinks = new HashMap<>();
    private final Map<IArchimateConcept, IDiagramModelArchimateObject> onView = new HashMap<>();

    private ViewTemplateApply(IArchimateDiagramModel view, IArchimateModel model) {
        this.view = view;
        this.model = model;
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement element) {
                elements.putIfAbsent(key(element), element);
            }
        }
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
                onView.putIfAbsent(figure.getArchimateElement(), figure);
            }
        }
    }

    /** Copies the template onto the view; returns the model edits it needs. */
    static List<EditsCommand.Edit> frame(IArchimateDiagramModel view, IArchimateDiagramModel template, IArchimateModel model) {
        if(template.getChildren().isEmpty()) {
            return List.of();
        }
        ViewTemplateApply apply = new ViewTemplateApply(view, model);
        apply.copy(template);
        return apply.edits;
    }

    private void copy(IArchimateDiagramModel template) {
        // what the view holds moves below the template's figures
        int[] box = PatternApply.box(template);
        int top = Integer.MAX_VALUE;
        for(IDiagramModelObject child : view.getChildren()) {
            top = Math.min(top, child.getBounds().getY());
        }
        if(top != Integer.MAX_VALUE) {
            int shift = box[3] + GAP - top;
            if(shift > 0) {
                for(IDiagramModelObject child : view.getChildren()) {
                    IBounds b = child.getBounds();
                    child.setBounds(b.getX(), b.getY() + shift, b.getWidth(), b.getHeight());
                }
            }
        }
        Map<IConnectable, IConnectable> objects = new HashMap<>();
        List<IDiagramModelObject> drawn = new ArrayList<>();
        for(IDiagramModelObject child : template.getChildren()) {
            draw(child, view, objects, drawn);
        }
        // put the template's figures first, under what the view holds
        view.getChildren().removeAll(drawn);
        view.getChildren().addAll(0, drawn);

        for(var it = template.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelConnection connection) {
                IConnectable from = objects.get(connection.getSource());
                IConnectable to = objects.get(connection.getTarget());
                if(from == null || to == null) {
                    continue;
                }
                IArchimateRelationship relationship = null;
                boolean fresh = false;
                if(connection instanceof IDiagramModelArchimateConnection a) {
                    IArchimateRelationship r = a.getArchimateRelationship();
                    IArchimateConcept source = ((IDiagramModelArchimateObject)from).getArchimateElement();
                    IArchimateConcept target = ((IDiagramModelArchimateObject)to).getArchimateElement();
                    relationship = existing(r, source, target);
                    if(relationship == null) {
                        relationship = add(r, source, target);
                        fresh = true;
                    }
                    IArchimateRelationship there = relationship;
                    if(from.getSourceConnections().stream().anyMatch(c -> c instanceof IDiagramModelArchimateConnection d
                            && d.getArchimateRelationship() == there && c.getTarget() == to)) {
                        continue;
                    }
                }
                IDiagramModelConnection copy = (IDiagramModelConnection)PatternApply.copyLook(connection, KEEP);
                copy.getBendpoints().addAll(EcoreUtil.copyAll(connection.getBendpoints()));
                if(copy instanceof IDiagramModelArchimateConnection c) {
                    c.setArchimateRelationship(relationship);
                }
                if(fresh) {
                    // hooking it up connects the relationship: only when the command runs
                    edits.add(EditsCommand.connect(copy, from, to));
                }
                else {
                    copy.connect(from, to);
                }
            }
        }
    }

    private void draw(IDiagramModelObject object, IDiagramModelContainer container, Map<IConnectable, IConnectable> objects,
            List<IDiagramModelObject> drawn) {
        IDiagramModelObject there;
        boolean copied = true;
        if(object instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
            IArchimateElement element = element(figure.getArchimateElement());
            IDiagramModelArchimateObject already = figure.getChildren().isEmpty() ? onView.get(element) : null;
            if(already != null) {
                there = already;
                copied = false;
            }
            else {
                IDiagramModelArchimateObject copy = (IDiagramModelArchimateObject)PatternApply.copyLook(object, KEEP);
                copy.setArchimateElement(element);
                there = place(copy, object, container, drawn);
                onView.putIfAbsent(element, copy);
            }
        }
        else if(object instanceof IDiagramModelGroup || object instanceof IDiagramModelNote) {
            there = place((IDiagramModelObject)PatternApply.copyLook(object, KEEP), object, container, drawn);
        }
        else {
            return; // images and view references
        }
        objects.put(object, there);
        if(copied && object instanceof IDiagramModelContainer inner && there instanceof IDiagramModelContainer innerThere) {
            for(IDiagramModelObject child : inner.getChildren()) {
                draw(child, innerThere, objects, drawn);
            }
        }
    }

    private IDiagramModelObject place(IDiagramModelObject copy, IDiagramModelObject object, IDiagramModelContainer container,
            List<IDiagramModelObject> drawn) {
        IBounds b = object.getBounds();
        copy.setBounds(b.getX(), b.getY(), b.getWidth(), b.getHeight());
        container.getChildren().add(copy);
        if(container == view) {
            drawn.add(copy);
        }
        return copy;
    }

    /** The model's element of the template element's type and name, or a new one. */
    private IArchimateElement element(IArchimateElement templateElement) {
        IArchimateElement found = elements.get(key(templateElement));
        if(found != null) {
            return found;
        }
        IArchimateElement add = (IArchimateElement)PatternApply.copyLook(templateElement, KEEP);
        IFolder folder = model.getDefaultFolderForObject(add);
        edits.add(new EditsCommand.Edit(() -> folder.getElements().add(add), () -> folder.getElements().remove(add)));
        elements.put(key(add), add);
        return add;
    }

    private IArchimateRelationship existing(IArchimateRelationship templateRelationship, IArchimateConcept from, IArchimateConcept to) {
        for(IArchimateRelationship r : from.getSourceRelationships()) {
            if(r.eClass() == templateRelationship.eClass() && r.getTarget() == to && r.eContainer() != null) {
                return r;
            }
        }
        return createdLinks.get(List.of(templateRelationship.eClass(), from, to));
    }

    private IArchimateRelationship add(IArchimateRelationship templateRelationship, IArchimateConcept from, IArchimateConcept to) {
        IArchimateRelationship add = (IArchimateRelationship)PatternApply.copyLook(templateRelationship, KEEP);
        IFolder folder = model.getDefaultFolderForObject(add);
        edits.add(new EditsCommand.Edit(() -> {
            folder.getElements().add(add);
            add.connect(from, to);
        }, () -> {
            add.disconnect();
            folder.getElements().remove(add);
        }));
        createdLinks.put(List.of(templateRelationship.eClass(), from, to), add);
        return add;
    }

    private static String key(IArchimateElement element) {
        return element.eClass().getName() + "/" + DuplicateNames.normalise(element.getName());
    }
}
