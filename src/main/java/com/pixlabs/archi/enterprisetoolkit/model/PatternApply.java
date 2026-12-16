package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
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
import com.archimatetool.model.IDocumentable;
import com.archimatetool.model.IFeatures;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IIdentifier;
import com.archimatetool.model.INameable;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;
import com.archimatetool.model.ITextContent;
import com.archimatetool.model.util.UUIDFactory;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.Pattern;

/**
 * Archi Toolbox > Apply pattern > (pattern), on relationships: draws the pattern for each
 * relationship on the view "technological view" (created when the model has none).
 * <ul>
 * <li>{source} and {target} on the pattern view are the relationship's two ends. Their
 * types must be the ones on the pattern view.</li>
 * <li>Each other element drawn on the pattern view is added to the model, with {source}
 * and {target} in its name, documentation and property values replaced by the ends'
 * names. An element of the same type and name that is already in the model is used
 * instead (so an element with a fixed name, e.g. "WAF", is shared).</li>
 * <li>Each relationship drawn on the pattern view is added between the matching elements,
 * unless the model already has one of that type between them.</li>
 * <li>Groups and notes on the pattern view are drawn too. Images and view references are left out.</li>
 * </ul>
 * The new objects are drawn below what is already on the view, laid out as on the
 * pattern view. An element already on the view is not drawn again. The relationship the
 * pattern is applied to stays as it is, except that when the pattern draws a connection
 * between {source} and {target}, its properties are copied onto the real relationship it
 * stands for (added or replaced, as for elements).
 */
public final class PatternApply {

    /** The view the patterns are drawn on (case ignored when looking for it). */
    public static final String VIEW_NAME = "technological view";

    private static final IArchimateFactory F = IArchimateFactory.eINSTANCE;
    private static final int MARGIN = 20;
    private static final int GAP = 40;
    /** Archi's default size, for an object drawn with no size set (-1). */
    private static final int WIDTH = 120;
    static final int HEIGHT = 55;

    /** What applying the pattern does, as one undoable step. */
    public record Planned(EditsCommand command, IArchimateDiagramModel view, List<String> done, List<String> skipped) {
    }

    private final Pattern pattern;
    /** What the pattern is made of: its view, or its grouping's figure. */
    private final IDiagramModelContainer patternView;
    private final IArchimateModel model;
    private final List<EditsCommand.Edit> edits = new ArrayList<>();
    private final List<String> done = new ArrayList<>();
    private final List<String> skipped = new ArrayList<>();

    /** Elements of the model, and those added by this plan: by type and name. */
    private final Map<String, IArchimateElement> elements = new HashMap<>();
    /** Relationships added by this plan, with their ends (they are connected only when it runs). */
    private final List<Added> added = new ArrayList<>();
    /** Connections drawn by this plan, as "relationship from to" (they are connected only when it runs). */
    private final Set<List<Object>> drawnConnections = new HashSet<>();
    private IArchimateDiagramModel view;
    /** The object each element is drawn as on the view (the first one, when drawn several times). */
    private final Map<IArchimateConcept, IDiagramModelArchimateObject> drawn = new HashMap<>();
    /** Where the next pattern goes: below everything on the view. */
    private int nextY;

    private PatternApply(Pattern pattern, IDiagramModelContainer patternView, IArchimateModel model) {
        this.pattern = pattern;
        this.patternView = patternView;
        this.model = model;
    }

