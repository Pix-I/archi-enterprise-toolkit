package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.EClass;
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
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.Stack;

/**
 * Applies technology stack templates (views of the patterns model with "template" =
 * technology-stack) to the elements of a view Generate is building, before it is added to
 * the model.
 * <p>
 * For each element and its template: the template's elements other than {source} are added
 * to the model ({source} in their names, documentation and property values replaced by the
 * element's name), or the model's element of that type and name is used; its relationships
 * are added between them, or the model's are used. On the view, the template is drawn as a
 * block below everything, laid out as on the template, and the element's figure moves to
 * where {source} is on it (inside its zone or node). An element without children that is
 * already on the view is not drawn again: its connections go to the figure there.
 * <p>
 * Model changes are edits, applied when the generation's command runs; the view is changed
 * directly (it isn't in the model yet). Connections of new relationships are hooked up by
 * edits too, since hooking a connection up connects its relationship.
 */
final class StackApply {

    private static final int MARGIN = 20;
    private static final int GAP = 80;
    private static final int ROW_WIDTH = 1400;

    private final IArchimateDiagramModel view;
    private final IArchimateModel model;
    final List<EditsCommand.Edit> edits = new ArrayList<>();
    final List<String> created = new ArrayList<>();
    final List<String> applied = new ArrayList<>();
    final List<String> notes = new ArrayList<>();

    /** Elements created here, by type and name. */
    private final Map<String, IArchimateElement> made = new HashMap<>();
    /** Relationships created here: "type/from id/to id". */
    private final Map<String, IArchimateRelationship> madeLinks = new HashMap<>();
    /** Where the next block goes, and the bottom of the current row of blocks. */
    private int x = -1;
    private int y;
    private int rowBottom;

    StackApply(IArchimateDiagramModel view, IArchimateModel model) {
        this.view = view;
        this.model = model;
    }

