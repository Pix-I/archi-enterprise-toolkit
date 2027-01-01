package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IConnectable;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IIdentifier;
import com.archimatetool.model.util.UUIDFactory;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.ApplicationPattern;

/**
 * Applies an application pattern (template = application-pattern) to an application service
 * drawn on a view: the pattern's {source} is the service, and every other element drawn on the
 * pattern is found in the model (by type and name, {source} in it replaced by the service's
 * name) or created, with the pattern's relationships between them. The new figures go in a row
 * below the view, under the service; the service's figure stays where it is.
 * <p>
 * The pattern's <em>applications</em> are its elements realizing {source} (else those linked to
 * it, else all of them). When another service is connected to the matched service on the view,
 * {@link #linkApplications} links their applications with a relationship of the same type, in
 * the same direction: the matched service's side becomes the application its pattern made.
 * <p>
 * Used by Generate (connect with "applicationPatterns", on a view not yet in the model: its
 * figures are drawn straight away) and by Suggest application patterns on a view (live: every
 * change, figures included, is an edit of one undoable command). Model changes are always edits.
 */
final class ApplicationPatternApply {

    /** The score a service's name must reach for Generate to apply the closest pattern. */
    static final double MIN_SCORE = 0.35;
    private static final IArchimateFactory F = IArchimateFactory.eINSTANCE;
    private static final int GAP = 40;

    /** Draws a new figure of the element on the view, under the anchor (the nth one for it), and returns it. */
    interface Placer {
        IDiagramModelArchimateObject place(IArchimateElement element, IDiagramModelArchimateObject anchor, int n, int width, int height);
    }

    /** The pattern chosen for a service: one the service follows (accepted), or the best by name. channel: the access channels both are for, or "". */
    record Choice(ApplicationPattern pattern, double score, boolean accepted, String channel) {

        String why() {
            return accepted ? "the service follows it" : String.format(Locale.ROOT, "its name matched, score %.2f", score)
                    + (channel.isEmpty() ? "" : ", for the access channel " + channel);
        }
    }

    private final IArchimateDiagramModel view;
    private final IArchimateModel model;
    private final boolean live;
    private final Placer placer;
    final List<EditsCommand.Edit> edits;
    final List<String> created;
    final List<String> notes;
    /** Elements created by this run (shared with Generate's connect), by "type/normalised name". */
    final Map<String, IArchimateElement> made;
    /** Both ends of every relationship created here (Generate's setOnLinked). */
    final Set<IArchimateElement> newEnds;
    /** "Pattern on "service" (why)" for each pattern applied. */
    final List<String> applied = new ArrayList<>();
    /** The names of the patterns applied, each once, in order. */
    final java.util.Set<String> names = new java.util.LinkedHashSet<>();

    /** Figures added by edits not run yet (live), by element. */
    private final Map<IArchimateElement, IDiagramModelArchimateObject> planned = new HashMap<>();
    /** Connections drawn by edits not run yet (live): "relationship id/from/to". */
    private final Set<String> plannedConnections = new HashSet<>();
    /** Relationships created here, by "type/from/to". */
    private final Map<String, IArchimateRelationship> madeLinks = new HashMap<>();
    /** The live row below the view (-1 until the first figure of an apply), and the x ranges used in it. */
    private int rowY = -1;
    private final List<int[]> row = new ArrayList<>();

    /** For Generate: the view isn't in the model yet; the lists are Generate's own. */
    ApplicationPatternApply(IArchimateDiagramModel view, IArchimateModel model, Placer placer, List<EditsCommand.Edit> edits,
            List<String> created, List<String> notes, Map<String, IArchimateElement> made, Set<IArchimateElement> newEnds) {
        this.view = view;
        this.model = model;
        this.live = false;
        this.placer = placer;
        this.edits = edits;
        this.created = created;
        this.notes = notes;
        this.made = made;
        this.newEnds = newEnds;
    }

    /** For a view of the model (live): every change is an edit. */
    ApplicationPatternApply(IArchimateDiagramModel view) {
        this(view.getArchimateModel(), view);
    }

    /** For a model (live), drawing on its view; without a view (null), only the model is changed. */
    ApplicationPatternApply(IArchimateModel model, IArchimateDiagramModel view) {
        this.view = view;
        this.model = model;
        this.live = true;
        this.placer = null;
        this.edits = new ArrayList<>();
        this.created = new ArrayList<>();
        this.notes = new ArrayList<>();
        this.made = new HashMap<>();
        this.newEnds = new LinkedHashSet<>();
    }