    /** Plans the pattern for each relationship (all in one model). Nothing changes until the command runs. */
    public static Planned plan(Pattern pattern, IDiagramModelContainer patternView, List<IArchimateRelationship> relationships) {
        if(relationships.isEmpty()) {
            throw new IllegalArgumentException("No relationships to apply the pattern to.");
        }
        IArchimateModel model = relationships.get(0).getArchimateModel();
        for(IArchimateRelationship relationship : relationships) {
            if(relationship.getArchimateModel() != model) {
                throw new IllegalArgumentException("The relationships must all be in one model.");
            }
        }
        PatternApply planner = new PatternApply(pattern, patternView, model);
        APPLYING.set("the pattern \"" + pattern.name() + "\"");
        planner.start();
        if(pattern.multi()) {
            // several targets: the relationships from one source, one to each target (by type)
            Map<IArchimateConcept, List<IArchimateRelationship>> bySource = new java.util.LinkedHashMap<>();
            for(IArchimateRelationship relationship : relationships) {
                bySource.computeIfAbsent(relationship.getSource(), k -> new ArrayList<>()).add(relationship);
            }
            for(Map.Entry<IArchimateConcept, List<IArchimateRelationship>> group : bySource.entrySet()) {
                Map<String, IArchimateRelationship> chosen = pattern.assign(group.getValue(), false);
                if(chosen == null) {
                    planner.skipped.add(RuleFixes.label(group.getKey()) + ": the pattern needs a relationship from it to each of its targets ("
                            + targetsText(pattern) + "); select one to each.");
                    continue;
                }
                planner.apply(group.getKey(), chosen);
                for(IArchimateRelationship left : group.getValue()) {
                    if(!chosen.containsValue(left)) {
                        planner.skipped.add(RuleFixes.label(left.getSource()) + " to " + RuleFixes.label(left.getTarget())
                                + ": not used, the pattern's targets were already taken.");
                    }
                }
            }
        }
        else {
            for(IArchimateRelationship relationship : relationships) {
                planner.apply(relationship);
            }
        }
        APPLYING.remove();
        return new Planned(new EditsCommand("Apply pattern " + pattern.name(), planner.edits), planner.view,
                List.copyOf(planner.done), List.copyOf(planner.skipped));
    }

