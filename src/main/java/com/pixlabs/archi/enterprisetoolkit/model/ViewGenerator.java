package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.EClass;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IConnectable;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IIdentifier;
import com.archimatetool.model.IProfile;
import com.archimatetool.model.IProperty;
import com.archimatetool.model.util.UUIDFactory;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.model.DiagramTypes.Generation;

/**
 * Builds the view of Archi Toolbox > Generate. With a source view and a generation rule,
 * the new view is a copy of the source view (same model elements and relationships, same
 * layout) without the elements the rule removes: their connections go with them, and what
 * was nested inside them stays, in the same place. Otherwise the new view is empty. Either
 * way it gets the diagramType property. When figures of the source view are selected, only
 * those are copied (and only if the rule keeps them).
 */
public final class ViewGenerator {

    /**
     * The new view (not yet in the model), how many figures were left out, the model changes
     * the view needs (elements and relationships created by "connect", applied before the
     * view is added), what they created, how many existing relationships "connect" drew, and
     * notes on what couldn't be done.
     */
    public record Generated(IArchimateDiagramModel view, int removed, List<EditsCommand.Edit> modelEdits,
            List<String> created, int reused, List<String> notes, List<String> missing, List<String> specialized,
            List<String> stacks, List<String> patterns) {

        public Generated(IArchimateDiagramModel view, int removed, List<EditsCommand.Edit> modelEdits,
                List<String> created, int reused, List<String> notes, List<String> missing, List<String> specialized,
                List<String> stacks) {
            this(view, removed, modelEdits, created, reused, notes, missing, specialized, stacks, List.of());
        }

        public Generated(IArchimateDiagramModel view, int removed, List<EditsCommand.Edit> modelEdits,
                List<String> created, int reused, List<String> notes, List<String> missing, List<String> specialized) {
            this(view, removed, modelEdits, created, reused, notes, missing, specialized, List.of());
        }

        public Generated(IArchimateDiagramModel view, int removed) {
            this(view, removed, List.of(), List.of(), 0, List.of(), List.of(), List.of());
        }

        /** Whether the view can be generated: no copied element misses a required property. */
        public boolean complete() {
            return missing.isEmpty();
        }
    }

    private static final IArchimateFactory F = IArchimateFactory.eINSTANCE;
    private static final int GAP = 40;

    /** Picks the technology stack template for an element several fit (null: none). */
    public interface StackChooser {
        Patterns.Stack choose(IArchimateElement element, List<Patterns.Stack> fitting);

        /** Picks the pattern for a relationship several fit (null: none); by default the one with the most rules. */
        default Patterns.Pattern choosePattern(IArchimateRelationship relationship, List<Patterns.Pattern> fitting) {
            return mostRules(fitting);
        }

        /**
         * Picks the pattern with several targets for a source several fit, each with its own
         * relationships (null: none of them); by default the one with the most rules.
         */
        default Patterns.Pattern choosePattern(IArchimateElement source, List<Patterns.Pattern> fitting,
                List<Map<String, IArchimateRelationship>> relationships) {
            return mostRules(fitting);
        }
    }

    /** The pattern with the most matching rules (the first of those on a tie). */
    public static Patterns.Pattern mostRules(List<Patterns.Pattern> fitting) {
        Patterns.Pattern best = null;
        for(Patterns.Pattern pattern : fitting) {
            if(best == null || pattern.rules() > best.rules()) {
                best = pattern;
            }
        }
        return best;
    }

    /** The default: the template with the most properties to match. */
    public static final StackChooser MOST_SPECIFIC = (element, fitting) -> StackApply.mostSpecific(fitting);

    private ViewGenerator() {
    }

    public static Generated build(String name, String diagramType, IArchimateDiagramModel source, Generation generation) {
        return build(name, diagramType, source, generation, Set.of());
    }

    /** As above; with figures of the source view in only, the other figures are left out too. */
    public static Generated build(String name, String diagramType, IArchimateDiagramModel source, Generation generation,
            Set<? extends IDiagramModelObject> only) {
        return build(name, diagramType, source, generation, only, MOST_SPECIFIC);
    }