    /** The elements drawn on the view (each once, in drawing order) and the templates that fit each. */
    static Map<IArchimateElement, List<Stack>> fitting(IArchimateDiagramModel view, List<Stack> stacks) {
        Map<IArchimateElement, List<Stack>> result = new java.util.LinkedHashMap<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                    && !result.containsKey(figure.getArchimateElement())) {
                List<Stack> fit = stacks.stream().filter(s -> s.fits(figure.getArchimateElement())).toList();
                if(!fit.isEmpty()) {
                    result.put(figure.getArchimateElement(), fit);
                }
            }
        }
        return result;
    }

    /** The template with the most properties to match (the first of those on a tie). */
    static Stack mostSpecific(List<Stack> fitting) {
        Stack best = null;
        for(Stack stack : fitting) {
            if(best == null || stack.match().size() > best.match().size()) {
                best = stack;
            }
        }
        return best;
    }

    /** Applies the template to the element (drawn on the view). */
    void apply(IArchimateElement element, Stack stack, com.archimatetool.model.IDiagramModelContainer template) {
        PatternApply.APPLYING.set("the technology stack \"" + stack.name() + "\"");
        if(paste(element, null, template, true)) {
            applied.add(stack.name() + " on \"" + name(element) + "\"");
            stackNames.add(stack.name());
        }
    }

    /** The patterns applied (Generate's applyPatterns), as "pattern on source to target". */
    final List<String> patterns = new ArrayList<>();
    /** The names of the technology stacks and patterns applied, each once, in order. */
    final java.util.Set<String> stackNames = new java.util.LinkedHashSet<>();
    final java.util.Set<String> patternNames = new java.util.LinkedHashSet<>();

    /**
     * Applies the pattern to the relationship, both ends drawn on the view: its other elements
     * and relationships are drawn as a block below, linked to the ends' figures (which stay
     * where they are).
     */
    void applyPattern(IArchimateRelationship relationship, Patterns.Pattern pattern, com.archimatetool.model.IDiagramModelContainer template) {
        PatternApply.APPLYING.set("the pattern \"" + pattern.name() + "\"");
        if(relationship.getSource() instanceof IArchimateElement source && relationship.getTarget() instanceof IArchimateElement target
                && paste(source, target, template, false)) {
            // the pattern goes another way (no connection drawn straight between {source} and
            // {target}): the relationship's connection leaves the new view (not the model)
            boolean direct = directLink(template);
            int removed = direct ? 0 : removeConnections(relationship);
            patternNames.add(pattern.name());
            patterns.add(pattern.name() + " on \"" + name(source) + "\" to \"" + name(target) + "\""
                    + (removed > 0 ? " (its direct connection taken off the view)" : ""));
        }
    }

    /** Whether the template draws a connection straight between {source} and {target} (either way). */
    static boolean directLink(com.archimatetool.model.IDiagramModelContainer template) {
        for(var it = template.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelConnection c && c.getSource() instanceof IDiagramModelArchimateObject s
                    && c.getTarget() instanceof IDiagramModelArchimateObject t && s.getArchimateElement() != null && t.getArchimateElement() != null) {
                String a = name(s.getArchimateElement());
                String b = name(t.getArchimateElement());
                if(a.equals("{source}") && b.equals("{target}") || a.equals("{target}") && b.equals("{source}")) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Takes the relationship's connections off the view (and those drawn onto them); returns how many. */
    private int removeConnections(IArchimateRelationship relationship) {
        List<IDiagramModelConnection> found = new ArrayList<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof com.archimatetool.model.IDiagramModelArchimateConnection c && c.getArchimateRelationship() == relationship) {
                found.add(c);
            }
        }
        for(IDiagramModelConnection c : found) {
            drop(c);
        }
        return found.size();
    }

    /** The connections the patterns took off the view (some may be hooked up by a stack's edit when the command runs). */
    final List<IDiagramModelConnection> dropped = new ArrayList<>();

    private void drop(IDiagramModelConnection connection) {
        dropped.add(connection);
        for(IDiagramModelConnection on : new ArrayList<>(connection.getSourceConnections())) {
            drop(on);
        }
        for(IDiagramModelConnection on : new ArrayList<>(connection.getTargetConnections())) {
            drop(on);
        }
        connection.disconnect();
    }

    /**
     * Draws the template with {source} as the element (and {target} as target, for a pattern);
     * with move, {source}'s own figure moves into the template's place for it (a stack),
     * otherwise the ends' figures stay and are linked to. False when an end isn't drawn.
     */
    private boolean paste(IArchimateElement element, IArchimateElement target, com.archimatetool.model.IDiagramModelContainer template, boolean move) {
        IDiagramModelArchimateObject figure = figureOf(element);
        IDiagramModelArchimateObject targetOnView = target == null ? null : figureOf(target);
        if(figure == null || target != null && targetOnView == null) {
            return false;
        }
        PatternApply.Ends ends = new PatternApply.Ends(name(element), target == null ? "" : name(target), element, target);

        // the elements: {source} is the element ({target} the target), the others are found or added
        Map<IArchimateConcept, IArchimateConcept> concepts = new HashMap<>();
        IDiagramModelArchimateObject sourceFigure = null;
        IDiagramModelArchimateObject targetFigure = null;
        for(var it = template.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject object && object.getArchimateElement() != null) {
                IArchimateElement e = object.getArchimateElement();
                if(name(e).equals("{source}")) {
                    concepts.put(e, element);
                    sourceFigure = object;
                    if(target == null) { // a stack copies {source}'s properties; a pattern's only match
                        PatternApply.copyProperties(e, element, ends, edits);
                    }
                }
                else if(target != null && name(e).equals("{target}")) {
                    concepts.put(e, target);
                    targetFigure = object;
                }
                else if(!concepts.containsKey(e)) {
                    concepts.put(e, elementFor(e, ends));
                }
            }
        }

        // the relationships drawn on the template
        Set<IArchimateRelationship> fresh = new HashSet<>();
        for(var it = template.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateConnection connection && !concepts.containsKey(connection.getArchimateRelationship())
                    && connection.getSource() != template && connection.getTarget() != template) {
                IArchimateRelationship r = connection.getArchimateRelationship();
                IArchimateConcept from = concepts.get(r.getSource());
                IArchimateConcept to = concepts.get(r.getTarget());
                if(from == null || to == null) {
                    concepts.put(r, null);
                    continue;
                }
                IArchimateRelationship found = existing(r.eClass(), from, to);
                if(found == null) {
                    IArchimateRelationship add = (IArchimateRelationship)PatternApply.copyLook(r, ends);
                    IFolder folder = model.getDefaultFolderForObject(add);
                    edits.add(new EditsCommand.Edit(() -> {
                        folder.getElements().add(add);
                        add.connect(from, to);
                    }, () -> {
                        add.disconnect();
                        folder.getElements().remove(add);
                    }));
                    madeLinks.put(linkKey(r.eClass(), from, to), add);
                    fresh.add(add);
                    found = add;
                }
                concepts.put(r, found);
            }
        }

        // the view: the template as a block below everything, the element's figure where {source} is
        int[] box = PatternApply.box(template);
        int width = box[2] - box[0];
        int height = box[3] - box[1];
        if(x < 0) {
            int bottom = 0;
            for(IDiagramModelObject object : view.getChildren()) {
                IBounds b = object.getBounds();
                bottom = Math.max(bottom, b.getY() + (b.getHeight() > 0 ? b.getHeight() : 55));
            }
            x = MARGIN;
            y = bottom + GAP;
            rowBottom = y;
        }
        else if(x + width > ROW_WIDTH) {
            x = MARGIN;
            y = rowBottom + GAP;
        }
        int dx = x - box[0];
        int dy = y - box[1];
        x += width + GAP;
        rowBottom = Math.max(rowBottom, y + height);

        Map<IConnectable, IConnectable> objects = new HashMap<>();
        Map<IDiagramModelObject, IDiagramModelArchimateObject> ends2 = new HashMap<>();
        if(!move && sourceFigure != null) {
            ends2.put(sourceFigure, figure);
        }
        if(targetFigure != null) {
            ends2.put(targetFigure, targetOnView);
        }
        for(IDiagramModelObject child : template.getChildren()) {
            draw(child, view, dx, dy, concepts, objects, ends, move ? sourceFigure : null, figure, ends2);
        }
        for(var it = template.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelConnection connection && connection.getSource() != template && connection.getTarget() != template) {
                IConnectable from = objects.get(connection.getSource());
                IConnectable to = objects.get(connection.getTarget());
                if(from == null || to == null) {
                    continue;
                }
                IArchimateRelationship relationship = connection instanceof IDiagramModelArchimateConnection c
                        ? (IArchimateRelationship)concepts.get(c.getArchimateRelationship()) : null;
                if(connection instanceof IDiagramModelArchimateConnection && (relationship == null || drawn(relationship, from, to))) {
                    continue;
                }
                IDiagramModelConnection copy = (IDiagramModelConnection)PatternApply.copyLook(connection, ends);
                copy.getBendpoints().addAll(EcoreUtil.copyAll(connection.getBendpoints()));
                if(copy instanceof IDiagramModelArchimateConnection c) {
                    c.setArchimateRelationship(relationship);
                }
                if(relationship != null && fresh.contains(relationship)) {
                    edits.add(EditsCommand.connect(copy, from, to));
                }
                else {
                    copy.connect(from, to);
                }
            }
        }
        // the new view is not in the model yet: its figures are coloured straight away
        EditsCommand.Edit colour = TemplateViews.colourApplied(view, element, target);
        if(colour != null) {
            colour.apply().run();
        }
        return true;
    }

    /**
     * Draws a template object in the container; {source}'s is the element's own figure, moved
     * there (sourceFigure); an end in onView is its figure already on the view, left where it is.
     */
    private void draw(IDiagramModelObject object, IDiagramModelContainer container, int dx, int dy,
            Map<IArchimateConcept, IArchimateConcept> concepts, Map<IConnectable, IConnectable> objects, PatternApply.Ends ends,
            IDiagramModelArchimateObject sourceFigure, IDiagramModelArchimateObject figure,
            Map<IDiagramModelObject, IDiagramModelArchimateObject> onView) {
        IBounds b = object.getBounds();
        IDiagramModelObject there;
        if(onView.containsKey(object)) {
            objects.put(object, onView.get(object));
            return;
        }
        if(object == sourceFigure) {
            ((IDiagramModelContainer)figure.eContainer()).getChildren().remove(figure);
            IBounds own = figure.getBounds();
            figure.setBounds(b.getX() + dx, b.getY() + dy, own.getWidth(), own.getHeight());
            container.getChildren().add(figure);
            there = figure;
        }
        else if(object instanceof IDiagramModelArchimateObject archimate) {
            IArchimateElement element = (IArchimateElement)concepts.get(archimate.getArchimateElement());
            IDiagramModelArchimateObject already = archimate.getChildren().isEmpty() ? figureOf(element) : null;
            if(already != null) {
                there = already;
            }
            else {
                IDiagramModelArchimateObject copy = (IDiagramModelArchimateObject)PatternApply.copyLook(object, ends);
                copy.setArchimateElement(element);
                copy.setBounds(b.getX() + dx, b.getY() + dy, b.getWidth(), b.getHeight());
                container.getChildren().add(copy);
                there = copy;
            }
        }
        else if(object instanceof IDiagramModelGroup || object instanceof IDiagramModelNote) {
            IDiagramModelObject copy = (IDiagramModelObject)PatternApply.copyLook(object, ends);
            copy.setBounds(b.getX() + dx, b.getY() + dy, b.getWidth(), b.getHeight());
            container.getChildren().add(copy);
            there = copy;
        }
        else {
            return; // images and view references
        }
        objects.put(object, there);
        if(object instanceof IDiagramModelContainer inner && there instanceof IDiagramModelContainer innerThere && there != figure) {
            for(IDiagramModelObject child : inner.getChildren()) {
                draw(child, innerThere, 0, 0, concepts, objects, ends, sourceFigure, figure, onView);
            }
        }
    }

    /** The model's element of the template element's type and filled name, one created here, or a new one. */
    private IArchimateElement elementFor(IArchimateElement templateElement, PatternApply.Ends ends) {
        String filled = ends.fill(templateElement.getName());
        String key = templateElement.eClass().getName() + "/" + DuplicateNames.normalise(filled);
        IArchimateElement found = made.get(key);
        if(found != null) {
            return found;
        }
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement e && e.eClass() == templateElement.eClass()
                    && DuplicateNames.normalise(e.getName()).equals(DuplicateNames.normalise(filled))) {
                return e;
            }
        }
        IArchimateElement add = (IArchimateElement)PatternApply.copyLook(templateElement, ends);
        add.setName(filled);
        IFolder folder = model.getDefaultFolderForObject(add);
        edits.add(new EditsCommand.Edit(() -> folder.getElements().add(add), () -> folder.getElements().remove(add)));
        made.put(key, add);
        created.add(filled);
        return add;
    }

    /** A relationship of the type from one to the other: in the model, or created here. */
    private IArchimateRelationship existing(EClass type, IArchimateConcept from, IArchimateConcept to) {
        for(IArchimateRelationship r : from.getSourceRelationships()) {
            if(r.eClass() == type && r.getTarget() == to && r.eContainer() != null) {
                return r;
            }
        }
        return madeLinks.get(linkKey(type, from, to));
    }

    private static String linkKey(EClass type, IArchimateConcept from, IArchimateConcept to) {
        return type.getName() + "/" + System.identityHashCode(from) + "/" + System.identityHashCode(to);
    }

    private boolean drawn(IArchimateRelationship relationship, IConnectable from, IConnectable to) {
        for(IDiagramModelConnection c : from.getSourceConnections()) {
            if(c instanceof IDiagramModelArchimateConnection a && a.getArchimateRelationship() == relationship && c.getTarget() == to) {
                return true;
            }
        }
        return false;
    }

    private IDiagramModelArchimateObject figureOf(IArchimateElement element) {
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() == element) {
                return figure;
            }
        }
        return null;
    }

    private static String name(IArchimateConcept concept) {
        return concept.getName() == null ? "" : concept.getName().trim();
    }
}
