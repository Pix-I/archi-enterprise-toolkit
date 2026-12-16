package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.util.EcoreUtil;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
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
 * Pastes a pattern or technology stack (its view, or its grouping's content) onto an open
 * view, as it is drawn on the template, below what the view holds (Patterns... and
 * Technology stacks... windows, Import):
 * <ul>
 * <li>{source} and {target} ({target1}, {target2}... for several targets) are the elements chosen for them: one of the model's elements
 * of their type, or a new one with the typed name; their template properties are copied
 * onto it (added, or the value replaced when it differs);</li>
 * <li>the other elements are the model's element of the same type and (filled) name, or a
 * new one; placeholders ({source}, {source.cleanName}, {source.auid}...) are filled;</li>
 * <li>each relationship drawn is the model's one of that type between the two elements, or
 * a new one.</li>
 * </ul>
 * Every change, view included, is one undo step.
 */
final class TemplatePaste {

    private static final int GAP = 60;
    private static final IArchimateFactory F = IArchimateFactory.eINSTANCE;

    /** What to paste: the command, and the names of the elements it creates. */
    record Planned(EditsCommand command, List<String> created) {
    }

    private final IArchimateDiagramModel view;
    private final IArchimateModel model;
    private final PatternApply.Ends ends;
    private final List<EditsCommand.Edit> edits = new ArrayList<>();
    private final List<EditsCommand.Edit> viewEdits = new ArrayList<>();
    private final List<String> created = new ArrayList<>();
    private final Map<String, IArchimateElement> elements = new HashMap<>();
    private final Map<List<Object>, IArchimateRelationship> createdLinks = new HashMap<>();
    private final Map<IArchimateElement, IArchimateElement> mapped = new HashMap<>();
    private final IArchimateElement source;
    /** The targets by key (target, or target1, target2...); empty for a technology stack. */
    private final Map<String, IArchimateElement> targets;
    /** Import template as is: nothing filled, {source} and {target} drawn as new copies. */
    private final boolean asIs;

    private TemplatePaste(IArchimateDiagramModel view, IArchimateElement source, Map<String, IArchimateElement> targets, boolean asIs) {
        this.view = view;
        this.model = view.getArchimateModel();
        this.source = source;
        this.targets = targets;
        this.asIs = asIs;
        IArchimateElement target = targets.get("target");
        // as is, every placeholder is unknown, so left as written
        this.ends = asIs ? new PatternApply.Ends(null, null, null, null)
                : target == null && !targets.isEmpty() ? PatternApply.Ends.of(source, targets)
                : new PatternApply.Ends(name(source), target == null ? "" : name(target), source, target);
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement element) {
                elements.putIfAbsent(key(element.eClass(), element.getName()), element);
            }
        }
    }

    /**
     * The end chosen for {source} or {target}: the model's element of the type with that name
     * (case and extra spaces ignored), or a new one, added when the command runs.
     */
    static IArchimateElement end(IArchimateModel model, EClass type, String name) {
        String wanted = DuplicateNames.normalise(name);
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement element && element.eClass() == type
                    && DuplicateNames.normalise(element.getName()).equals(wanted)) {
                return element;
            }
        }
        IArchimateElement element = (IArchimateElement)F.create(type);
        element.setName(name.strip());
        return element; // not in the model yet: added by plan
    }

    /** Pastes the template (root: its view or grouping) onto the view; target is null for a technology stack. */
    static Planned plan(IDiagramModelContainer root, IArchimateDiagramModel view, IArchimateElement source, IArchimateElement target) {
        return plan(root, view, source, target == null ? Map.of() : Map.of("target", target));
    }

    /** As above, with the targets by key (target, or target1, target2...); empty for a technology stack. */
    static Planned plan(IDiagramModelContainer root, IArchimateDiagramModel view, IArchimateElement source, Map<String, IArchimateElement> targets) {
        TemplatePaste paste = new TemplatePaste(view, source, targets, false);
        PatternApply.APPLYING.set((targets.isEmpty() ? "the technology stack \"" : "the pattern \"")
                + (root instanceof com.archimatetool.model.INameable n ? n.getName() : "") + "\"");
        paste.addEnd(source);
        for(IArchimateElement target : new java.util.LinkedHashSet<>(targets.values())) {
            if(target != source) {
                paste.addEnd(target);
            }
        }
        paste.copy(root);
        List<EditsCommand.Edit> all = new ArrayList<>(paste.edits);
        all.addAll(paste.viewEdits);
        EditsCommand.Edit colour = TemplateViews.colourApplied(view, source, targets.values());
        if(colour != null) {
            all.add(colour);
        }
        return new Planned(new EditsCommand("Import template", all), List.copyOf(paste.created));
    }

    /**
     * Import template (technology stacks): the template pasted as drawn, below what the view
     * holds, with nothing filled: {source}, {target} and the elements whose name holds a
     * placeholder are new copies named as in the template; the other elements are the model's
     * element of the same type and name, or a new one.
     */
    static Planned planAsIs(IDiagramModelContainer root, IArchimateDiagramModel view) {
        TemplatePaste paste = new TemplatePaste(view, null, Map.of(), true);
        paste.copy(root);
        List<EditsCommand.Edit> all = new ArrayList<>(paste.edits);
        all.addAll(paste.viewEdits);
        return new Planned(new EditsCommand("Import template", all), List.copyOf(paste.created));
    }

    /**
     * Import source element: a new element (with its properties set) added to the model and drawn on
     * the view, below what it holds. Returns the command and the figure drawn.
     */
    record NewElement(EditsCommand command, IDiagramModelArchimateObject figure) {
    }

    static NewElement newElement(IArchimateDiagramModel view, IArchimateElement element) {
        IArchimateModel model = view.getArchimateModel();
        int bottom = 0;
        for(IDiagramModelObject child : view.getChildren()) {
            IBounds b = child.getBounds();
            bottom = Math.max(bottom, b.getY() + Math.max(b.getHeight(), PatternApply.HEIGHT));
        }
        IDiagramModelArchimateObject figure = F.createDiagramModelArchimateObject();
        figure.setArchimateElement(element);
        figure.setBounds(40, view.getChildren().isEmpty() ? 40 : bottom + GAP, 120, 55);
        IFolder folder = model.getDefaultFolderForObject(element);
        List<EditsCommand.Edit> edits = List.of(
                new EditsCommand.Edit(() -> folder.getElements().add(element), () -> folder.getElements().remove(element)),
                new EditsCommand.Edit(() -> view.getChildren().add(figure), () -> view.getChildren().remove(figure)));
        return new NewElement(new EditsCommand("Import " + element.getName(), edits), figure);
    }

    private void addEnd(IArchimateElement end) {
        if(end.eContainer() == null) {
            IFolder folder = model.getDefaultFolderForObject(end);
            edits.add(new EditsCommand.Edit(() -> folder.getElements().add(end), () -> folder.getElements().remove(end)));
            elements.put(key(end.eClass(), end.getName()), end);
            created.add(end.getName());
        }
    }

    private void copy(IDiagramModelContainer root) {
        int[] box = PatternApply.box(root);
        int bottom = 0;
        for(IDiagramModelObject child : view.getChildren()) {
            IBounds b = child.getBounds();
            bottom = Math.max(bottom, b.getY() + Math.max(b.getHeight(), PatternApply.HEIGHT));
        }
        int dx = 40 - box[0];
        int dy = (view.getChildren().isEmpty() ? 40 : bottom + GAP) - box[1];

        Map<IConnectable, IConnectable> objects = new HashMap<>();
        List<IDiagramModelObject> top = new ArrayList<>();
        for(IDiagramModelObject child : root.getChildren()) {
            IDiagramModelObject drawn = draw(child, objects);
            if(drawn != null) {
                IBounds b = child.getBounds();
                drawn.setBounds(b.getX() + dx, b.getY() + dy, b.getWidth(), b.getHeight());
                top.add(drawn);
            }
        }
        viewEdits.add(new EditsCommand.Edit(() -> view.getChildren().addAll(top), () -> view.getChildren().removeAll(top)));

        for(var it = root.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelConnection connection) {
                IConnectable from = objects.get(connection.getSource());
                IConnectable to = objects.get(connection.getTarget());
                if(from == null || to == null) {
                    continue; // reaching outside the template (e.g. its grouping)
                }
                IDiagramModelConnection copy = (IDiagramModelConnection)PatternApply.copyLook(connection, ends);
                copy.getBendpoints().addAll(EcoreUtil.copyAll(connection.getBendpoints()));
                if(connection instanceof IDiagramModelArchimateConnection a && copy instanceof IDiagramModelArchimateConnection c) {
                    IArchimateConcept s = ((IDiagramModelArchimateObject)from).getArchimateElement();
                    IArchimateConcept t = ((IDiagramModelArchimateObject)to).getArchimateElement();
                    IArchimateRelationship relationship = existing(a.getArchimateRelationship(), s, t);
                    if(relationship == null) {
                        relationship = add(a.getArchimateRelationship(), s, t);
                    }
                    else if(!targets.isEmpty() && s == source && targets.containsValue(t)) {
                        // the pattern's connection between {source} and {target}: its properties go on the real one
                        PatternApply.copyProperties(a.getArchimateRelationship(), relationship, ends, edits);
                    }
                    c.setArchimateRelationship(relationship);
                }
                viewEdits.add(EditsCommand.connect(copy, from, to));
            }
        }
    }

    /** A copy of the template figure (and what it holds), or null for images and view references. */
    private IDiagramModelObject draw(IDiagramModelObject object, Map<IConnectable, IConnectable> objects) {
        IDiagramModelObject copy;
        if(object instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
            IDiagramModelArchimateObject f = (IDiagramModelArchimateObject)PatternApply.copyLook(object, ends);
            f.setArchimateElement(element(figure.getArchimateElement()));
            copy = f;
        }
        else if(object instanceof IDiagramModelGroup || object instanceof IDiagramModelNote) {
            copy = (IDiagramModelObject)PatternApply.copyLook(object, ends);
        }
        else {
            return null;
        }
        IBounds b = object.getBounds();
        copy.setBounds(b.getX(), b.getY(), b.getWidth(), b.getHeight());
        objects.put(object, copy);
        if(object instanceof IDiagramModelContainer inner && copy instanceof IDiagramModelContainer innerCopy) {
            for(IDiagramModelObject child : inner.getChildren()) {
                IDiagramModelObject drawn = draw(child, objects);
                if(drawn != null) {
                    innerCopy.getChildren().add(drawn);
                }
            }
        }
        return copy;
    }

    /** The element a template element stands for: an end, or the model's element of its type and filled name, or a new one. */
    private IArchimateElement element(IArchimateElement templateElement) {
        IArchimateElement done = mapped.get(templateElement);
        if(done != null) {
            return done;
        }
        String name = templateElement.getName() == null ? "" : templateElement.getName().strip();
        IArchimateElement result;
        if(asIs && name.contains("{")) {
            result = (IArchimateElement)PatternApply.copyLook(templateElement, ends);
            IArchimateElement add = result;
            IFolder folder = model.getDefaultFolderForObject(add);
            edits.add(new EditsCommand.Edit(() -> folder.getElements().add(add), () -> folder.getElements().remove(add)));
            created.add(add.getName());
        }
        else if(TemplateViews.endKey(name) != null && ("source".equals(TemplateViews.endKey(name)) || targets.containsKey(TemplateViews.endKey(name)))) {
            String end = TemplateViews.endKey(name);
            result = end.equals("source") ? source : targets.get(end);
            if(targets.isEmpty() && end.equals("source")) {
                // a technology stack copies {source}'s properties; a pattern's only say which ends it fits
                PatternApply.copyProperties(templateElement, result, ends, edits);
            }
        }
        else {
            String filled = ends.fill(templateElement.getName());
            result = elements.get(key(templateElement.eClass(), filled));
            if(result == null) {
                IArchimateElement add = (IArchimateElement)PatternApply.copyLook(templateElement, ends);
                IFolder folder = model.getDefaultFolderForObject(add);
                edits.add(new EditsCommand.Edit(() -> folder.getElements().add(add), () -> folder.getElements().remove(add)));
                elements.put(key(add.eClass(), add.getName()), add);
                created.add(add.getName());
                result = add;
            }
        }
        mapped.put(templateElement, result);
        return result;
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
        IArchimateRelationship add = (IArchimateRelationship)PatternApply.copyLook(templateRelationship, ends);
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

    private static String key(EClass type, String name) {
        return type.getName() + "/" + DuplicateNames.normalise(name);
    }

    private static String name(IArchimateElement element) {
        return element == null || element.getName() == null ? "" : element.getName().strip();
    }
}