    /** As above; chooser picks the technology stack template where several fit an element. */
    public static Generated build(String name, String diagramType, IArchimateDiagramModel source, Generation generation,
            Set<? extends IDiagramModelObject> only, StackChooser chooser) {
        IArchimateDiagramModel view = IArchimateFactory.eINSTANCE.createArchimateDiagramModel();
        view.setName(name);
        IProperty property = IArchimateFactory.eINSTANCE.createProperty();
        property.setKey(DiagramTypes.PROPERTY);
        property.setValue(diagramType);
        view.getProperties().add(property);
        int removed = 0;
        if(source != null && generation != null) {
            view.setConnectionRouterType(source.getConnectionRouterType());
            EcoreUtil.Copier copier = new EcoreUtil.Copier();
            Collection<EObject> copies = copier.copyAll(source.getChildren());
            copier.copyReferences();
            Set<EObject> selected = new HashSet<>();
            for(IDiagramModelObject object : only) {
                if(copier.get(object) != null) {
                    selected.add(copier.get(object));
                }
            }
            for(EObject copy : copies) {
                view.getChildren().add((IDiagramModelObject)copy);
            }
            for(var it = view.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IIdentifier identifier) {
                    UUIDFactory.generateNewID(identifier);
                }
            }
            // links through nested elements the rule leaves out, found before they go
            List<DirectLink> directLinks = directLinks(view, generation);
            // the elements skipWithoutProperties leaves out, named in the report
            Set<String> skipped = new LinkedHashSet<>();
            for(var it = view.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                        && (selected.isEmpty() || selected.contains(figure))
                        && !generation.removes(figure.getArchimateElement().eClass().getName())) {
                    String key = generation.skipped(figure.getArchimateElement());
                    if(key != null) {
                        skipped.add("\"" + name(figure) + "\" (no " + key + ")");
                    }
                }
            }
            removed = filter(view, generation, selected);
            IArchimateModel model = source.getArchimateModel();
            // the names of what was applied, written onto the new view's properties
            java.util.Set<String> appliedPatterns = new java.util.LinkedHashSet<>();
            java.util.Set<String> appliedStacks = new java.util.LinkedHashSet<>();
            // the elements copied from the source view (before connect adds others)
            Set<IArchimateElement> copied = new LinkedHashSet<>();
            for(var it = view.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
                    copied.add(figure.getArchimateElement());
                }
            }
            List<String> missing = missing(copied, generation.required());
            missing.addAll(missingOnConnections(view, generation.requiredConnections()));
            if(!missing.isEmpty()) {
                // the view can't be generated: stop before anything else, so no stack or pattern question is asked for nothing
                return new Generated(view, removed, List.of(), List.of(), 0, List.of(), missing, List.of());
            }
            List<EditsCommand.Edit> edits = new ArrayList<>();
            List<String> notes = new ArrayList<>();
            if(!skipped.isEmpty()) {
                notes.add("Left out, missing a property the generate rule needs: " + String.join(", ", skipped) + ".");
            }
            List<String> specialized = new ArrayList<>();
            if(model != null) {
                specialize(model, copied, generation.specialize(), edits, specialized, notes);
            }
            List<String> created = List.of();
            int reused = 0;
            if((!generation.connects().isEmpty() || !generation.add().isEmpty() || !directLinks.isEmpty()) && model != null) {
                Connector connector = new Connector(view, model);
                for(DiagramTypes.Connect connect : generation.connects()) {
                    connector.connect(connect);
                }
                for(DiagramTypes.Add add : generation.add()) {
                    connector.add(add, source);
                }
                connector.direct(directLinks);
                connector.setOnLinked(generation.setOnLinked());
                edits.addAll(connector.edits);
                notes.addAll(connector.notes);
                appliedPatterns.addAll(connector.patternNames);
                created = connector.created;
                reused = connector.reused;
            }
            List<String> stacks = List.of();
            List<String> patterns = List.of();
            StackApply apply = model == null ? null : new StackApply(view, model);
            if(generation.stacks() && model != null) {
                try {
                    for(var entry : StackApply.fitting(view, Patterns.stacks()).entrySet()) {
                        Patterns.Stack stack = entry.getValue().size() == 1 ? entry.getValue().get(0) : chooser.choose(entry.getKey(), entry.getValue());
                        if(stack != null) {
                            apply.apply(entry.getKey(), stack, Patterns.root(stack));
                        }
                    }
                }
                catch(java.util.concurrent.CancellationException ex) {
                    throw ex;
                }
                catch(Exception ex) {
                    notes.add("The technology stacks could not be applied: " + ex.getMessage());
                }
                edits.addAll(apply.edits);
                notes.addAll(apply.notes);
                created = new ArrayList<>(created);
                created.addAll(apply.created);
                stacks = apply.applied;
                appliedStacks.addAll(apply.stackNames);
            }
            // then the patterns with matching rules, on the relationships drawn on the new view
            if(generation.patterns() && model != null) {
                int before = apply.edits.size();
                int notesBefore = apply.notes.size();
                // the edits so far (specializations, connections, technology stacks) only run with the
                // generation's command: run them while the patterns are matched, so the relationships and
                // properties a stack adds are seen on this run, then revert them (the command runs them again)
                List<EditsCommand.Edit> pending = List.copyOf(edits);
                int ran = 0;
                try {
                    for(EditsCommand.Edit edit : pending) {
                        edit.apply().run();
                        ran++;
                    }
                    List<Patterns.Pattern> ruled = Patterns.get().stream().filter(p -> p.rules() > 0).toList();
                    Set<IArchimateRelationship> seen = new LinkedHashSet<>();
                    for(var it = view.eAllContents(); it.hasNext();) {
                        if(it.next() instanceof IDiagramModelArchimateConnection c && c.getArchimateRelationship() != null) {
                            seen.add(c.getArchimateRelationship());
                        }
                    }
                    // patterns with several targets first: for each source, the relationships from it
                    // to all of a pattern's targets; the relationships they take are left out after
                    Set<IArchimateRelationship> taken = applyMultiTargets(seen, ruled, apply, chooser);
                    for(IArchimateRelationship relationship : seen) {
                        if(taken.contains(relationship)) {
                            continue;
                        }
                        List<Patterns.Pattern> fit = ruled.stream().filter(p -> p.fits(relationship)).toList();
                        Patterns.Pattern pattern = fit.isEmpty() ? null : fit.size() == 1 ? fit.get(0) : chooser.choosePattern(relationship, fit);
                        if(pattern != null) {
                            apply.applyPattern(relationship, pattern, Patterns.root(pattern));
                        }
                    }
                }
                catch(java.util.concurrent.CancellationException ex) {
                    throw ex;
                }
                catch(Exception ex) {
                    notes.add("The patterns could not be applied: " + ex.getMessage());
                }
                finally {
                    for(int i = ran - 1; i >= 0; i--) {
                        pending.get(i).revert().run();
                    }
                }
                edits.addAll(apply.edits.subList(before, apply.edits.size()));
                // a connection a pattern took off may be hooked up by an earlier edit: take it off again after
                // (undone with the rest: the earlier edit's revert unhooks it)
                for(IDiagramModelConnection c : apply.dropped) {
                    edits.add(new EditsCommand.Edit(c::disconnect, () -> {}));
                }
                notes.addAll(apply.notes.subList(notesBefore, apply.notes.size()));
                created = new ArrayList<>(created);
                for(String made : apply.created) {
                    if(!created.contains(made)) {
                        created.add(made);
                    }
                }
                patterns = apply.patterns;
                appliedPatterns.addAll(apply.patternNames);
            }
            edits.addAll(appliedProperties(view, appliedPatterns, appliedStacks));
            return new Generated(view, removed, edits, created, reused, notes, missing, specialized, stacks, patterns);
        }
        return new Generated(view, removed);
    }

    /**
     * Applies the patterns with several targets: for each source (in drawing order), the ones
     * whose every target has a relationship from it on the view that fits; the most targets
     * first, asking which one when several with as many fit (or none). A pattern takes its
     * relationships: the next ones, and the single-target patterns, only see the others.
     * Returns the relationships taken.
     */
    private static Set<IArchimateRelationship> applyMultiTargets(Set<IArchimateRelationship> seen, List<Patterns.Pattern> ruled, StackApply apply,
            StackChooser chooser) throws Exception {
        Set<IArchimateRelationship> taken = new java.util.HashSet<>();
        List<Patterns.Pattern> multi = ruled.stream().filter(Patterns.Pattern::multi).toList();
        if(multi.isEmpty()) {
            return taken;
        }
        Map<IArchimateElement, List<IArchimateRelationship>> bySource = new java.util.LinkedHashMap<>();
        for(IArchimateRelationship relationship : seen) {
            if(relationship.getSource() instanceof IArchimateElement source) {
                bySource.computeIfAbsent(source, k -> new ArrayList<>()).add(relationship);
            }
        }
        for(Map.Entry<IArchimateElement, List<IArchimateRelationship>> group : bySource.entrySet()) {
            List<IArchimateRelationship> left = new ArrayList<>(group.getValue());
            Set<Patterns.Pattern> refused = new java.util.HashSet<>();
            while(true) {
                List<Patterns.Pattern> fit = new ArrayList<>();
                List<Map<String, IArchimateRelationship>> found = new ArrayList<>();
                for(Patterns.Pattern p : multi) {
                    Map<String, IArchimateRelationship> chosen = refused.contains(p) ? null : p.assign(left, true);
                    if(chosen != null) {
                        fit.add(p);
                        found.add(chosen);
                    }
                }
                if(fit.isEmpty()) {
                    break;
                }
                int most = fit.stream().mapToInt(p -> p.targets().size()).max().orElse(0);
                List<Patterns.Pattern> top = new ArrayList<>();
                List<Map<String, IArchimateRelationship>> topFound = new ArrayList<>();
                for(int i = 0; i < fit.size(); i++) {
                    if(fit.get(i).targets().size() == most) {
                        top.add(fit.get(i));
                        topFound.add(found.get(i));
                    }
                }
                Patterns.Pattern pattern = top.size() == 1 ? top.get(0) : chooser.choosePattern(group.getKey(), top, topFound);
                if(pattern == null) {
                    refused.addAll(top); // None: not asked again for this source; fewer targets, then single ones
                    continue;
                }
                Map<String, IArchimateRelationship> chosen = topFound.get(top.indexOf(pattern));
                apply.applyPattern(group.getKey(), chosen, pattern, Patterns.root(pattern));
                taken.addAll(chosen.values());
                left.removeAll(chosen.values());
            }
        }
        return taken;
    }

    /** The view properties listing what Generate applied. */
    static final String APPLIED_PATTERNS = "Applied patterns";
    static final String APPLIED_STACKS = "Applied technology stacks";

    /**
     * The edits writing the names of the patterns (technical and application) and technology
     * stacks applied onto the new view, as comma-separated lists ("Applied patterns", "Applied
     * technology stacks"), replacing those it had (from the view it was built from).
     */
    static List<EditsCommand.Edit> appliedProperties(IArchimateDiagramModel view, java.util.Collection<String> patterns, java.util.Collection<String> stacks) {
        List<com.archimatetool.model.IProperty> before = List.copyOf(view.getProperties());
        List<com.archimatetool.model.IProperty> after = new ArrayList<>(before);
        after.removeIf(p -> APPLIED_PATTERNS.equalsIgnoreCase(String.valueOf(p.getKey()).strip())
                || APPLIED_STACKS.equalsIgnoreCase(String.valueOf(p.getKey()).strip()));
        if(!patterns.isEmpty()) {
            after.add(com.archimatetool.model.IArchimateFactory.eINSTANCE.createProperty(APPLIED_PATTERNS, String.join(", ", patterns)));
        }
        if(!stacks.isEmpty()) {
            after.add(com.archimatetool.model.IArchimateFactory.eINSTANCE.createProperty(APPLIED_STACKS, String.join(", ", stacks)));
        }
        if(after.equals(before)) {
            return List.of();
        }
        return List.of(new EditsCommand.Edit(
                () -> { view.getProperties().clear(); view.getProperties().addAll(after); },
                () -> { view.getProperties().clear(); view.getProperties().addAll(before); }));
    }

    /** "Name (ApplicationService): key" for each copied element that misses a required property. */
    private static List<String> missing(Set<IArchimateElement> copied, List<DiagramTypes.Required> required) {
        List<String> result = new ArrayList<>();
        for(IArchimateElement element : copied) {
            for(DiagramTypes.Required r : required) {
                if(r.types().contains(element.eClass().getName()) && element.getProperties().stream()
                        .noneMatch(p -> r.key().equalsIgnoreCase(p.getKey() == null ? "" : p.getKey().strip())
                                && p.getValue() != null && !p.getValue().isBlank())) {
                    result.add("\"" + element.getName() + "\" (" + element.eClass().getName() + "): " + r.key());
                }
            }
        }
        return result;
    }

    /** "Source - Target (FlowRelationship): key" for each copied relationship that misses a required property. */
    private static List<String> missingOnConnections(IArchimateDiagramModel view, List<DiagramTypes.RequiredConnection> required) {
        List<String> result = new ArrayList<>();
        if(required.isEmpty()) {
            return result;
        }
        Set<IArchimateRelationship> relationships = new LinkedHashSet<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateConnection connection && connection.getArchimateRelationship() != null) {
                relationships.add(connection.getArchimateRelationship());
            }
        }
        for(IArchimateRelationship relationship : relationships) {
            for(DiagramTypes.RequiredConnection r : required) {
                if(r.applies(relationship) && !has(relationship, r.key())) {
                    result.add("\"" + relationship.getSource().getName() + "\" - \"" + relationship.getTarget().getName() + "\" ("
                            + relationship.eClass().getName() + "): " + r.key());
                }
            }
        }
        return result;
    }

    /** Whether the concept has the property (name case ignored) with a value. */
    private static boolean has(IArchimateConcept concept, String key) {
        return concept.getProperties().stream().anyMatch(p -> key.equalsIgnoreCase(p.getKey() == null ? "" : p.getKey().strip())
                && p.getValue() != null && !p.getValue().isBlank());
    }

    /**
     * Gives the copied elements of the types their specialization (one profile per name and
     * type, reused when the model has it). An element with another specialization keeps it.
     */
    private static void specialize(IArchimateModel model, Set<IArchimateElement> copied, List<DiagramTypes.Specialize> rules,
            List<EditsCommand.Edit> edits, List<String> specialized, List<String> notes) {
        Map<String, IProfile> profiles = new HashMap<>();
        for(DiagramTypes.Specialize rule : rules) {
            for(IArchimateElement element : copied) {
                if(!rule.types().contains(element.eClass().getName())) {
                    continue;
                }
                IProfile profile = profiles.computeIfAbsent(element.eClass().getName() + "/" + DuplicateNames.normalise(rule.name()), k -> {
                    for(IProfile p : model.getProfiles()) {
                        if(p.getConceptClass() == element.eClass() && DuplicateNames.normalise(p.getName()).equals(DuplicateNames.normalise(rule.name()))) {
                            return p;
                        }
                    }
                    IProfile p = F.createProfile();
                    p.setName(rule.name());
                    p.setConceptType(element.eClass().getName());
                    p.setSpecialization(true);
                    UUIDFactory.generateNewID(p);
                    edits.add(new EditsCommand.Edit(() -> model.getProfiles().add(p), () -> model.getProfiles().remove(p)));
                    return p;
                });
                if(element.getProfiles().contains(profile)) {
                    continue;
                }
                if(!element.getProfiles().isEmpty()) {
                    notes.add("\"" + element.getName() + "\" kept its specialization \"" + element.getProfiles().get(0).getName()
                            + "\" (not changed to \"" + rule.name() + "\").");
                    continue;
                }
                edits.add(new EditsCommand.Edit(() -> element.getProfiles().add(profile), () -> element.getProfiles().remove(profile)));
                specialized.add(element.getName());
            }
        }
    }

    /** Applies the "connect" entries of a generation rule to the new view. */
    private static final class Connector {
        final IArchimateDiagramModel view;
        final IArchimateModel model;
        final List<EditsCommand.Edit> edits = new ArrayList<>();
        final List<String> created = new ArrayList<>();
        final List<String> notes = new ArrayList<>();
        int reused;
        /** Elements created by this generation, by type and normalised name. */
        final Map<String, IArchimateElement> made = new HashMap<>();

        /** The row at the bottom of the view new figures go in (-1 until the first one), and the x ranges used in it. */
        int rowY = -1;
        final List<int[]> row = new ArrayList<>();

        /** The row at the top of the view added elements go in (null until the first one), and the x ranges used in it. */
        Integer topY;
        final List<int[]> topRow = new ArrayList<>();

        /** The elements each element is linked to by connect (in the model or by this generation). */
        final Map<IArchimateElement, Set<IArchimateElement>> linked = new HashMap<>();

        /** "relationship type/source id/target id" of the relationships this generation creates. */
        final Set<String> createdLinks = new HashSet<>();

        /** The elements at either end of a relationship this generation creates. */
        final Set<IArchimateElement> newEnds = new LinkedHashSet<>();

        Connector(IArchimateDiagramModel view, IArchimateModel model) {
            this.view = view;
            this.model = model;
        }

        void connect(DiagramTypes.Connect connect) {
            EClass relationshipType = (EClass)IArchimatePackage.eINSTANCE.getEClassifier(connect.relationship());
            EClass otherType = (EClass)IArchimatePackage.eINSTANCE.getEClassifier(connect.otherType());
            if(relationshipType == null || otherType == null) {
                return;
            }
            List<IDiagramModelArchimateObject> figures = new ArrayList<>();
            for(var it = view.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                        && connect.types().contains(figure.getArchimateElement().eClass().getName())) {
                    figures.add(figure);
                }
            }
            ApplicationPatternApply patterns = connect.patternScore() == null ? null : applicationPatterns();
            // the applications each element got from an application pattern
            Map<IArchimateElement, List<IArchimateElement>> matched = new java.util.LinkedHashMap<>();
            for(IDiagramModelArchimateObject figure : figures) {
                IArchimateElement element = figure.getArchimateElement();
                List<IArchimateRelationship> existing = new ArrayList<>();
                for(IArchimateRelationship relationship : connect.otherIsSource() ? element.getTargetRelationships() : element.getSourceRelationships()) {
                    IArchimateConcept other = connect.otherIsSource() ? relationship.getSource() : relationship.getTarget();
                    // a relationship or element no longer in the model (deleted, or left by an older build) isn't reused
                    if(relationship.eClass() == relationshipType && other.eClass() == otherType
                            && relationship.eContainer() != null && other.eContainer() != null) {
                        existing.add(relationship);
                    }
                }
                int placed = 0;
                if(!existing.isEmpty()) {
                    for(IArchimateRelationship relationship : existing) {
                        IArchimateElement other = (IArchimateElement)(connect.otherIsSource() ? relationship.getSource() : relationship.getTarget());
                        link(element, other);
                        IDiagramModelArchimateObject otherFigure = figureOf(other);
                        if(otherFigure == null) {
                            otherFigure = place(other, figure, placed++);
                        }
                        draw(relationship, connect.otherIsSource() ? otherFigure : figure, connect.otherIsSource() ? figure : otherFigure);
                        reused++;
                    }
                    continue;
                }
                if(patterns != null && !matched.containsKey(element)) {
                    ApplicationPatternApply.Choice choice = ApplicationPatternApply.choose(element, patternSettings, connect.patternScore());
                    if(choice != null) {
                        List<IArchimateElement> applications = List.of();
                        try {
                            applications = patterns.apply(element, figure, choice.pattern(), Patterns.root(choice.pattern()), connect.copy(), choice.why());
                        }
                        catch(Exception ex) {
                            notes.add("The application pattern \"" + choice.pattern().name() + "\" could not be applied to \"" + element.getName() + "\": " + ex.getMessage());
                        }
                        if(!applications.isEmpty()) {
                            matched.put(element, applications);
                            for(IArchimateElement application : applications) {
                                link(element, application);
                            }
                            continue;
                        }
                    }
                }
                String name = connect.nameFor(element, notes);
                IArchimateElement other = named(otherType, name);
                boolean isNew = other == null;
                if(isNew) {
                    other = (IArchimateElement)F.create(otherType);
                    other.setName(name);
                    id(other);
                    // a new element: its properties are set before it is added to the model
                    for(String key : connect.copy()) {
                        String value = valueOf(element, key);
                        if(value != null) {
                            IProperty property = F.createProperty();
                            property.setKey(key);
                            property.setValue(value);
                            other.getProperties().add(property);
                        }
                    }
                }
                IArchimateConcept from = connect.otherIsSource() ? other : element;
                IArchimateConcept to = connect.otherIsSource() ? element : other;
                if(!RelationshipMigration.rules.allowed(from, to, relationshipType)) {
                    notes.add("\"" + element.getName() + "\" was not linked: ArchiMate doesn't allow " + RelationshipMigration.name(relationshipType)
                            + " from " + from.eClass().getName() + " to " + to.eClass().getName() + ".");
                    continue;
                }
                if(isNew) {
                    IArchimateElement add = other;
                    IFolder folder = model.getDefaultFolderForObject(add);
                    edits.add(new EditsCommand.Edit(() -> folder.getElements().add(add), () -> folder.getElements().remove(add)));
                    made.put(key(otherType, name), add);
                    created.add(name);
                }
                link(element, other);
                newEnds.add(element);
                newEnds.add(other);
                IArchimateRelationship relationship = (IArchimateRelationship)F.create(relationshipType);
                id(relationship);
                IFolder folder = model.getDefaultFolderForObject(relationship);
                edits.add(new EditsCommand.Edit(() -> {
                    folder.getElements().add(relationship);
                    relationship.connect(from, to);
                }, () -> {
                    relationship.disconnect();
                    folder.getElements().remove(relationship);
                }));
                IDiagramModelArchimateObject otherFigure = figureOf(other);
                if(otherFigure == null) {
                    otherFigure = place(other, figure, placed++);
                }
                drawNew(relationship, connect.otherIsSource() ? otherFigure : figure, connect.otherIsSource() ? figure : otherFigure);
            }
            if(patterns != null) {
                for(String applied : patterns.applied) {
                    notes.add("Application pattern " + applied + ".");
                }
                patterns.applied.clear();
                patternNames.addAll(patterns.names);
            }
            if(patterns != null && !matched.isEmpty()) {
                // a service connected to a matched one: their applications are linked the same way,
                // the matched side being the application its pattern made
                Set<IArchimateRelationship> done = new HashSet<>();
                for(IArchimateElement element : matched.keySet()) {
                    for(EClass type : connect.types().stream().map(t -> (EClass)IArchimatePackage.eINSTANCE.getEClassifier(t)).filter(t -> t != null).toList()) {
                        for(IArchimateRelationship between : patterns.drawnLinks(element, type)) {
                            if(done.add(between) && between.getSource() instanceof IArchimateElement a && between.getTarget() instanceof IArchimateElement b) {
                                patterns.linkApplications(between, applicationsOf(a, matched, otherType), applicationsOf(b, matched, otherType));
                            }
                        }
                    }
                }
            }
        }

        /** The application patterns' settings (lists and index), read once; null when they can't be read (a note says why). */
        private PatternSuggestions.Settings patternSettings;
        private boolean patternsRead;

        /** The planner applying application patterns on this view, or null when they can't be read. */
        private ApplicationPatternApply applicationPatterns() {
            if(!patternsRead) {
                patternsRead = true;
                try {
                    patternSettings = PatternSuggestions.load();
                    if(patternSettings.patterns().isEmpty()) {
                        notes.add("No application pattern was applied: the patterns model has none.");
                        patternSettings = null;
                    }
                }
                catch(Exception ex) {
                    notes.add("The application patterns could not be read: " + ex.getMessage());
                }
            }
            if(patternSettings == null) {
                return null;
            }
            if(patternApply == null) {
                patternApply = new ApplicationPatternApply(view, model, (element, anchor, n, w, h) -> place(element, anchor, n, w, h),
                        edits, created, notes, made, newEnds);
            }
            return patternApply;
        }

        private ApplicationPatternApply patternApply;
        /** The names of the application patterns applied, each once. */
        final java.util.Set<String> patternNames = new java.util.LinkedHashSet<>();

        /** The applications of an element: from its pattern, else the elements of otherType connect linked it to. */
        private List<IArchimateElement> applicationsOf(IArchimateElement element, Map<IArchimateElement, List<IArchimateElement>> matched, EClass otherType) {
            if(matched.containsKey(element)) {
                return matched.get(element);
            }
            return linked.getOrDefault(element, Set.of()).stream().filter(e -> e.eClass() == otherType).toList();
        }

        /**
         * Draws each direct link between its two figures (when both are still on the view):
         * an existing relationship of the type between the elements is reused, otherwise one is
         * created, with derived = true and the path it replaces in its documentation.
         */
        void direct(List<DirectLink> links) {
            for(DirectLink d : links) {
                IDiagramModelArchimateObject from = d.from();
                IDiagramModelArchimateObject to = d.to();
                if(from.getDiagramModel() != view || to.getDiagramModel() != view) {
                    continue;
                }
                EClass type = (EClass)IArchimatePackage.eINSTANCE.getEClassifier(d.relationship());
                IArchimateElement a = from.getArchimateElement();
                IArchimateElement b = to.getArchimateElement();
                if(type == null || a == null || b == null) {
                    continue;
                }
                IArchimateRelationship existing = null;
                for(IArchimateRelationship relationship : a.getSourceRelationships()) {
                    if(relationship.eClass() == type && relationship.getTarget() == b && relationship.eContainer() != null) {
                        existing = relationship;
                        break;
                    }
                }
                if(existing != null) {
                    draw(existing, from, to);
                    link(a, b);
                    reused++;
                    continue;
                }
                if(!RelationshipMigration.rules.allowed(a, b, type)) {
                    notes.add("No direct connection from \"" + a.getName() + "\" to \"" + b.getName() + "\" (" + d.path() + "): ArchiMate doesn't allow "
                            + RelationshipMigration.name(type) + " from " + a.eClass().getName() + " to " + b.eClass().getName() + ".");
                    continue;
                }
                IArchimateRelationship relationship = (IArchimateRelationship)F.create(type);
                id(relationship);
                relationship.setDocumentation("Direct connection added by Generate, for: " + d.path());
                IProperty derived = F.createProperty();
                derived.setKey("derived");
                derived.setValue("true");
                relationship.getProperties().add(derived);
                IFolder folder = model.getDefaultFolderForObject(relationship);
                edits.add(new EditsCommand.Edit(() -> {
                    folder.getElements().add(relationship);
                    relationship.connect(a, b);
                }, () -> {
                    relationship.disconnect();
                    folder.getElements().remove(relationship);
                }));
                link(a, b);
                newEnds.add(a);
                newEnds.add(b);
                drawNew(relationship, from, to);
                notes.add("Direct connection: " + d.path() + " became \"" + a.getName() + "\" " + RelationshipMigration.name(type) + " \"" + b.getName() + "\".");
            }
        }

        private void link(IArchimateElement a, IArchimateElement b) {
            linked.computeIfAbsent(a, k -> new LinkedHashSet<>()).add(b);
            linked.computeIfAbsent(b, k -> new LinkedHashSet<>()).add(a);
        }

        /** The element's value for the property (name case ignored), or null when it has none. */
        private static String valueOf(IArchimateConcept element, String key) {
            for(IProperty property : element.getProperties()) {
                if(key.equalsIgnoreCase(property.getKey() == null ? "" : property.getKey().strip())
                        && property.getValue() != null && !property.getValue().isBlank()) {
                    return property.getValue();
                }
            }
            return null;
        }

        /**
         * Applies an "addElements" entry: when an element of the view matches, adds the element
         * (reused when the model has one with that name), in a row at the top of the view, then
         * its link and its triggers.
         */
        void add(DiagramTypes.Add add, IArchimateDiagramModel source) {
            EClass type = (EClass)IArchimatePackage.eINSTANCE.getEClassifier(add.type());
            if(type == null) {
                return;
            }
            Set<IArchimateElement> matching = new LinkedHashSet<>();
            for(var it = view.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null && add.matches(figure.getArchimateElement())) {
                    matching.add(figure.getArchimateElement());
                }
            }
            if(matching.isEmpty()) {
                return;
            }
            IArchimateElement added = named(type, add.name());
            if(added == null) {
                IArchimateElement element = (IArchimateElement)F.create(type);
                element.setName(add.name());
                id(element);
                IArchimateElement first = matching.iterator().next();
                for(DiagramTypes.Prop p : add.properties()) {
                    IProperty property = F.createProperty();
                    property.setKey(p.key());
                    property.setValue(DiagramTypes.fill(p.value(), first, notes));
                    element.getProperties().add(property);
                }
                IFolder folder = model.getDefaultFolderForObject(element);
                edits.add(new EditsCommand.Edit(() -> folder.getElements().add(element), () -> folder.getElements().remove(element)));
                made.put(key(type, add.name()), element);
                created.add(add.name());
                added = element;
            }
            List<IDiagramModelArchimateObject> linkFigures = new ArrayList<>();
            if(add.link() != null) {
                for(var it = view.eAllContents(); it.hasNext();) {
                    if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                            && add.link().types().contains(figure.getArchimateElement().eClass().getName())
                            && DuplicateNames.normalise(figure.getArchimateElement().getName()).equals(DuplicateNames.normalise(add.link().name()))) {
                        linkFigures.add(figure);
                    }
                }
            }
            IDiagramModelArchimateObject addedFigure = figureOf(added);
            if(addedFigure == null) {
                IDiagramModelArchimateObject anchor = !linkFigures.isEmpty() ? linkFigures.get(0) : figureOf(matching.iterator().next());
                addedFigure = placeTop(added, anchor);
            }
            if(add.link() != null) {
                if(linkFigures.isEmpty()) {
                    notes.add("\"" + add.name() + "\" isn't linked to \"" + add.link().name() + "\": the view has no such element.");
                }
                Set<IArchimateElement> done = new HashSet<>();
                for(IDiagramModelArchimateObject figure : linkFigures) {
                    if(done.add(figure.getArchimateElement())) {
                        linkTo(added, addedFigure, figure.getArchimateElement(), figure, add.link().relationship(), List.of());
                    }
                }
            }
            DiagramTypes.Trigger trigger = add.trigger();
            if(trigger != null) {
                Set<IArchimateElement> targets = new LinkedHashSet<>();
                for(IArchimateElement element : matching) {
                    if(!trigger.linkedTo().isEmpty() && !linkedOnSource(source, element, trigger.linkedTo())) {
                        continue;
                    }
                    for(IArchimateElement other : linkedTo(element)) {
                        if(other != added && trigger.types().contains(other.eClass().getName())) {
                            targets.add(other);
                        }
                    }
                }
                for(IArchimateElement target : targets) {
                    IDiagramModelArchimateObject targetFigure = figureOf(target);
                    if(targetFigure == null) {
                        targetFigure = place(target, addedFigure, 0);
                    }
                    linkTo(added, addedFigure, target, targetFigure, trigger.relationship(), trigger.properties());
                }
            }
        }

        /**
         * Gives both ends of the relationships this generation creates the properties they have
         * no value for (an empty one is filled in).
         */
        void setOnLinked(List<DiagramTypes.Prop> properties) {
            for(DiagramTypes.Prop p : properties) {
                for(IArchimateElement element : newEnds) {
                    if(valueOf(element, p.key()) != null) {
                        continue;
                    }
                    IProperty empty = null;
                    for(IProperty property : element.getProperties()) {
                        if(p.key().equalsIgnoreCase(property.getKey() == null ? "" : property.getKey().strip())) {
                            empty = property;
                            break;
                        }
                    }
                    String value = DiagramTypes.fill(p.value(), element, notes);
                    if(empty != null) {
                        IProperty property = empty;
                        String old = property.getValue();
                        edits.add(new EditsCommand.Edit(() -> property.setValue(value), () -> property.setValue(old)));
                    }
                    else {
                        IProperty property = F.createProperty();
                        property.setKey(p.key());
                        property.setValue(value);
                        edits.add(new EditsCommand.Edit(() -> element.getProperties().add(property), () -> element.getProperties().remove(property)));
                    }
                }
            }
        }

        /** The elements linked to the element: by relationships in the model, and by connect in this generation. */
        private Set<IArchimateElement> linkedTo(IArchimateElement element) {
            Set<IArchimateElement> result = new LinkedHashSet<>(linked.getOrDefault(element, Set.of()));
            List<IArchimateRelationship> relationships = new ArrayList<>(element.getSourceRelationships());
            relationships.addAll(element.getTargetRelationships());
            for(IArchimateRelationship relationship : relationships) {
                IArchimateConcept other = relationship.getSource() == element ? relationship.getTarget() : relationship.getSource();
                if(relationship.eContainer() != null && other instanceof IArchimateElement e && e.eContainer() != null) {
                    result.add(e);
                }
            }
            return result;
        }

        /** Whether the element is drawn on the source view connected to an element of one of the types. */
        private static boolean linkedOnSource(IArchimateDiagramModel source, IArchimateElement element, Set<String> types) {
            if(source == null) {
                return false;
            }
            for(var it = source.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() == element) {
                    List<IDiagramModelConnection> connections = new ArrayList<>(figure.getSourceConnections());
                    connections.addAll(figure.getTargetConnections());
                    for(IDiagramModelConnection connection : connections) {
                        Object other = connection.getSource() == figure ? connection.getTarget() : connection.getSource();
                        if(other instanceof IDiagramModelArchimateObject o && o.getArchimateElement() != null
                                && types.contains(o.getArchimateElement().eClass().getName())) {
                            return true;
                        }
                    }
                }
            }
            return false;
        }

        /**
         * Links from to to by a relationship of the type: the one the model has, or a new one with
         * the properties (a note when ArchiMate doesn't allow it). Drawn between the figures.
         */
        private void linkTo(IArchimateElement from, IDiagramModelArchimateObject fromFigure, IArchimateElement to,
                IDiagramModelArchimateObject toFigure, String relationshipName, List<DiagramTypes.Prop> properties) {
            EClass relationshipType = (EClass)IArchimatePackage.eINSTANCE.getEClassifier(relationshipName);
            if(relationshipType == null) {
                return;
            }
            for(IArchimateRelationship relationship : from.getSourceRelationships()) {
                if(relationship.eClass() == relationshipType && relationship.getTarget() == to && relationship.eContainer() != null) {
                    draw(relationship, fromFigure, toFigure);
                    return;
                }
            }
            if(!createdLinks.add(relationshipType.getName() + "/" + from.getId() + "/" + to.getId())) {
                return;
            }
            if(!RelationshipMigration.rules.allowed(from, to, relationshipType)) {
                notes.add("\"" + from.getName() + "\" was not linked to \"" + to.getName() + "\": ArchiMate doesn't allow "
                        + RelationshipMigration.name(relationshipType) + " from " + from.eClass().getName() + " to " + to.eClass().getName() + ".");
                return;
            }
            newEnds.add(from);
            newEnds.add(to);
            IArchimateRelationship relationship = (IArchimateRelationship)F.create(relationshipType);
            id(relationship);
            for(DiagramTypes.Prop p : properties) {
                IProperty property = F.createProperty();
                property.setKey(p.key());
                property.setValue(DiagramTypes.fill(p.value(), to, notes));
                relationship.getProperties().add(property);
            }
            IFolder folder = model.getDefaultFolderForObject(relationship);
            edits.add(new EditsCommand.Edit(() -> {
                folder.getElements().add(relationship);
                relationship.connect(from, to);
            }, () -> {
                relationship.disconnect();
                folder.getElements().remove(relationship);
            }));
            drawNew(relationship, fromFigure, toFigure);
        }

        /**
         * Draws the element in a row above everything on the view, at the anchor's x (moved right
         * when it would overlap one already placed in the row); the view moves down when there
         * is no room above.
         */
        private IDiagramModelArchimateObject placeTop(IArchimateElement element, IDiagramModelArchimateObject anchor) {
            int w = 120;
            int h = 55;
            if(topY == null) {
                int top = Integer.MAX_VALUE;
                for(IDiagramModelObject object : view.getChildren()) {
                    top = Math.min(top, object.getBounds().getY());
                }
                if(top == Integer.MAX_VALUE) {
                    top = h + 2 * GAP + 20;
                }
                int y = top - h - 2 * GAP;
                if(y < 20) {
                    int dy = 20 - y;
                    for(IDiagramModelObject object : view.getChildren()) {
                        IBounds b = object.getBounds();
                        object.setBounds(b.getX(), b.getY() + dy, b.getWidth(), b.getHeight());
                    }
                    if(rowY >= 0) {
                        rowY += dy;
                    }
                    y = 20;
                }
                topY = y;
            }
            int x = anchor == null ? 20 : absolute(anchor)[0];
            boolean moved = true;
            while(moved) {
                moved = false;
                for(int[] used : topRow) {
                    if(x < used[1] + 20 && x + w + 20 > used[0]) {
                        x = used[1] + 20;
                        moved = true;
                    }
                }
            }
            topRow.add(new int[] { x, x + w });
            IDiagramModelArchimateObject figure = F.createDiagramModelArchimateObject();
            figure.setArchimateElement(element);
            figure.setBounds(x, topY, w, h);
            id(figure);
            view.getChildren().add(figure);
            return figure;
        }

        /** An element of the type with that name: one created by this generation, or one in the model. */
        private IArchimateElement named(EClass type, String name) {
            IArchimateElement made = this.made.get(key(type, name));
            if(made != null) {
                return made;
            }
            for(var it = model.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IArchimateElement element && element.eClass() == type
                        && DuplicateNames.normalise(element.getName()).equals(DuplicateNames.normalise(name))) {
                    return element;
                }
            }
            return null;
        }

        private static String key(EClass type, String name) {
            return type.getName() + "/" + DuplicateNames.normalise(name);
        }

        /** The figure showing the element on the new view, or null. */
        private IDiagramModelArchimateObject figureOf(IArchimateElement element) {
            for(var it = view.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() == element) {
                    return figure;
                }
            }
            return null;
        }

        /**
         * Draws the element at the bottom of the view, in one row below everything the view
         * held before connect ran: under the figure it links to (the nth one for that figure
         * side by side), moved right when it would overlap one already placed in the row.
         */
        private IDiagramModelArchimateObject place(IArchimateElement element, IDiagramModelArchimateObject next, int n) {
            IBounds b = next.getBounds();
            return place(element, next, n, width(b), height(b));
        }

        /** As above, with the new figure's size. */
        private IDiagramModelArchimateObject place(IArchimateElement element, IDiagramModelArchimateObject next, int n, int w, int h) {
            if(rowY < 0) {
                int bottom = 0;
                for(var it = view.eAllContents(); it.hasNext();) {
                    if(it.next() instanceof IDiagramModelObject object) {
                        int[] at = absolute(object);
                        bottom = Math.max(bottom, at[1] + height(object.getBounds()));
                    }
                }
                rowY = bottom + 2 * GAP;
            }
            int x = absolute(next)[0] + n * (w + 20);
            boolean moved = true;
            while(moved) {
                moved = false;
                for(int[] used : row) {
                    if(x < used[1] + 20 && x + w + 20 > used[0]) {
                        x = used[1] + 20;
                        moved = true;
                    }
                }
            }
            row.add(new int[] { x, x + w });
            IDiagramModelArchimateObject figure = F.createDiagramModelArchimateObject();
            figure.setArchimateElement(element);
            figure.setBounds(x, rowY, w, h);
            id(figure);
            view.getChildren().add(figure);
            return figure;
        }

        /** The object's position on the view (its bounds are relative to its container). */
        private static int[] absolute(IDiagramModelObject object) {
            int x = 0;
            int y = 0;
            for(EObject o = object; o instanceof IDiagramModelObject d; o = o.eContainer()) {
                x += d.getBounds().getX();
                y += d.getBounds().getY();
            }
            return new int[] { x, y };
        }

        private static int width(IBounds b) {
            return b.getWidth() > 0 ? b.getWidth() : 120;
        }

        private static int height(IBounds b) {
            return b.getHeight() > 0 ? b.getHeight() : 55;
        }

        /** Draws the relationship between the figures, unless it already is. */
        private void draw(IArchimateRelationship relationship, IDiagramModelArchimateObject from, IDiagramModelArchimateObject to) {
            for(IDiagramModelConnection connection : from.getSourceConnections()) {
                if(connection instanceof IDiagramModelArchimateConnection c && c.getArchimateRelationship() == relationship && c.getTarget() == to) {
                    return;
                }
            }
            IDiagramModelArchimateConnection connection = F.createDiagramModelArchimateConnection();
            connection.setArchimateRelationship(relationship);
            id(connection);
            connection.connect(from, to);
        }

        /**
         * Draws a relationship this generation creates. Connecting a figure connection also
         * connects its relationship to the elements, so it is done in the command (after the
         * relationship is added): a build that isn't applied (dialog cancelled, a required
         * property missing) must leave the model as it was.
         */
        private void drawNew(IArchimateRelationship relationship, IDiagramModelArchimateObject from, IDiagramModelArchimateObject to) {
            IDiagramModelArchimateConnection connection = F.createDiagramModelArchimateConnection();
            connection.setArchimateRelationship(relationship);
            id(connection);
            edits.add(EditsCommand.connect(connection, from, to));
        }

        private static void id(IIdentifier object) {
            if(object.getId() == null) {
                UUIDFactory.generateNewID(object);
            }
        }
    }

    /** The undoable step that puts the view in the folder. */
    public static EditsCommand add(IFolder folder, IArchimateDiagramModel view, String label) {
        return add(folder, new Generated(view, 0), label);
    }

    /**
     * The undoable step that makes the model changes the view needs, then puts the view in the
     * folder. The diagram type's view template is not drawn on generated views (only New >
     * diagram type uses it).
     */
    public static EditsCommand add(IFolder folder, Generated generated, String label) {
        List<EditsCommand.Edit> edits = new ArrayList<>(generated.modelEdits());
        IArchimateDiagramModel view = generated.view();
        edits.add(new EditsCommand.Edit(() -> folder.getElements().add(view), () -> folder.getElements().remove(view)));
        return new EditsCommand(label, edits);
    }

    /** A direct connection to draw between two figures of the new view, and the path on the source view it stands for. */
    record DirectLink(IDiagramModelArchimateObject from, IDiagramModelArchimateObject to, String relationship, String path) {
    }

    /**
     * The direct links of the rule's directConnections: a connection between two figures,
     * each an element of the entry's types or an element of a through type nested in one
     * (the nearest such figure holding it), at least one end being such a nested element
     * the rule leaves out, links the two holders (when they are different elements kept on
     * the new view), in the connection's direction. One per pair of elements and type.
     */
    static List<DirectLink> directLinks(IArchimateDiagramModel view, Generation generation) {
        List<DirectLink> result = new ArrayList<>();
        if(generation.direct().isEmpty()) {
            return result;
        }
        List<IDiagramModelArchimateConnection> connections = new ArrayList<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateConnection c) {
                connections.add(c);
            }
        }
        Set<String> seen = new HashSet<>();
        for(DiagramTypes.Direct direct : generation.direct()) {
            for(IDiagramModelArchimateConnection c : connections) {
                if(!(c.getSource() instanceof IDiagramModelArchimateObject s) || !(c.getTarget() instanceof IDiagramModelArchimateObject t)) {
                    continue;
                }
                IDiagramModelArchimateObject from = holder(s, direct, generation);
                IDiagramModelArchimateObject to = holder(t, direct, generation);
                if(from == null || to == null || from.getArchimateElement() == to.getArchimateElement() || from == s && to == t
                        || generation.leavesOut(from.getArchimateElement())
                        || generation.leavesOut(to.getArchimateElement())) {
                    continue;
                }
                if(!seen.add(from.getArchimateElement().getId() + ">" + to.getArchimateElement().getId() + ":" + direct.relationship())) {
                    continue;
                }
                String path = "\"" + name(from) + "\""
                        + (s != from ? " > \"" + name(s) + "\"" : "")
                        + " " + RelationshipMigration.name(c.getArchimateRelationship().eClass()) + " "
                        + (t != to ? "\"" + name(t) + "\" < " : "") + "\"" + name(to) + "\"";
                result.add(new DirectLink(from, to, direct.relationship(), path));
            }
        }
        return result;
    }

    /** The figure itself when its element is of the entry's types; for a left-out through element, the nearest figure holding it that is; else null. */
    private static IDiagramModelArchimateObject holder(IDiagramModelArchimateObject figure, DiagramTypes.Direct direct, Generation generation) {
        String type = figure.getArchimateElement() == null ? null : figure.getArchimateElement().eClass().getName();
        if(type == null) {
            return null;
        }
        if(direct.types().contains(type)) {
            return figure;
        }
        if(!direct.through().contains(type) || !generation.removes(type)) {
            return null;
        }
        for(EObject parent = figure.eContainer(); parent instanceof IDiagramModelObject; parent = parent.eContainer()) {
            if(parent instanceof IDiagramModelArchimateObject p && p.getArchimateElement() != null
                    && direct.types().contains(p.getArchimateElement().eClass().getName())) {
                return p;
            }
        }
        return null;
    }

    private static String name(IDiagramModelArchimateObject figure) {
        String name = figure.getArchimateElement().getName();
        return name == null || name.isBlank() ? figure.getArchimateElement().eClass().getName() : name;
    }

    /** Takes the removed elements out of the container (deepest first); returns how many. */
    private static int filter(IDiagramModelContainer container, Generation generation, Set<EObject> selected) {
        int removed = 0;
        for(IDiagramModelObject child : new ArrayList<>(container.getChildren())) {
            if(child instanceof IDiagramModelContainer inner) {
                removed += filter(inner, generation, selected);
            }
            boolean ruled = child instanceof IDiagramModelArchimateObject o && o.getArchimateElement() != null
                    && generation.leavesOut(o.getArchimateElement());
            if(ruled || !selected.isEmpty() && !selected.contains(child)) {
                IDiagramModelObject object = child;
                dropConnections(object);
                int index = container.getChildren().indexOf(object);
                IBounds at = object.getBounds();
                List<IDiagramModelObject> nested = object instanceof IDiagramModelContainer c ? new ArrayList<>(c.getChildren()) : List.of();
                container.getChildren().remove(object);
                for(IDiagramModelObject kept : nested) {
                    IBounds b = kept.getBounds();
                    kept.setBounds(at.getX() + b.getX(), at.getY() + b.getY(), b.getWidth(), b.getHeight());
                    container.getChildren().add(Math.min(index++, container.getChildren().size()), kept);
                }
                removed++;
            }
        }
        return removed;
    }

    /** Removes the connections to and from the object, and those attached to them. */
    private static void dropConnections(IConnectable connectable) {
        for(IDiagramModelConnection connection : List.copyOf(connectable.getTargetConnections())) {
            dropConnections(connection);
            connection.getSource().getSourceConnections().remove(connection);
            connectable.getTargetConnections().remove(connection);
        }
        for(IDiagramModelConnection connection : List.copyOf(connectable.getSourceConnections())) {
            dropConnections(connection);
            connection.getTarget().getTargetConnections().remove(connection);
            connectable.getSourceConnections().remove(connection);
        }
    }
}