    private void start() {
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement element) {
                elements.putIfAbsent(key(element.eClass(), element.getName()), element);
            }
        }
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateDiagramModel candidate
                    && DuplicateNames.normalise(candidate.getName()).equals(DuplicateNames.normalise(VIEW_NAME))) {
                view = candidate;
                break;
            }
        }
        if(view == null) {
            IArchimateDiagramModel created = F.createArchimateDiagramModel();
            created.setName(VIEW_NAME);
            id(created);
            IFolder folder = model.getDefaultFolderForObject(created);
            edits.add(new EditsCommand.Edit(() -> folder.getElements().add(created), () -> folder.getElements().remove(created)));
            view = created;
            done.add("Created the view \"" + VIEW_NAME + "\".");
        }
        nextY = MARGIN;
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject object) {
                drawn.putIfAbsent(object.getArchimateElement(), object);
            }
        }
        for(IDiagramModelObject object : view.getChildren()) {
            IBounds b = object.getBounds();
            nextY = Math.max(nextY, b.getY() + (b.getHeight() > 0 ? b.getHeight() : HEIGHT) + GAP);
        }
    }

    // ---------------------------------------------------------------- one relationship

    /** "Node (target1), Device (target2)": the targets' types, for messages. */
    static String targetsText(Pattern pattern) {
        List<String> parts = new ArrayList<>();
        for(Patterns.Target t : pattern.targets()) {
            parts.add(RuleFixes.type(type(t.type())) + (pattern.multi() ? " ({" + t.key() + "})" : ""));
        }
        return String.join(", ", parts);
    }

    private void apply(IArchimateRelationship relationship) {
        IArchimateConcept source = relationship.getSource();
        IArchimateConcept target = relationship.getTarget();
        String what = RuleFixes.label(source) + " to " + RuleFixes.label(target);
        if(!source.eClass().getName().equals(pattern.sourceType()) || !target.eClass().getName().equals(pattern.targetType())) {
            skipped.add(what + ": the pattern is for " + RuleFixes.type(type(pattern.sourceType())) + " to "
                    + RuleFixes.type(type(pattern.targetType())) + ".");
            return;
        }
        apply(source, Map.of("target", relationship));
    }

    /** Applies the pattern to the source and the relationships from it, one per target key. */
    private void apply(IArchimateConcept source, Map<String, IArchimateRelationship> chosen) {
        Map<String, IArchimateConcept> targets = new java.util.LinkedHashMap<>();
        chosen.forEach((key, r) -> targets.put(key, r.getTarget()));
        IArchimateConcept target = targets.getOrDefault("target", targets.get("target1"));
        String what = RuleFixes.label(source) + " to " + String.join(", ", targets.values().stream().map(RuleFixes::label).toList());
        Ends ends = pattern.multi() ? Ends.of(source, targets) : new Ends(name(source), name(target), (IProperties)source, (IProperties)target);

        // the elements: {source}, {target}, then the others (found by type and name, or added)
        Map<IArchimateConcept, IArchimateConcept> concepts = new HashMap<>();
        List<String> created = new ArrayList<>();
        List<String> reused = new ArrayList<>();
        for(var it = patternView.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject object && !concepts.containsKey(object.getArchimateElement())) {
                IArchimateElement element = object.getArchimateElement();
                String name = name(element);
                // a pattern's {source} / {target} properties say which ends it fits: not copied
                String end = TemplateViews.endKey(name);
                if("source".equals(end)) {
                    concepts.put(element, source);
                }
                else if(end != null && targets.containsKey(end)) {
                    concepts.put(element, targets.get(end));
                }
                else {
                    String filled = ends.fill(element.getName());
                    IArchimateElement found = elements.get(key(element.eClass(), filled));
                    if(found == null) {
                        found = (IArchimateElement)copyLook(element, ends);
                        found.setName(filled);
                        IArchimateElement add = found;
                        IFolder folder = model.getDefaultFolderForObject(add);
                        edits.add(new EditsCommand.Edit(() -> folder.getElements().add(add), () -> folder.getElements().remove(add)));
                        elements.put(key(add.eClass(), filled), add);
                        created.add(RuleFixes.label(add));
                    }
                    else {
                        reused.add(RuleFixes.label(found));
                    }
                    concepts.put(element, found);
                }
            }
        }

        // the relationships drawn on the pattern view
        Map<IConnectable, IConnectable> objects = new HashMap<>();
        for(var it = patternView.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateConnection connection && !concepts.containsKey(connection.getArchimateRelationship())
                    && connection.getSource() != patternView && connection.getTarget() != patternView) {
                IArchimateRelationship patternRelationship = connection.getArchimateRelationship();
                IArchimateConcept from = concepts.get(patternRelationship.getSource());
                IArchimateConcept to = concepts.get(patternRelationship.getTarget());
                if(from == null || to == null) {
                    // a pattern held by a grouping ignores what reaches outside it
                    if(patternView instanceof IArchimateDiagramModel) {
                        skipped.add(what + ": a " + RuleFixes.type(patternRelationship.eClass())
                                + " on the pattern view ends on something that is not drawn there, so it was left out.");
                    }
                    concepts.put(patternRelationship, null);
                    continue;
                }
                IArchimateRelationship found = existing(patternRelationship.eClass(), from, to);
                if(found == null) {
                    IArchimateRelationship add = (IArchimateRelationship)copyLook(patternRelationship, ends);
                    IFolder folder = model.getDefaultFolderForObject(add);
                    edits.add(new EditsCommand.Edit(() -> {
                        folder.getElements().add(add);
                        add.connect(from, to);
                    }, () -> {
                        add.disconnect();
                        folder.getElements().remove(add);
                    }));
                    added.add(new Added(add, from, to));
                    found = add;
                    created.add(RuleFixes.label(from) + " " + RuleFixes.type(add.eClass()) + " " + RuleFixes.label(to));
                }
                else if(from == source && targets.containsValue(to)) {
                    // the pattern's connection between {source} and {target}: its properties go on the real one
                    copyProperties(patternRelationship, found, ends, edits);
                }
                concepts.put(patternRelationship, found);
            }
        }

        // {source} drawn more than once: the top-left figure is the source's figure (reused when the
        // source is on the view already), each other one a figure of its own (with its own label)
        extraSources = extraSources(patternView);

        // the view: below what is there, laid out as on the pattern view
        int[] box = box(patternView);
        int dx = MARGIN - box[0];
        int dy = nextY - box[1];
        boolean[] any = {false};
        for(IDiagramModelObject child : patternView.getChildren()) {
            draw(child, view, dx, dy, concepts, objects, ends, any);
        }
        if(any[0]) {
            nextY += box[3] - box[1] + GAP;
        }
        for(var it = patternView.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelConnection connection && connection.getSource() != patternView && connection.getTarget() != patternView) {
                IConnectable from = objects.get(connection.getSource());
                IConnectable to = objects.get(connection.getTarget());
                if(from == null || to == null) {
                    continue;
                }
                IArchimateRelationship relationshipThere = connection instanceof IDiagramModelArchimateConnection c
                        ? (IArchimateRelationship)concepts.get(c.getArchimateRelationship()) : null;
                if(connection instanceof IDiagramModelArchimateConnection && (relationshipThere == null || isDrawn(relationshipThere, from, to))) {
                    continue;
                }
                IDiagramModelConnection copy = (IDiagramModelConnection)copyLook(connection, ends);
                copy.getBendpoints().addAll(EcoreUtil.copyAll(connection.getBendpoints()));
                if(copy instanceof IDiagramModelArchimateConnection c) {
                    c.setArchimateRelationship(relationshipThere);
                }
                objects.put(connection, copy);
                if(relationshipThere != null) {
                    drawnConnections.add(List.of(relationshipThere, from, to));
                }
                edits.add(EditsCommand.connect(copy, from, to));
            }
        }

        EditsCommand.Edit colour = view == null ? null : TemplateViews.colourApplied(view, source, targets.values());
        if(colour != null) {
            edits.add(colour);
        }
        String line = what + ": ";
        line += created.isEmpty() ? "nothing new in the model" : "added " + String.join(", ", created);
        if(!reused.isEmpty()) {
            line += "; used the existing " + String.join(", ", reused);
        }
        done.add(line + ".");
    }

    /** Draws a pattern object (and what is inside it) in the container, unless its element is already on the view. */
    private void draw(IDiagramModelObject object, IDiagramModelContainer container, int dx, int dy,
            Map<IArchimateConcept, IArchimateConcept> concepts, Map<IConnectable, IConnectable> objects, Ends ends, boolean[] any) {
        IDiagramModelObject there;
        if(object instanceof IDiagramModelArchimateObject archimate) {
            IArchimateElement element = (IArchimateElement)concepts.get(archimate.getArchimateElement());
            boolean extra = extraSources.contains(object);
            there = extra ? null : drawn.get(element);
            if(there != null && !extraSources.isEmpty() && there instanceof IDiagramModelArchimateObject own
                    && object == firstSource(patternView)) {
                labelFrom(archimate, own, edits);
            }
            if(there == null) {
                IDiagramModelArchimateObject copy = (IDiagramModelArchimateObject)copyLook(object, ends);
                copy.setArchimateElement(element);
                if(!extra) {
                    drawn.put(element, copy);
                }
                there = add(copy, object, container, dx, dy, any);
            }
        }
        else if(object instanceof IDiagramModelGroup || object instanceof IDiagramModelNote) {
            there = add((IDiagramModelObject)copyLook(object, ends), object, container, dx, dy, any);
        }
        else {
            return; // images and view references
        }
        objects.put(object, there);
        if(object instanceof IDiagramModelContainer inner && there instanceof IDiagramModelContainer innerThere) {
            for(IDiagramModelObject child : inner.getChildren()) {
                draw(child, innerThere, 0, 0, concepts, objects, ends, any);
            }
        }
    }

    /** Adds the copy at the pattern object's place (moved by dx, dy on the view itself). */
    private IDiagramModelObject add(IDiagramModelObject copy, IDiagramModelObject object, IDiagramModelContainer container,
            int dx, int dy, boolean[] any) {
        IBounds b = object.getBounds();
        copy.setBounds(F.createBounds(b.getX() + dx, b.getY() + dy, b.getWidth(), b.getHeight()));
        edits.add(new EditsCommand.Edit(() -> container.getChildren().add(copy), () -> container.getChildren().remove(copy)));
        if(container == view) {
            any[0] = true;
        }
        return copy;
    }

    // ---------------------------------------------------------------- helpers

    /** The {source} figures of the template being applied other than its first one (see {@link #extraSources}). */
    private Set<IDiagramModelObject> extraSources = Set.of();

    /**
     * The template's {source} figures but the first, top-left one (on the view: top-most, then
     * left-most): {source} drawn several times shows the source several times, each figure
     * with its own label; the first one is the source's own figure.
     */
    static Set<IDiagramModelObject> extraSources(IDiagramModelContainer template) {
        List<IDiagramModelArchimateObject> figures = new ArrayList<>();
        for(var it = template.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                    && "source".equals(TemplateViews.endKey(figure.getArchimateElement().getName()))) {
                figures.add(figure);
            }
        }
        if(figures.size() < 2) {
            return Set.of();
        }
        IDiagramModelArchimateObject first = firstSource(template);
        Set<IDiagramModelObject> extra = new HashSet<>(figures);
        extra.remove(first);
        return extra;
    }

    static final String LABEL = "labelExpression";

    /**
     * {source} drawn several times on the template: the source's own figure gets the label of
     * the template's first {source} figure, unless it has a label of its own. Done now (edits
     * null) or as an edit.
     */
    static void labelFrom(IDiagramModelArchimateObject templateFigure, IDiagramModelArchimateObject figure, List<EditsCommand.Edit> edits) {
        String label = templateFigure.getFeatures().getString(LABEL, "");
        if(label.isBlank() || !figure.getFeatures().getString(LABEL, "").isBlank()) {
            return;
        }
        if(edits == null) {
            figure.getFeatures().putString(LABEL, label);
        }
        else {
            edits.add(new EditsCommand.Edit(() -> figure.getFeatures().putString(LABEL, label), () -> figure.getFeatures().remove(LABEL)));
        }
    }

    /** The template's first {source} figure: top-most, then left-most (on the view), or null. */
    static IDiagramModelArchimateObject firstSource(IDiagramModelContainer template) {
        IDiagramModelArchimateObject best = null;
        int[] bestAt = null;
        for(var it = template.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                    && "source".equals(TemplateViews.endKey(figure.getArchimateElement().getName()))) {
                int[] at = absolute(figure);
                if(best == null || at[1] < bestAt[1] || at[1] == bestAt[1] && at[0] < bestAt[0]) {
                    best = figure;
                    bestAt = at;
                }
            }
        }
        return best;
    }

    /** The figure's place on its view (its bounds are relative to what holds it). */
    static int[] absolute(IDiagramModelObject figure) {
        int x = 0;
        int y = 0;
        for(EObject o = figure; o instanceof IDiagramModelObject object; o = o.eContainer()) {
            x += object.getBounds().getX();
            y += object.getBounds().getY();
        }
        return new int[] {x, y};
    }

    private record Added(IArchimateRelationship relationship, IArchimateConcept from, IArchimateConcept to) {
    }

    /** What to do when applying a template would change an element's technology-stack. */
    public enum StackChoice { APPLY, KEEP, CANCEL }

    /** Decides on a technology-stack change; Cancel stops the whole apply (a CancellationException). */
    public interface StackGuard {
        StackChoice decide(IArchimateConcept element, String oldValue, String newValue, String template, String end);
    }

    /** Asks in a warning window when Archi's UI is there; applies the change otherwise (e.g. in tests). */
    public static volatile StackGuard guard = PatternApply::ask;

    /** The template being applied, e.g. the pattern "Postgres", for the warning (set by whoever applies one). */
    static final ThreadLocal<String> APPLYING = new ThreadLocal<>();

    /** Whether the property key is the technology stack (case, spaces, dashes and underscores ignored). */
    static boolean isTechnologyStack(String key) {
        return key != null && key.toLowerCase(java.util.Locale.ROOT).replaceAll("[\\s_-]", "").equals("technologystack");
    }

    private static StackChoice ask(IArchimateConcept element, String oldValue, String newValue, String template, String end) {
        org.eclipse.swt.widgets.Display display = org.eclipse.swt.widgets.Display.getCurrent();
        if(display == null || display.getActiveShell() == null && display.getShells().length == 0) {
            return StackChoice.APPLY;
        }
        org.eclipse.swt.widgets.Shell shell = display.getActiveShell() != null ? display.getActiveShell() : display.getShells()[0];
        String what = template == null || template.isBlank() ? "the template" : template;
        int answer = new org.eclipse.jface.dialogs.MessageDialog(shell, "Technology stack change", null,
                "Applying " + what + " would change the technology stack of " + RuleFixes.label(element) + " ("
                + RuleFixes.type(element.eClass()) + ")\n\n    from \"" + oldValue + "\"\n    to \"" + newValue + "\"\n\n"
                + "The template's " + end + " carries technology-stack = " + newValue + ", and the properties of a template's "
                + "{source} and {target} are copied onto the elements they stand for. If that value only describes the "
                + "template, remove it from its " + end + " in the patterns model.\n\n"
                + "Apply the change, keep \"" + oldValue + "\" (the template is still applied), or cancel (nothing is applied)?",
                org.eclipse.jface.dialogs.MessageDialog.WARNING, 1, "Apply the change", "Keep \"" + oldValue + "\"", "Cancel").open();
        return answer == 0 ? StackChoice.APPLY : answer == 1 ? StackChoice.KEEP : StackChoice.CANCEL;
    }

    /**
     * Copies the template's properties (a {source} or {target} element's, or a pattern's
     * connection between them) onto the real element or relationship, placeholders filled:
     * added when missing, the value replaced when it differs. Returns the number of properties set.
     */
    static int copyProperties(IArchimateConcept template, IArchimateConcept into, Ends ends, List<EditsCommand.Edit> edits) {
        int set = 0;
        for(IProperty property : template.getProperties()) {
            String key = property.getKey() == null ? "" : property.getKey().strip();
            if(key.isEmpty()) {
                continue;
            }
            String value = ends.fill(property.getValue() == null ? "" : property.getValue());
            IProperty existing = null;
            for(IProperty p : into.getProperties()) {
                // the technology stack is found however its key is written (Technology stack, technology-stack...)
                if(key.equals(p.getKey() == null ? "" : p.getKey().strip()) || isTechnologyStack(key) && isTechnologyStack(p.getKey())) {
                    existing = p;
                    break;
                }
            }
            if(existing == null) {
                IProperty added = F.createProperty(key, value);
                edits.add(new EditsCommand.Edit(() -> into.getProperties().add(added), () -> into.getProperties().remove(added)));
                set++;
            }
            else if(!value.equals(existing.getValue())) {
                if(isTechnologyStack(key) && existing.getValue() != null && !existing.getValue().isBlank()
                        && !existing.getValue().strip().equalsIgnoreCase(value.strip())) {
                    StackChoice choice = guard.decide(into, existing.getValue(), value, APPLYING.get(),
                            template instanceof IArchimateRelationship ? "connection" : name(template));
                    if(choice == StackChoice.CANCEL) {
                        throw new java.util.concurrent.CancellationException("Cancelled: the technology stack of "
                                + RuleFixes.label(into) + " was not to change.");
                    }
                    if(choice == StackChoice.KEEP) {
                        continue;
                    }
                }
                IProperty p = existing;
                String old = p.getValue();
                edits.add(new EditsCommand.Edit(() -> p.setValue(value), () -> p.setValue(old)));
                set++;
            }
        }
        return set;
    }

    /**
     * The two ends: their names go in place of {source} and {target}, and their property
     * values in place of {source.key} and {target.key} (e.g. {source.auid}; key case ignored
     * when no property has it exactly). Without the element, or when it has no such
     * property, the placeholder is left as written.
     */
    record Ends(String source, String target, IProperties sourceElement, IProperties targetElement, Map<String, IArchimateConcept> numbered) {

        Ends(String source, String target, IProperties sourceElement, IProperties targetElement) {
            this(source, target, sourceElement, targetElement, Map.of());
        }

        Ends(String source, String target) {
            this(source, target, null, null);
        }

        /** The ends of a pattern with several targets: {target1}, {target2}... are the given elements. */
        static Ends of(IArchimateConcept source, Map<String, ? extends IArchimateConcept> targets) {
            IArchimateConcept first = targets.get("target1");
            return new Ends(name(source), first == null ? "" : name(first), (IProperties)source,
                    first == null ? null : (IProperties)first, Map.copyOf(targets));
        }

        /**
         * Fills {source} and {target} (the ends' names), {target1}, {target2}... (a pattern with
         * several targets), {source.cleanName} (the text in the name's brackets),
         * {source.<property>}, and the same with a regex, e.g. {source:/^\(([A-Za-z]{4})/}. An
         * unknown placeholder is left as written.
         */
        String fill(String text) {
            return com.pixlabs.archi.enterprisetoolkit.Placeholders.fill(text, '{', '}', this::resolve, null, null);
        }

        private static final java.util.regex.Pattern END = java.util.regex.Pattern.compile("^(source|target[1-9][0-9]*|target)");

        private String resolve(String key) {
            java.util.regex.Matcher m = END.matcher(key);
            if(!m.find()) {
                return null;
            }
            String end = m.group(1);
            String name;
            IProperties element;
            if(end.equals("source")) {
                name = source;
                element = sourceElement;
            }
            else if(end.equals("target")) {
                name = target;
                element = targetElement;
            }
            else {
                IArchimateConcept concept = numbered == null ? null : numbered.get(end);
                if(concept == null) {
                    return null;
                }
                name = name(concept);
                element = (IProperties)concept;
            }
            String rest = key.substring(end.length());
            if(rest.isEmpty()) {
                return name;
            }
            if(!rest.startsWith(".") || rest.length() == 1) {
                return null;
            }
            String property = rest.substring(1).strip();
            if(element == null) {
                return null;
            }
            if(property.equals("name")) {
                return name;
            }
            if(property.equals("cleanName")) {
                return com.pixlabs.archi.enterprisetoolkit.Placeholders.cleanName(name);
            }
            return value(element, property);
        }

        /** The element's value for the key: exact key first, else case ignored. */
        static String value(IProperties element, String key) {
            String loose = null;
            for(IProperty property : element.getProperties()) {
                String k = property.getKey() == null ? "" : property.getKey().strip();
                if(k.equals(key)) {
                    return property.getValue();
                }
                if(loose == null && k.equalsIgnoreCase(key)) {
                    loose = property.getValue();
                }
            }
            return loose;
        }
    }

    /**
     * A new object of the same type with the object's own values (attributes, properties,
     * features), and a new id. Children, connections and links to other objects are left out.
     */
    static EObject copyLook(EObject object, Ends ends) {
        EObject copy = EcoreUtil.create(object.eClass());
        // the green / red of a template's {source} / {target} only marks it there: not copied onto real figures
        boolean end = TemplateViews.isEnd(object);
        for(EAttribute attribute : object.eClass().getEAllAttributes()) {
            if(attribute.isChangeable() && !attribute.isDerived() && !attribute.isTransient() && object.eIsSet(attribute)
                    && !attribute.getName().equals("id")
                    && !(end && (attribute.getName().equals("fillColor") || attribute.getName().equals("fontColor")))) {
                copy.eSet(attribute, object.eGet(attribute));
            }
        }
        if(object instanceof IProperties properties) {
            for(IProperty property : properties.getProperties()) {
                ((IProperties)copy).getProperties().add(F.createProperty(property.getKey(), ends.fill(property.getValue())));
            }
        }
        if(object instanceof IFeatures features) {
            ((IFeatures)copy).getFeatures().addAll(EcoreUtil.copyAll(features.getFeatures()));
        }
        if(copy instanceof INameable nameable) {
            nameable.setName(ends.fill(nameable.getName()));
        }
        if(copy instanceof IDocumentable documentable && documentable.getDocumentation() != null) {
            documentable.setDocumentation(ends.fill(documentable.getDocumentation()));
        }
        if(copy instanceof ITextContent text && text.getContent() != null) {
            text.setContent(ends.fill(text.getContent()));
        }
        if(copy instanceof IIdentifier identifier) {
            id(identifier);
        }
        return copy;
    }

    /** A relationship of this type from one to the other: in the model, or added by this plan. */
    private IArchimateRelationship existing(EClass type, IArchimateConcept from, IArchimateConcept to) {
        for(IArchimateRelationship relationship : from.getSourceRelationships()) {
            if(relationship.eClass() == type && relationship.getTarget() == to) {
                return relationship;
            }
        }
        for(Added relationship : added) {
            if(relationship.relationship().eClass() == type && relationship.from() == from && relationship.to() == to) {
                return relationship.relationship();
            }
        }
        return null;
    }

    private boolean isDrawn(IArchimateRelationship relationship, IConnectable from, IConnectable to) {
        if(drawnConnections.contains(List.of(relationship, from, to))) {
            return true;
        }
        for(IDiagramModelConnection connection : from.getSourceConnections()) {
            if(connection instanceof IDiagramModelArchimateConnection c && c.getArchimateRelationship() == relationship && c.getTarget() == to) {
                return true;
            }
        }
        return false;
    }

    /** The smallest box around the view's top-level objects: x, y, right, bottom. */
    static int[] box(IDiagramModelContainer view) {
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, 0, 0};
        for(IDiagramModelObject object : view.getChildren()) {
            IBounds b = object.getBounds();
            box[0] = Math.min(box[0], b.getX());
            box[1] = Math.min(box[1], b.getY());
            box[2] = Math.max(box[2], b.getX() + (b.getWidth() > 0 ? b.getWidth() : WIDTH));
            box[3] = Math.max(box[3], b.getY() + (b.getHeight() > 0 ? b.getHeight() : HEIGHT));
        }
        if(box[0] == Integer.MAX_VALUE) {
            return new int[] {0, 0, 0, 0};
        }
        return box;
    }

    private static String key(EClass type, String name) {
        return type.getName() + "/" + DuplicateNames.normalise(name);
    }

    private static String name(IArchimateConcept concept) {
        return concept.getName() == null ? "" : concept.getName().trim();
    }

    private static EClass type(String name) {
        return (EClass)com.archimatetool.model.IArchimatePackage.eINSTANCE.getEClassifier(name);
    }

    private static void id(IIdentifier object) {
        if(object.getId() == null) {
            UUIDFactory.generateNewID(object);
        }
    }

}