    /**
     * The pattern for the service: the one it follows (an association to a grouping with the
     * application-pattern property, as Accept makes), else the closest to its name, among
     * those for its access channel, when it scores at least minScore; null when none.
     */
    static Choice choose(IArchimateElement service, PatternSuggestions.Settings settings, double minScore) {
        ApplicationPattern followed = followed(service, settings.patterns());
        if(followed != null) {
            return new Choice(followed, 1, true, "");
        }
        String name = service.getName() == null ? "" : service.getName().strip();
        if(name.isEmpty()) {
            return null;
        }
        PatternMatcher.Result<ApplicationPattern> result = settings.suggest(name, service, 1);
        if(!result.suggestions().isEmpty() && result.suggestions().get(0).score() >= minScore) {
            return new Choice(result.suggestions().get(0).document(), result.suggestions().get(0).score(), false,
                    PatternSuggestions.channelOf(service).isEmpty() ? "" : settings.channel(result.suggestions().get(0).document()));
        }
        return null;
    }

    /** The application pattern the service follows (Suggest's Accept), or null. */
    static ApplicationPattern followed(IArchimateElement service, List<ApplicationPattern> patterns) {
        for(IArchimateRelationship relationship : service.getSourceRelationships()) {
            if(relationship.eClass() != IArchimatePackage.Literals.ASSOCIATION_RELATIONSHIP || relationship.eContainer() == null
                    || !(relationship.getTarget() instanceof IArchimateElement grouping) || grouping.eClass() != IArchimatePackage.Literals.GROUPING) {
                continue;
            }
            String value = PatternApply.Ends.value(grouping, PatternSuggestions.PROPERTY);
            if(value == null) {
                continue;
            }
            for(String wanted : new String[] {value, grouping.getName()}) {
                for(ApplicationPattern pattern : patterns) {
                    if(wanted != null && TemplateViews.normalize(pattern.name()).equals(TemplateViews.normalize(wanted))) {
                        return pattern;
                    }
                }
            }
        }
        return null;
    }

    /**
     * Applies the pattern to the service drawn as serviceFigure. copy: properties a created
     * element takes from the service (when the pattern gives it none). Returns the pattern's
     * applications in the model (empty when nothing could be applied: a note says why).
     */
    List<IArchimateElement> apply(IArchimateElement service, IDiagramModelArchimateObject serviceFigure, ApplicationPattern pattern,
            IDiagramModelContainer template, List<String> copy, String why) {
        PatternApply.Ends ends = new PatternApply.Ends(name(service), "", service, null);
        Map<IArchimateConcept, IArchimateConcept> concepts = new HashMap<>();
        IArchimateElement source = null;
        for(var it = template.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject object && object.getArchimateElement() != null
                    && !concepts.containsKey(object.getArchimateElement())) {
                IArchimateElement e = object.getArchimateElement();
                if(TemplateViews.isSourceName(name(e))) {
                    source = e;
                    concepts.put(e, service);
                }
                else if(!TemplateViews.isTargetName(name(e))) {
                    concepts.put(e, elementFor(e, ends, service, copy));
                }
            }
        }
        if(source == null) {
            notes.add("The application pattern \"" + pattern.name() + "\" has no {source}: it was not applied to \"" + name(service) + "\".");
            return List.of();
        }

