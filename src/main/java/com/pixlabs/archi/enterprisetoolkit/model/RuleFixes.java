package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IConnectable;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IIdentifier;
import com.archimatetool.model.IProfile;
import com.archimatetool.model.IProperty;
import com.archimatetool.model.util.UUIDFactory;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.Fix;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.FixType;

/**
 * Applies the fix of a broken connection rule (see rules.md). Each fix is planned as
 * one {@link EditsCommand}, so Edit > Undo reverts it:
 * <ul>
 * <li>Remove: the relationship leaves the model and every view.</li>
 * <li>Update property: sets a property of the source or target element (the value is
 *     asked from the user, starting from the rule's value).</li>
 * <li>Update relationship: the relationship is replaced by one of the rule's type, with
 *     the same ends, name, documentation and properties, on every view it is drawn on.</li>
 * <li>Create object: an element is put between the two ends, with a relationship to each
 *     end. The relationship is moved to it: the side that keeps its type (the source side
 *     when both or neither do) keeps its name, documentation and properties. The element is reused when the model already has
 *     one of that type and name, and so is a relationship that is already there. On
 *     each view, the element is drawn between the two ends.</li>
 * <li>Change type (element rules): the element becomes one of another type, with its id,
 *     name, documentation, properties, relationships and figures on the views.</li>
 * </ul>
 * A new relationship goes in the direction ArchiMate allows (first from source to
 * target); when neither direction is allowed, it becomes an Association and the
 * result says so.
 */
final class RuleFixes {

    private RuleFixes() {
    }