        // the relationships drawn on the pattern
        Set<IArchimateRelationship> fresh = new HashSet<>();
        for(var it = template.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateConnection connection && connection.getArchimateRelationship() != null
                    && !concepts.containsKey(connection.getArchimateRelationship())) {
                IArchimateRelationship r = connection.getArchimateRelationship();
                IArchimateConcept from = concepts.get(r.getSource());
                IArchimateConcept to = concepts.get(r.getTarget());
                if(from == null || to == null) {
                    concepts.put(r, null);
                    continue;
                }
                IArchimateRelationship found = existing(r.eClass(), from, to);
                if(found == null) {
                    if(!RelationshipMigration.rules.allowed(from, to, r.eClass())) {
                        notes.add("\"" + pattern.name() + "\" on \"" + name(service) + "\": ArchiMate doesn't allow " + RelationshipMigration.name(r.eClass())
                                + " from " + from.eClass().getName() + " to " + to.eClass().getName() + ", so it was left out.");
                        concepts.put(r, null);
                        continue;
                    }
                    found = (IArchimateRelationship)PatternApply.copyLook(r, ends);
                    addRelationship(found, from, to);
                    fresh.add(found);
                }
                concepts.put(r, found);
            }
        }

        // the figures: a row below the view, under the service
        newRow();
        Map<IConnectable, IConnectable> objects = new HashMap<>();
        int n = 0;
        for(var it = template.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject object && object.getArchimateElement() == source) {
                objects.put(object, serviceFigure);
            }
        }
        for(IDiagramModelObject child : template.getChildren()) {
            if(!(child instanceof IDiagramModelArchimateObject object) || object.getArchimateElement() == source
                    || !(concepts.get(object.getArchimateElement()) instanceof IArchimateElement element)) {
                continue;
            }
            IDiagramModelArchimateObject already = object.getChildren().isEmpty() ? figureOf(element) : null;
            if(already != null) {
                objects.put(object, already);
                continue;
            }
            IBounds b = object.getBounds();
            IDiagramModelArchimateObject figure = place(element, serviceFigure, n++, b.getWidth() > 0 ? b.getWidth() : 120,
                    b.getHeight() > 0 ? b.getHeight() : PatternApply.HEIGHT);
            objects.put(object, figure);
            nest(object, figure, source, concepts, objects, ends);
        }
        for(var it = template.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateConnection connection && concepts.get(connection.getArchimateRelationship()) instanceof IArchimateRelationship r) {
                IConnectable from = objects.get(connection.getSource());
                IConnectable to = objects.get(connection.getTarget());
                if(from != null && to != null) {
                    draw(r, from, to, fresh.contains(r));
                }
            }
        }

        // the applications: what realizes {source}, else what is linked to it, else everything the pattern adds
        Set<IArchimateElement> realizing = new LinkedHashSet<>();
        Set<IArchimateElement> linked = new LinkedHashSet<>();
        for(var it = template.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateConnection connection && connection.getArchimateRelationship() != null) {
                IArchimateRelationship r = connection.getArchimateRelationship();
                IArchimateConcept other = r.getTarget() == source ? r.getSource() : r.getSource() == source ? r.getTarget() : null;
                if(other != null && concepts.get(other) instanceof IArchimateElement e && e != service) {
                    linked.add(e);
                    if(r.getTarget() == source && r.eClass() == IArchimatePackage.Literals.REALIZATION_RELATIONSHIP) {
                        realizing.add(e);
                    }
                }
            }
        }
        List<IArchimateElement> applications = new ArrayList<>(!realizing.isEmpty() ? realizing : linked);
        if(applications.isEmpty()) {
            for(IArchimateConcept concept : concepts.values()) {
                if(concept instanceof IArchimateElement e && e != service && !applications.contains(e)) {
                    applications.add(e);
                }
            }
        }
        applied.add(pattern.name() + " on \"" + name(service) + "\"" + (why == null ? "" : " (" + why + ")"));
        names.add(pattern.name());
        return applications;
    }

    /**
     * Links the applications of the two ends of a relationship drawn between two services, with
     * a relationship of its type and direction: an existing one is drawn, else one is created
     * (a note when ArchiMate doesn't allow it). Both applications must be drawn on the view.
     */
    void linkApplications(IArchimateRelationship between, List<IArchimateElement> fromApplications, List<IArchimateElement> toApplications) {
        EClass type = between.eClass();
        for(IArchimateElement from : fromApplications) {
            for(IArchimateElement to : toApplications) {
                IDiagramModelArchimateObject fromFigure = figureOf(from);
                IDiagramModelArchimateObject toFigure = figureOf(to);
                if(from == to || fromFigure == null || toFigure == null) {
                    continue;
                }
                IArchimateRelationship found = existing(type, from, to);
                if(found != null) {
                    draw(found, fromFigure, toFigure, madeLinks.containsValue(found));
                    continue;
                }
                if(!RelationshipMigration.rules.allowed(from, to, type)) {
                    notes.add("\"" + name(from) + "\" was not linked to \"" + name(to) + "\" (as \"" + name(between.getSource()) + "\" to \""
                            + name(between.getTarget()) + "\"): ArchiMate doesn't allow " + RelationshipMigration.name(type)
                            + " from " + from.eClass().getName() + " to " + to.eClass().getName() + ".");
                    continue;
                }
                IArchimateRelationship relationship = (IArchimateRelationship)F.create(type);
                id(relationship);
                relationship.setName(between.getName());
                addRelationship(relationship, from, to);
                draw(relationship, fromFigure, toFigure, true);
                notes.add("\"" + name(from) + "\" " + RelationshipMigration.name(type) + " \"" + name(to) + "\" added, for \""
                        + name(between.getSource()) + "\" to \"" + name(between.getTarget()) + "\".");
            }
        }
    }

    /** The applications realizing the service that are drawn on the view (live: Suggest on a view). */
    List<IArchimateElement> drawnRealizations(IArchimateElement service) {
        List<IArchimateElement> result = new ArrayList<>();
        for(IArchimateRelationship r : service.getTargetRelationships()) {
            if(r.eClass() == IArchimatePackage.Literals.REALIZATION_RELATIONSHIP && r.eContainer() != null
                    && r.getSource() instanceof IArchimateElement e && figureOf(e) != null && !result.contains(e)) {
                result.add(e);
            }
        }
        return result;
    }

    /** Draws a new service on a live view, in a row below everything (Suggest on a view, for a typed service). */
    IDiagramModelArchimateObject placeService(IArchimateElement service) {
        newRow();
        return place(service, null, 0, 120, PatternApply.HEIGHT);
    }

    /** The next figures drawn go in a new row, below everything on the view (live). */
    void newRow() {
        rowY = -1;
        row.clear();
    }

    /** The relationship of the type from one to the other: the model's, else a new one; null, with a note, when ArchiMate doesn't allow it. */
    IArchimateRelationship link(EClass type, IArchimateElement from, IArchimateElement to) {
        IArchimateRelationship found = existing(type, from, to);
        if(found != null) {
            return found;
        }
        if(!RelationshipMigration.rules.allowed(from, to, type)) {
            notes.add("\"" + name(from) + "\" was not linked to \"" + name(to) + "\": ArchiMate doesn't allow " + RelationshipMigration.name(type)
                    + " from " + from.eClass().getName() + " to " + to.eClass().getName() + ".");
            return null;
        }
        IArchimateRelationship relationship = (IArchimateRelationship)F.create(type);
        id(relationship);
        addRelationship(relationship, from, to);
        return relationship;
    }

    /** Draws the relationship between the figures of its ends (live), unless it is already drawn between them. */
    void drawLink(IArchimateRelationship relationship, IDiagramModelArchimateObject from, IDiagramModelArchimateObject to) {
        draw(relationship, from, to, true);
    }

    /** The relationships drawn on the view between the element and another element of the type (its, either way). */
    List<IArchimateRelationship> drawnLinks(IArchimateElement element, EClass otherType) {
        List<IArchimateRelationship> result = new ArrayList<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateConnection c && c.getArchimateRelationship() != null) {
                IArchimateRelationship r = c.getArchimateRelationship();
                IArchimateConcept other = r.getSource() == element ? r.getTarget() : r.getTarget() == element ? r.getSource() : null;
                if(other != null && other != element && other.eClass() == otherType && !result.contains(r)) {
                    result.add(r);
                }
            }
        }
        return result;
    }

    /** The figure showing the element on the view (or planned on it), or null. */
    IDiagramModelArchimateObject figureOf(IArchimateElement element) {
        IDiagramModelArchimateObject figure = planned.get(element);
        if(figure != null) {
            return figure;
        }
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject f && f.getArchimateElement() == element) {
                return f;
            }
        }
        return null;
    }

    /** Draws the template's nested figures inside the new figure (the {source} is left where it is). */
    private void nest(IDiagramModelArchimateObject object, IDiagramModelArchimateObject figure, IArchimateElement source,
            Map<IArchimateConcept, IArchimateConcept> concepts, Map<IConnectable, IConnectable> objects, PatternApply.Ends ends) {
        for(IDiagramModelObject child : object.getChildren()) {
            if(child instanceof IDiagramModelArchimateObject inner && inner.getArchimateElement() != source
                    && concepts.get(inner.getArchimateElement()) instanceof IArchimateElement element) {
                IDiagramModelArchimateObject copy = (IDiagramModelArchimateObject)PatternApply.copyLook(inner, ends);
                copy.setArchimateElement(element);
                IBounds b = inner.getBounds();
                copy.setBounds(b.getX(), b.getY(), b.getWidth(), b.getHeight());
                figure.getChildren().add(copy);
                planned.putIfAbsent(element, copy);
                objects.put(inner, copy);
                nest(inner, copy, source, concepts, objects, ends);
            }
        }
    }

    /** Draws a new figure of the element in the current row, the nth one under the anchor (null: from the left). */
    IDiagramModelArchimateObject place(IArchimateElement element, IDiagramModelArchimateObject anchor, int n, int w, int h) {
        if(!live) {
            return placer.place(element, anchor, n, w, h);
        }
        if(rowY < 0) {
            int bottom = 0;
            for(var it = view.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelObject object) {
                    bottom = Math.max(bottom, absolute(object)[1] + height(object.getBounds()));
                }
            }
            for(IDiagramModelArchimateObject figure : planned.values()) {
                if(figure.eContainer() == null || figure.eContainer() == view) {
                    bottom = Math.max(bottom, figure.getBounds().getY() + height(figure.getBounds()));
                }
            }
            rowY = bottom + 2 * GAP;
        }
        int x = (anchor == null ? 20 : absolute(anchor)[0]) + n * (w + 20);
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
        row.add(new int[] {x, x + w});
        IDiagramModelArchimateObject figure = F.createDiagramModelArchimateObject();
        figure.setArchimateElement(element);
        figure.setBounds(x, rowY, w, h);
        id(figure);
        edits.add(new EditsCommand.Edit(() -> view.getChildren().add(figure), () -> view.getChildren().remove(figure)));
        planned.put(element, figure);
        return figure;
    }

    /** The model's element of the template element's type and filled name, one created here, or a new one. */
    private IArchimateElement elementFor(IArchimateElement templateElement, PatternApply.Ends ends, IArchimateElement service, List<String> copy) {
        String filled = ends.fill(templateElement.getName()).strip();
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
        for(String k : copy == null ? List.<String>of() : copy) {
            String value = PatternApply.Ends.value(service, k);
            if(value != null && !value.isBlank() && PatternApply.Ends.value(add, k) == null) {
                add.getProperties().add(F.createProperty(k, value));
            }
        }
        IFolder folder = model.getDefaultFolderForObject(add);
        edits.add(new EditsCommand.Edit(() -> folder.getElements().add(add), () -> folder.getElements().remove(add)));
        made.put(key, add);
        created.add(filled);
        return add;
    }

    private void addRelationship(IArchimateRelationship relationship, IArchimateConcept from, IArchimateConcept to) {
        IFolder folder = model.getDefaultFolderForObject(relationship);
        edits.add(new EditsCommand.Edit(() -> {
            folder.getElements().add(relationship);
            relationship.connect(from, to);
        }, () -> {
            relationship.disconnect();
            folder.getElements().remove(relationship);
        }));
        madeLinks.put(linkKey(relationship.eClass(), from, to), relationship);
        if(from instanceof IArchimateElement a) {
            newEnds.add(a);
        }
        if(to instanceof IArchimateElement b) {
            newEnds.add(b);
        }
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

    /**
     * Draws the relationship between the figures unless it already is. A new relationship's
     * connection (or any on a live view) is hooked up by an edit: hooking it up connects the
     * relationship, which must wait for the command.
     */
    private void draw(IArchimateRelationship relationship, IConnectable from, IConnectable to, boolean isNew) {
        String key = System.identityHashCode(relationship) + "/" + System.identityHashCode(from) + "/" + System.identityHashCode(to);
        if(plannedConnections.contains(key)) {
            return;
        }
        for(IDiagramModelConnection c : from.getSourceConnections()) {
            if(c instanceof IDiagramModelArchimateConnection a && a.getArchimateRelationship() == relationship && c.getTarget() == to) {
                return;
            }
        }
        plannedConnections.add(key);
        IDiagramModelArchimateConnection connection = F.createDiagramModelArchimateConnection();
        connection.setArchimateRelationship(relationship);
        id(connection);
        if(isNew || live) {
            edits.add(EditsCommand.connect(connection, from, to));
        }
        else {
            connection.connect(from, to);
        }
    }

    private static int[] absolute(IDiagramModelObject object) {
        int x = 0;
        int y = 0;
        for(EObject o = object; o instanceof IDiagramModelObject d; o = o.eContainer()) {
            x += d.getBounds().getX();
            y += d.getBounds().getY();
        }
        return new int[] {x, y};
    }

    private static int height(IBounds b) {
        return b.getHeight() > 0 ? b.getHeight() : PatternApply.HEIGHT;
    }

    private static String name(IArchimateConcept concept) {
        return concept.getName() == null ? "" : concept.getName().strip();
    }

    private static void id(IIdentifier object) {
        if(object.getId() == null) {
            UUIDFactory.generateNewID(object);
        }
    }
}