    /** A fix that can't be applied, with the reason for the user. */
    static final class FixException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        FixException(String message) {
            super(message);
        }
    }

    /** The command to run, and what it does in words. */
    record Planned(EditsCommand command, String done) {
    }

    private static final IArchimatePackage P = IArchimatePackage.eINSTANCE;
    private static final IArchimateFactory F = IArchimateFactory.eINSTANCE;
    private static final int WIDTH = 120, HEIGHT = 55;

    /** What the fix will do, for the Fix button's tooltip and the confirmation. */
    static String describe(IArchimateRelationship relationship, Fix fix) {
        return switch(fix.type()) {
            case REMOVE -> "Remove this " + type(relationship.eClass()) + " relationship from the model and every view.";
            case UPDATE_PROPERTY -> "Set the property \"" + fix.key() + "\" of "
                    + String.join(" and ", propertyElements(relationship, fix).stream().map(RuleFixes::label).toList())
                    + (fix.value() == null ? "" : " (proposed: \"" + fix.value() + "\")") + ".";
            case UPDATE_RELATIONSHIP -> "Change this " + type(relationship.eClass()) + " relationship to "
                    + type(P.getEClassifier(fix.relationship())) + ".";
            case CREATE_OBJECT -> "Put the " + type(P.getEClassifier(fix.elementType())) + " \"" + objectName(relationship, fix)
                    + "\" between " + label(relationship.getSource()) + " and " + label(relationship.getTarget())
                    + ", and move the relationship to it.";
            case CHANGE_TYPE -> "Change type is a fix for element rules.";
        };
    }

    /** What an element rule's fix will do, for the Fix button's tooltip. */
    static String describe(IArchimateElement element, Fix fix) {
        return "Change " + label(element) + " to " + article(type(P.getEClassifier(fix.elementType())))
                + ", keeping its name, documentation, properties and relationships, on every view.";
    }

    /** Plans an element rule's fix. Throws FixException when it can't be applied. */
    static Planned plan(IArchimateElement element, Fix fix) {
        if(element.getArchimateModel() == null) {
            throw new FixException("This element is no longer in the model.");
        }
        if(fix.type() != FixType.CHANGE_TYPE) {
            throw new FixException("This fix is only for connection rules.");
        }
        return changeType(element, (EClass)P.getEClassifier(fix.elementType()));
    }

    /** The elements an Update property fix changes: the source, the target, or both. */
    static List<IArchimateConcept> propertyElements(IArchimateRelationship relationship, Fix fix) {
        return switch(fix.element() == null ? "source" : fix.element()) {
            case "target" -> List.of(relationship.getTarget());
            case "both" -> List.of(relationship.getSource(), relationship.getTarget());
            default -> List.of(relationship.getSource());
        };
    }

    /**
     * The current value of the property an Update property fix changes, or null when it has
     * none; with both ends, their values joined with " / " when they differ.
     */
    static String currentValue(IArchimateRelationship relationship, Fix fix) {
        List<String> values = new ArrayList<>();
        for(IArchimateConcept element : propertyElements(relationship, fix)) {
            String value = null;
            for(IProperty property : element.getProperties()) {
                if(Objects.equals(property.getKey(), fix.key())) {
                    value = property.getValue();
                    break;
                }
            }
            values.add(value == null ? "(none)" : value);
        }
        List<String> distinct = values.stream().distinct().toList();
        return distinct.equals(List.of("(none)")) ? null : String.join(" / ", distinct);
    }

    /**
     * Plans the fix. value is the property value for Update property (ignored otherwise).
     * Throws FixException when the fix can't be applied.
     */
    static Planned plan(IArchimateRelationship relationship, Fix fix, String value) {
        if(relationship.getArchimateModel() == null) {
            throw new FixException("This relationship is no longer in the model.");
        }
        return switch(fix.type()) {
            case REMOVE -> remove(relationship);
            case UPDATE_PROPERTY -> updateProperty(relationship, fix, value);
            case UPDATE_RELATIONSHIP -> updateRelationship(relationship, (EClass)P.getEClassifier(fix.relationship()));
            case CREATE_OBJECT -> createObject(relationship, fix);
            case CHANGE_TYPE -> throw new FixException("Change type is a fix for element rules.");
        };
    }

    // ---------------------------------------------------------------- the fixes

    private static Planned remove(IArchimateRelationship relationship) {
        noRelationshipsOn(relationship, "removed");
        List<EditsCommand.Edit> edits = new ArrayList<>();
        removeEdits(relationship, edits);
        return new Planned(new EditsCommand("Remove relationship", edits),
                "Removed the " + type(relationship.eClass()) + " relationship " + ends(relationship) + ".");
    }

    private static Planned updateProperty(IArchimateRelationship relationship, Fix fix, String value) {
        String newValue = value == null ? "" : value;
        List<EditsCommand.Edit> edits = new ArrayList<>();
        List<IArchimateConcept> elements = propertyElements(relationship, fix);
        for(IArchimateConcept element : elements) {
            IProperty existing = null;
            for(IProperty property : element.getProperties()) {
                if(Objects.equals(property.getKey(), fix.key())) {
                    existing = property;
                    break;
                }
            }
            if(existing != null) {
                IProperty property = existing;
                String old = property.getValue();
                edits.add(new EditsCommand.Edit(() -> property.setValue(newValue), () -> property.setValue(old)));
            }
            else {
                IProperty property = F.createProperty(fix.key(), newValue);
                edits.add(new EditsCommand.Edit(() -> element.getProperties().add(property), () -> element.getProperties().remove(property)));
            }
        }
        // Setting the status, as Set status does: the status notes follow, in the same undo step
        if(fix.key().equals(StatusProperty.get().propertyName())
                && com.pixlabs.archi.enterprisetoolkit.Features.isEnabled(com.pixlabs.archi.enterprisetoolkit.Features.Feature.STATUS_NOTES)) {
            edits.addAll(com.pixlabs.archi.enterprisetoolkit.visuals.StatusNotes.load().editsFor(elements, newValue.isEmpty() ? null : newValue));
        }
        return new Planned(new EditsCommand("Update property " + fix.key(), edits),
                "Set \"" + fix.key() + "\" of " + String.join(" and ", elements.stream().map(RuleFixes::label).toList()) + " to \"" + newValue + "\".");
    }

    private static Planned updateRelationship(IArchimateRelationship relationship, EClass type) {
        if(type == relationship.eClass()) {
            throw new FixException("The relationship is already " + article(type(type)) + " relationship.");
        }
        if(!allowed(relationship.getSource(), relationship.getTarget(), type)) {
            throw new FixException("ArchiMate doesn't allow " + article(type(type)) + " relationship from " + label(relationship.getSource())
                    + " to " + label(relationship.getTarget()) + ". Change the fix in the rules file.");
        }
        noRelationshipsOn(relationship, "changed");
        List<EditsCommand.Edit> edits = new ArrayList<>();
        IArchimateRelationship copy = copy(relationship, type);
        addRelationship(edits, folder(relationship), copy, relationship.getSource(), relationship.getTarget());
        for(IDiagramModelArchimateConnection connection : relationship.getReferencingDiagramConnections()) {
            edits.add(new EditsCommand.Edit(() -> connection.setArchimateRelationship(copy), () -> connection.setArchimateRelationship(relationship)));
        }
        removeRelationship(edits, relationship);
        return new Planned(new EditsCommand("Update relationship", edits),
                "Changed the " + type(relationship.eClass()) + " relationship " + ends(relationship) + " to " + type(type) + ".");
    }

    private static Planned createObject(IArchimateRelationship relationship, Fix fix) {
        noRelationshipsOn(relationship, "moved");
        IArchimateModel model = relationship.getArchimateModel();
        IArchimateConcept source = relationship.getSource();
        IArchimateConcept target = relationship.getTarget();
        EClass elementType = (EClass)P.getEClassifier(fix.elementType());
        String name = objectName(relationship, fix);
        List<EditsCommand.Edit> edits = new ArrayList<>();
        List<String> notes = new ArrayList<>();

        IArchimateElement object = find(model, elementType, name);
        boolean created = object == null;
        if(created) {
            IArchimateElement element = (IArchimateElement)F.create(elementType);
            element.setName(name);
            id(element);
            IFolder folder = model.getDefaultFolderForObject(element);
            edits.add(new EditsCommand.Edit(() -> folder.getElements().add(element), () -> folder.getElements().remove(element)));
            object = element;
        }

        // the two relationships: source - object, and object - target
        EClass firstType = fix.sourceRelationship() == null ? relationship.eClass() : (EClass)P.getEClassifier(fix.sourceRelationship());
        End first = end(source, object, firstType, notes);
        EClass secondType = fix.targetRelationship() == null ? relationship.eClass() : (EClass)P.getEClassifier(fix.targetRelationship());
        End second = end(object, target, secondType, notes);

        // The moved one keeps the relationship's name, documentation and properties: the side that keeps
        // its type (the source side when both or neither do). The other one is reused when it is already there.
        boolean firstMoves = first.type() == relationship.eClass() || second.type() != relationship.eClass();
        End movedEnd = firstMoves ? first : second;
        End otherEnd = firstMoves ? second : first;
        IArchimateRelationship moved = copy(relationship, movedEnd.type());
        addRelationship(edits, folder(relationship), moved, movedEnd.from(), movedEnd.to());
        IArchimateRelationship link = created ? null : existing(otherEnd);
        boolean linkIsNew = link == null;
        if(linkIsNew) {
            link = (IArchimateRelationship)F.create(otherEnd.type());
            id(link);
            addRelationship(edits, folder(relationship), link, otherEnd.from(), otherEnd.to());
        }

        // the views (an element drawn for one connection serves the others on the same view)
        Map<IDiagramModel, IDiagramModelArchimateObject> drawnHere = new HashMap<>();
        for(IDiagramModelArchimateConnection connection : relationship.getReferencingDiagramConnections()) {
            if(connection.getSource() instanceof IDiagramModelArchimateObject sourceObject
                    && connection.getTarget() instanceof IDiagramModelArchimateObject targetObject) {
                IArchimateElement element = object;
                IDiagramModelArchimateObject drawn = drawnHere.computeIfAbsent(connection.getDiagramModel(),
                        view -> drawn(view, element, edits, sourceObject, targetObject));
                Map<IArchimateConcept, IConnectable> at = new HashMap<>();
                at.put(source, sourceObject);
                at.put(target, targetObject);
                at.put(object, drawn);
                draw(edits, connection.getDiagramModel(), moved, at.get(movedEnd.from()), at.get(movedEnd.to()), connection);
                if(linkIsNew || !isDrawn(link, at.get(otherEnd.from()), at.get(otherEnd.to()))) {
                    draw(edits, connection.getDiagramModel(), link, at.get(otherEnd.from()), at.get(otherEnd.to()), null);
                }
            }
        }
        removeRelationship(edits, relationship);

        String done = (created ? "Created" : "Used the existing") + " " + type(elementType) + " \"" + name + "\" between "
                + label(source) + " and " + label(target) + ": " + label(first.from()) + " " + type(first.type()) + " " + label(first.to())
                + ", " + label(second.from()) + " " + type(second.type()) + " " + label(second.to()) + ".";
        for(String note : notes) {
            done += " " + note;
        }
        return new Planned(new EditsCommand("Create " + name, edits), done);
    }

    /**
     * Replaces the element by one of another type, with the same id, name, documentation,
     * properties and features, in the same folder when it suits the new type. Each
     * relationship moves to it, changed to the closest type ArchiMate allows when its own
     * isn't (see {@link RelationshipMigration}), and each figure on the views shows it.
     */
    private static Planned changeType(IArchimateElement element, EClass type) {
        if(type == element.eClass()) {
            throw new FixException(label(element) + " is already " + article(type(type)) + ".");
        }
        IArchimateModel model = element.getArchimateModel();
        IArchimateElement changed = (IArchimateElement)F.create(type);
        for(EAttribute attribute : element.eClass().getEAllAttributes()) {
            if(attribute.isChangeable() && !attribute.isDerived() && !attribute.isTransient()
                    && element.eIsSet(attribute) && type.getEAllAttributes().contains(attribute)) {
                changed.eSet(attribute, element.eGet(attribute)); // the id too: links to the element still find it
            }
        }
        changed.getProperties().addAll(EcoreUtil.copyAll(element.getProperties()));
        changed.getFeatures().addAll(EcoreUtil.copyAll(element.getFeatures()));
        for(IProfile profile : element.getProfiles()) {
            if(type.getName().equals(profile.getConceptType())) {
                changed.getProfiles().add(profile);
            }
        }
        List<EditsCommand.Edit> edits = new ArrayList<>();
        List<String> notes = new ArrayList<>();

        // the folder: the element's own when it is in the new type's top folder, else that top folder
        IFolder home = model.getDefaultFolderForObject(changed);
        IFolder folder = element.eContainer() instanceof IFolder own && topFolder(own) == home ? own : home;
        IFolder oldFolder = (IFolder)element.eContainer();
        int index = oldFolder.getElements().indexOf(element);
        edits.add(new EditsCommand.Edit(() -> {
            oldFolder.getElements().remove(element);
            if(folder == oldFolder) {
                folder.getElements().add(Math.min(index, folder.getElements().size()), changed);
            }
            else {
                folder.getElements().add(changed);
            }
        }, () -> {
            folder.getElements().remove(changed);
            oldFolder.getElements().add(Math.min(index, oldFolder.getElements().size()), element);
        }));

        // the relationships, each once (one from the element to itself is in both lists)
        Set<IArchimateRelationship> relationships = new LinkedHashSet<>(element.getSourceRelationships());
        relationships.addAll(element.getTargetRelationships());
        for(IArchimateRelationship relationship : relationships) {
            IArchimateConcept from = relationship.getSource() == element ? changed : relationship.getSource();
            IArchimateConcept to = relationship.getTarget() == element ? changed : relationship.getTarget();
            EClass relationshipType = RelationshipMigration.type(relationship.eClass(), from, to);
            if(relationshipType == relationship.eClass()) {
                IArchimateConcept oldFrom = relationship.getSource(), oldTo = relationship.getTarget();
                edits.add(new EditsCommand.Edit(() -> {
                    relationship.disconnect();
                    relationship.connect(from, to);
                }, () -> {
                    relationship.disconnect();
                    relationship.connect(oldFrom, oldTo);
                }));
                continue;
            }
            noRelationshipsOn(relationship, "changed");
            IArchimateRelationship copy = copy(relationship, relationshipType);
            addRelationship(edits, folder(relationship), copy, from, to);
            for(IDiagramModelArchimateConnection connection : relationship.getReferencingDiagramConnections()) {
                edits.add(new EditsCommand.Edit(() -> connection.setArchimateRelationship(copy), () -> connection.setArchimateRelationship(relationship)));
            }
            removeRelationship(edits, relationship);
            notes.add("ArchiMate doesn't allow its " + type(relationship.eClass()) + " " + (relationship.getSource() == element ? "to " + label(to) : "from " + label(from))
                    + ", so it became " + article(type(relationshipType)) + ".");
        }

        // the views
        for(var figure : List.copyOf(element.getReferencingDiagramComponents())) {
            if(figure instanceof IDiagramModelArchimateObject object) {
                edits.add(new EditsCommand.Edit(() -> object.setArchimateElement(changed), () -> object.setArchimateElement(element)));
            }
        }

        String done = "Changed " + label(element) + " to " + article(type(type)) + ".";
        for(String note : notes) {
            done += " " + note;
        }
        return new Planned(new EditsCommand("Change type to " + type(type), edits), done);
    }

    /** The model's top folder this folder is in (itself when it is one). */
    private static IFolder topFolder(IFolder folder) {
        IFolder top = folder;
        while(top.eContainer() instanceof IFolder parent) {
            top = parent;
        }
        return top;
    }

    // ---------------------------------------------------------------- helpers

    /** A relationship's type and direction. */
    private record End(IArchimateConcept from, IArchimateConcept to, EClass type) {
    }

    /** The type between a and b, from a to b when allowed, else from b to a, else an Association. */
    private static End end(IArchimateConcept a, IArchimateConcept b, EClass type, List<String> notes) {
        if(allowed(a, b, type)) {
            return new End(a, b, type);
        }
        if(allowed(b, a, type)) {
            return new End(b, a, type);
        }
        notes.add("ArchiMate doesn't allow " + type(type) + " between " + label(a) + " and " + label(b) + ", so an Association was used.");
        return new End(a, b, P.getAssociationRelationship());
    }

    private static boolean allowed(IArchimateConcept source, IArchimateConcept target, EClass type) {
        return RelationshipMigration.rules.allowed(source, target, type);
    }

    /** A relationship of this type and direction that is already in the model. */
    private static IArchimateRelationship existing(End end) {
        for(IArchimateRelationship other : end.from().getSourceRelationships()) {
            if(other.eClass() == end.type() && other.getTarget() == end.to()) {
                return other;
            }
        }
        return null;
    }

    private static IArchimateElement find(IArchimateModel model, EClass type, String name) {
        String wanted = DuplicateNames.normalise(name);
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement element && element.eClass() == type
                    && DuplicateNames.normalise(element.getName()).equals(wanted)) {
                return element;
            }
        }
        return null;
    }

    /** Other relationships connected to this one would be left hanging. */
    private static void noRelationshipsOn(IArchimateRelationship relationship, String what) {
        if(!relationship.getSourceRelationships().isEmpty() || !relationship.getTargetRelationships().isEmpty()) {
            throw new FixException("Other relationships are connected to this relationship, so it can't be " + what
                    + " automatically. Fix it by hand.");
        }
        for(IDiagramModelArchimateConnection connection : relationship.getReferencingDiagramConnections()) {
            if(!connection.getSourceConnections().isEmpty() || !connection.getTargetConnections().isEmpty()) {
                throw new FixException("Connections end on this relationship in the view \"" + connection.getDiagramModel().getName()
                        + "\", so it can't be " + what + " automatically. Fix it by hand.");
            }
        }
    }

    /** Removes the relationship from the model and its connections from the views. */
    private static void removeEdits(IArchimateRelationship relationship, List<EditsCommand.Edit> edits) {
        for(IDiagramModelArchimateConnection connection : relationship.getReferencingDiagramConnections()) {
            edits.add(new EditsCommand.Edit(connection::disconnect, connection::reconnect));
        }
        removeRelationship(edits, relationship);
    }

    private static void removeRelationship(List<EditsCommand.Edit> edits, IArchimateRelationship relationship) {
        IFolder folder = folder(relationship);
        int index = folder.getElements().indexOf(relationship);
        edits.add(new EditsCommand.Edit(() -> {
            relationship.disconnect();
            folder.getElements().remove(relationship);
        }, () -> {
            folder.getElements().add(Math.min(index, folder.getElements().size()), relationship);
            relationship.reconnect();
        }));
    }

    private static void addRelationship(List<EditsCommand.Edit> edits, IFolder folder, IArchimateRelationship relationship,
            IArchimateConcept from, IArchimateConcept to) {
        edits.add(new EditsCommand.Edit(() -> {
            folder.getElements().add(relationship);
            relationship.connect(from, to);
        }, () -> {
            relationship.disconnect();
            folder.getElements().remove(relationship);
        }));
    }

    private static IFolder folder(IArchimateRelationship relationship) {
        return relationship.eContainer() instanceof IFolder folder ? folder
                : relationship.getArchimateModel().getDefaultFolderForObject(relationship);
    }

    /** A copy of the relationship as another type: values the type doesn't have are left out, and so are specializations of the old type. */
    private static IArchimateRelationship copy(IArchimateRelationship relationship, EClass type) {
        IArchimateRelationship copy = (IArchimateRelationship)F.create(type);
        for(EAttribute attribute : relationship.eClass().getEAllAttributes()) {
            if(attribute.isChangeable() && !attribute.isDerived() && !attribute.isTransient() && attribute != P.getIdentifier_Id()
                    && relationship.eIsSet(attribute) && type.getEAllAttributes().contains(attribute)) {
                copy.eSet(attribute, relationship.eGet(attribute));
            }
        }
        copy.getProperties().addAll(EcoreUtil.copyAll(relationship.getProperties()));
        copy.getFeatures().addAll(EcoreUtil.copyAll(relationship.getFeatures()));
        for(IProfile profile : relationship.getProfiles()) {
            if(type.getName().equals(profile.getConceptType())) {
                copy.getProfiles().add(profile);
            }
        }
        UUIDFactory.generateNewID(copy);
        return copy;
    }

    private static void id(IIdentifier object) {
        if(object.getId() == null) {
            UUIDFactory.generateNewID(object);
        }
    }

    /** The element on the view: already there, or drawn between the two ends. */
    private static IDiagramModelArchimateObject drawn(IDiagramModel view, IArchimateElement element, List<EditsCommand.Edit> edits,
            IDiagramModelArchimateObject source, IDiagramModelArchimateObject target) {
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject object && object.getArchimateElement() == element) {
                return object;
            }
        }
        IDiagramModelArchimateObject object = F.createDiagramModelArchimateObject();
        object.setArchimateElement(element);
        id(object);
        IDiagramModelContainer container = (IDiagramModelContainer)target.eContainer();
        IBounds t = target.getBounds();
        IBounds bounds;
        if(source.eContainer() == container) {
            IBounds s = source.getBounds();
            int x = (centre(s.getX(), s.getWidth(), WIDTH) + centre(t.getX(), t.getWidth(), WIDTH)) / 2 - WIDTH / 2;
            int y = (centre(s.getY(), s.getHeight(), HEIGHT) + centre(t.getY(), t.getHeight(), HEIGHT)) / 2 - HEIGHT / 2;
            bounds = F.createBounds(x, y, WIDTH, HEIGHT);
        }
        else {
            bounds = F.createBounds(t.getX(), t.getY() + size(t.getHeight(), HEIGHT) + 40, WIDTH, HEIGHT);
        }
        object.setBounds(bounds);
        edits.add(new EditsCommand.Edit(() -> container.getChildren().add(object), () -> container.getChildren().remove(object)));
        return object;
    }

    private static int size(int size, int fallback) {
        return size > 0 ? size : fallback;
    }

    private static int centre(int position, int size, int fallback) {
        return position + size(size, fallback) / 2;
    }

    /** Draws the relationship between two objects; replacing takes the place of that connection (its look is kept). */
    private static void draw(List<EditsCommand.Edit> edits, IDiagramModel view, IArchimateRelationship relationship,
            IConnectable from, IConnectable to, IDiagramModelArchimateConnection replacing) {
        IDiagramModelArchimateConnection connection;
        if(replacing != null) {
            connection = EcoreUtil.copy(replacing);
            connection.getBendpoints().clear();
            connection.getSourceConnections().clear();
            connection.getTargetConnections().clear();
            UUIDFactory.generateNewID(connection);
            edits.add(new EditsCommand.Edit(replacing::disconnect, replacing::reconnect));
        }
        else {
            connection = F.createDiagramModelArchimateConnection();
            id(connection);
        }
        connection.setArchimateRelationship(relationship);
        edits.add(new EditsCommand.Edit(() -> connection.connect(from, to), connection::disconnect));
    }

    private static boolean isDrawn(IArchimateRelationship relationship, IConnectable from, IConnectable to) {
        for(IDiagramModelConnection connection : from.getSourceConnections()) {
            if(connection instanceof IDiagramModelArchimateConnection c && c.getArchimateRelationship() == relationship && c.getTarget() == to) {
                return true;
            }
        }
        return false;
    }

    static String objectName(IArchimateRelationship relationship, Fix fix) {
        return fix.name().replace("{source}", plain(relationship.getSource())).replace("{target}", plain(relationship.getTarget()));
    }

    private static String plain(IArchimateConcept concept) {
        return concept.getName() == null ? "" : concept.getName().trim();
    }

    /** "Application Service" for ApplicationService, "Serving" for ServingRelationship. */
    static String type(EObject eClass) {
        String name = ((EClass)eClass).getName().replaceFirst("Relationship$", "");
        return name.replaceAll("([a-z])([A-Z])", "$1 $2");
    }

    private static String article(String word) {
        return ("AEIOU".indexOf(word.charAt(0)) >= 0 ? "an " : "a ") + word;
    }

    static String label(IArchimateConcept concept) {
        String name = plain(concept);
        return (name.isEmpty() ? "(no name)" : "\"" + name + "\"") + " (" + type(concept.eClass()) + ")";
    }

    private static String ends(IArchimateRelationship relationship) {
        return "from " + label(relationship.getSource()) + " to " + label(relationship.getTarget());
    }
}
