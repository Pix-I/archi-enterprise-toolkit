package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.util.EcoreUtil;

import com.archimatetool.editor.model.IArchiveManager;
import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IConnectable;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelImageProvider;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IDiagramModelReference;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IIdentifier;
import com.archimatetool.model.IProfile;
import com.archimatetool.model.IProfiles;
import com.archimatetool.model.IProperty;
import com.archimatetool.model.util.UUIDFactory;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * "Import into other model": copies views into another open model.
 * <p>
 * Each element on the views is either merged into an element of the other model that
 * looks like a duplicate (same type, and the same name or a match on the text in
 * brackets, see {@link DuplicateNames}), or copied. A merged element gets the
 * properties it does not have yet, and the documentation when it has none. A
 * relationship whose two ends are already in the other model with the same kind of
 * relationship between them is reused; the others are copied.
 * <p>
 * Copies go into the matching folder of the other model (see {@link FolderLookup}; the
 * missing sub-folders are created), and keep their specializations (found by name and
 * type, or copied) and images. Everything is one undoable step in the other model.
 * <p>
 * Relationships are migrated to the current ArchiMate rules (see {@link RelationshipMigration}):
 * Archi renames the old types when it opens an Archi 3 (ArchiMate 2) model, but keeps
 * relationships that ArchiMate 3 no longer allows. Each of those is copied as the
 * closest allowed type, and the report lists them.
 */
public final class ImportIntoModel {

    private ImportIntoModel() {
    }

    // ---------------------------------------------------------------- duplicates

    /**
     * An element of the views and the elements of the other model it may be a duplicate
     * of, best first. merge says whether to merge it by default: the same element (same
     * id) or the same name, not a match on the text in brackets only.
     */
    public record Match(IArchimateElement element, List<IArchimateElement> candidates, boolean merge) {
    }

    /** The elements and relationships shown on the views, in view order. */
    public static Set<IArchimateConcept> conceptsOn(Collection<? extends IDiagramModel> views) {
        Set<IArchimateConcept> concepts = new LinkedHashSet<>();
        for(IDiagramModel view : views) {
            for(var it = view.eAllContents(); it.hasNext();) {
                EObject object = it.next();
                if(object instanceof IDiagramModelArchimateObject o && o.getArchimateElement() != null) {
                    concepts.add(o.getArchimateElement());
                }
                else if(object instanceof IDiagramModelArchimateConnection c && c.getArchimateRelationship() != null) {
                    concepts.add(c.getArchimateRelationship());
                }
            }
        }
        return concepts;
    }

    /** The elements of the views that look like elements of the target model. */
    public static List<Match> matches(Collection<? extends IDiagramModel> views, IArchimateModel target) {
        Map<String, IArchimateElement> byId = new HashMap<>();
        List<IArchimateElement> all = new ArrayList<>();
        for(var it = target.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement element) {
                all.add(element);
                byId.put(element.getId(), element);
            }
        }
        List<Match> matches = new ArrayList<>();
        for(IArchimateConcept concept : conceptsOn(views)) {
            if(!(concept instanceof IArchimateElement element)) {
                continue;
            }
            List<IArchimateElement> sameId = new ArrayList<>();
            List<IArchimateElement> sameName = new ArrayList<>();
            List<IArchimateElement> brackets = new ArrayList<>();
            IArchimateElement withId = byId.get(element.getId());
            if(withId != null && withId.eClass() == element.eClass()) {
                sameId.add(withId);
            }
            for(IArchimateElement other : all) {
                if(sameId.contains(other)) {
                    continue;
                }
                switch(DuplicateNames.match(element, other)) {
                    case SAME_NAME -> sameName.add(other);
                    case BRACKETS -> brackets.add(other);
                    default -> { }
                }
            }
            if(sameId.isEmpty() && sameName.isEmpty() && brackets.isEmpty()) {
                continue;
            }
            List<IArchimateElement> candidates = new ArrayList<>(sameId);
            candidates.addAll(sameName);
            candidates.addAll(brackets);
            matches.add(new Match(element, List.copyOf(candidates), !sameId.isEmpty() || !sameName.isEmpty()));
        }
        return matches;
    }

    // ---------------------------------------------------------------- planning

    /**
     * What the import does: the undoable command, the new views (to open), counts and
     * notes for the report.
     */
    public record Plan(EditsCommand command, List<IDiagramModel> views, int elementsCreated, int elementsMerged,
            int relationshipsCreated, int relationshipsReused, List<String> notes) {
    }

    /**
     * Plans the import of the views into target. merges maps an element of the views to
     * the element of target it is merged into; the other elements are copied. When
     * newFolder is not null, the views go into the folder of that name in the Views folder
     * of target, created if it is not there (instead of the folders they came from); a "/" in
     * it makes a subfolder ("Sales/Orders", see {@link #folderNames}). When folder, a folder of
     * target's views, is not null, the views go into it and newFolder is not used.
     */
    public static Plan plan(List<? extends IDiagramModel> views, IArchimateModel target, Map<IArchimateElement, IArchimateElement> merges, String newFolder,
            IFolder folder) {
        return new Planner(views, target, merges, newFolder, folder).plan();
    }

    /** The folders a typed name stands for, outermost first: "Sales / Orders" gives Sales, Orders. */
    static List<String> folderNames(String typed) {
        List<String> names = new ArrayList<>();
        for(String name : typed.split("/")) {
            if(!name.isBlank()) {
                names.add(name.strip());
            }
        }
        return names;
    }

    /** Takes a figure out of its view, with the connections that end on it. */
    static void removeFigure(IDiagramModelObject figure) {
        Planner.remove(figure);
    }

    /** Takes a connection out of its view, with the connections that end on it. */
    static void removeConnection(IDiagramModelConnection connection) {
        Planner.dropConnections(connection);
        connection.getSource().getSourceConnections().remove(connection);
        connection.getTarget().getTargetConnections().remove(connection);
    }

    /** "Application / Sales" for an object in the Sales folder under Application. */
    public static String folderPath(EObject object) {
        List<String> names = new ArrayList<>();
        for(EObject parent = object.eContainer(); parent instanceof IFolder folder; parent = folder.eContainer()) {
            names.add(0, folder.getName());
        }
        return String.join(" / ", names);
    }

    private static final class Planner {
        private final List<? extends IDiagramModel> views;
        private final IArchimateModel target;
        private final Map<IArchimateElement, IArchimateElement> merges;
        private final List<EditsCommand.Edit> edits = new ArrayList<>();
        private final List<String> notes = new ArrayList<>();
        private final Map<IArchimateConcept, IArchimateConcept> mapped = new HashMap<>();
        private final Map<IProfile, IProfile> profiles = new HashMap<>();
        private final String newFolder;
        private final IFolder chosenFolder;
        private final FolderLookup lookup = new FolderLookup();
        /** The target's folder for each folder of the source that was looked up. */
        private final Map<IFolder, IFolder> foldersFor = new HashMap<>();
        /** The folders to create, by parent and compared name, so that each is created once. */
        private final Map<IFolder, Map<String, IFolder>> newFolders = new HashMap<>();
        /** Report lines: folders found at another place, and folders with several matches. */
        private final List<String> foldersElsewhere = new ArrayList<>();
        private final List<String> foldersAmbiguous = new ArrayList<>();
        private final Set<String> ids = new HashSet<>();
        private final Map<String, String> images = new HashMap<>();
        private final IArchiveManager sourceArchive;
        private final IArchiveManager targetArchive;
        private final String sourceVersion;
        private final RelationshipMigration.Log migrations = new RelationshipMigration.Log();
        private int elementsCreated, elementsMerged, relationshipsCreated, relationshipsReused;

        Planner(List<? extends IDiagramModel> views, IArchimateModel target, Map<IArchimateElement, IArchimateElement> merges, String newFolder,
                IFolder chosenFolder) {
            this.views = views;
            this.target = target;
            this.merges = merges;
            this.newFolder = newFolder;
            this.chosenFolder = chosenFolder;
            IArchimateModel source = views.get(0).getArchimateModel();
            this.sourceArchive = source == null ? null : (IArchiveManager)source.getAdapter(IArchiveManager.class);
            this.sourceVersion = source == null ? null : source.getVersion();
            this.targetArchive = (IArchiveManager)target.getAdapter(IArchiveManager.class);
            ids.add(target.getId());
            for(var it = target.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IIdentifier identifier && identifier.getId() != null) {
                    ids.add(identifier.getId());
                }
            }
        }

        Plan plan() {
            for(IArchimateConcept concept : conceptsOn(views)) {
                map(concept);
            }
            Map<IDiagramModel, IDiagramModel> copies = new LinkedHashMap<>();
            Map<EObject, EObject> objects = new HashMap<>();
            for(IDiagramModel view : views) {
                ViewCopier copier = new ViewCopier();
                IDiagramModel copy = (IDiagramModel)copier.copy(view);
                copier.copyReferences();
                copies.put(view, copy);
                objects.putAll(copier);
            }
            IFolder viewFolder = chosenFolder != null ? chosenFolder : newFolder == null ? null : namedViewFolder();
            for(Map.Entry<IDiagramModel, IDiagramModel> entry : copies.entrySet()) {
                IDiagramModel copy = entry.getValue();
                fixView(entry.getKey(), copy, objects, copies);
                List<IDiagramModel> sameName = sameNamedViews(copy.getName());
                if(!sameName.isEmpty()) {
                    notes.add("\"" + target.getName() + "\" already had a view named \"" + copy.getName() + "\": both are kept.");
                }
                add(viewFolder != null ? viewFolder : folderFor(entry.getKey()), copy);
            }
            note("Folders found under another name or at another place:", foldersElsewhere);
            note("Folders with several possible matches, so none of those was used:", foldersAmbiguous);
            if(!migrations.isEmpty()) {
                notes.add(migrations.report(RelationshipMigration.isArchi3(sourceVersion)));
            }
            String label = "Import " + (views.size() == 1 ? "\"" + views.get(0).getName() + "\"" : views.size() + " views");
            return new Plan(new EditsCommand(label, edits), List.copyOf(copies.values()), elementsCreated, elementsMerged,
                    relationshipsCreated, relationshipsReused, List.copyOf(notes));
        }

        // -------- concepts

        private IArchimateConcept map(IArchimateConcept concept) {
            IArchimateConcept done = mapped.get(concept);
            if(done != null) {
                return done;
            }
            IArchimateConcept result;
            if(concept instanceof IArchimateElement element) {
                IArchimateElement keep = merges.get(element);
                if(keep != null && keep.getArchimateModel() == target) {
                    mergeInto(element, keep);
                    elementsMerged++;
                    result = keep;
                }
                else {
                    result = copyConcept(element);
                    add(folderFor(element), result);
                    elementsCreated++;
                }
                mapped.put(concept, result);
            }
            else {
                IArchimateRelationship relationship = (IArchimateRelationship)concept;
                mapped.put(concept, concept); // a relationship that ends on itself would loop
                IArchimateConcept source = map(relationship.getSource());
                IArchimateConcept targetEnd = map(relationship.getTarget());
                EClass type = RelationshipMigration.type(relationship.eClass(), source, targetEnd);
                if(type != relationship.eClass()) {
                    migrations.add(relationship, type);
                }
                IArchimateRelationship existing = existingRelationship(relationship, type, source, targetEnd);
                if(existing != null) {
                    relationshipsReused++;
                    result = existing;
                }
                else {
                    IArchimateRelationship copy = (IArchimateRelationship)copyConcept(relationship, type);
                    add(folderFor(relationship), copy);
                    edits.add(new EditsCommand.Edit(() -> copy.connect(source, targetEnd), copy::disconnect));
                    relationshipsCreated++;
                    result = copy;
                }
                mapped.put(concept, result);
            }
            return result;
        }

        /** A relationship of this type between the same ends, already in the target model. */
        private IArchimateRelationship existingRelationship(IArchimateRelationship relationship, EClass type, IArchimateConcept source, IArchimateConcept end) {
            if(source.getArchimateModel() != target || end.getArchimateModel() != target) {
                return null; // one end is new: nothing to reuse
            }
            String name = DuplicateNames.normalise(relationship.getName());
            IArchimateRelationship sameTypeAndEnds = null;
            for(IArchimateRelationship other : source.getSourceRelationships()) {
                if(other.eClass() != type || other.getTarget() != end) {
                    continue;
                }
                String otherName = DuplicateNames.normalise(other.getName());
                if(other.getId().equals(relationship.getId()) || otherName.equals(name)) {
                    return other;
                }
                if(sameTypeAndEnds == null && (name.isEmpty() || otherName.isEmpty())) {
                    sameTypeAndEnds = other;
                }
            }
            return sameTypeAndEnds;
        }

        /** A copy of the concept's own values (not its relationships), for the target model. */
        private IArchimateConcept copyConcept(IArchimateConcept concept) {
            return copyConcept(concept, concept.eClass());
        }

        /** A copy as the given type: values the type does not have (e.g. an access type) are left out. */
        private IArchimateConcept copyConcept(IArchimateConcept concept, EClass type) {
            IArchimateConcept copy = (IArchimateConcept)EcoreUtil.create(type);
            for(EAttribute attribute : concept.eClass().getEAllAttributes()) {
                if(attribute.isChangeable() && !attribute.isDerived() && !attribute.isTransient() && concept.eIsSet(attribute)
                        && type.getEAllAttributes().contains(attribute)) {
                    copy.eSet(attribute, concept.eGet(attribute));
                }
            }
            copy.getProperties().addAll(EcoreUtil.copyAll(concept.getProperties()));
            copy.getFeatures().addAll(EcoreUtil.copyAll(concept.getFeatures()));
            for(IProfile profile : concept.getProfiles()) {
                if(type == concept.eClass()) {
                    copy.getProfiles().add(profile(profile));
                }
                else {
                    // a specialization is for one type: it can't follow a migrated relationship
                    notes.add("The specialization \"" + profile.getName() + "\" was left off a relationship migrated to "
                            + RelationshipMigration.name(type) + " (it is for " + String.valueOf(profile.getConceptType()).replaceFirst("Relationship$", "") + ").");
                }
            }
            newId(copy);
            return copy;
        }

        /** The element kept gets the properties it does not have, and the documentation if it has none. */
        private void mergeInto(IArchimateElement element, IArchimateElement keep) {
            for(IProperty property : element.getProperties()) {
                boolean has = keep.getProperties().stream().anyMatch(p -> Objects.equals(p.getKey(), property.getKey()));
                if(!has) {
                    IProperty copy = IArchimateFactory.eINSTANCE.createProperty(property.getKey(), property.getValue());
                    edits.add(new EditsCommand.Edit(() -> keep.getProperties().add(copy), () -> keep.getProperties().remove(copy)));
                }
            }
            String documentation = element.getDocumentation() == null ? "" : element.getDocumentation();
            String keepDocumentation = keep.getDocumentation();
            if(!documentation.isBlank() && (keepDocumentation == null || keepDocumentation.isBlank())) {
                edits.add(new EditsCommand.Edit(() -> keep.setDocumentation(documentation), () -> keep.setDocumentation(keepDocumentation)));
            }
        }

        /** The target's specialization with the same name and type, or a copy of it. */
        private IProfile profile(IProfile profile) {
            IProfile done = profiles.get(profile);
            if(done != null) {
                return done;
            }
            IProfile found = null;
            for(IProfile other : target.getProfiles()) {
                if(Objects.equals(other.getConceptType(), profile.getConceptType())
                        && DuplicateNames.normalise(other.getName()).equals(DuplicateNames.normalise(profile.getName()))) {
                    found = other;
                    break;
                }
            }
            if(found == null) {
                IProfile copy = IArchimateFactory.eINSTANCE.createProfile();
                copy.setName(profile.getName());
                copy.setConceptType(profile.getConceptType());
                copy.setSpecialization(profile.isSpecialization());
                copy.setImagePath(image(profile.getImagePath()));
                newId(copy);
                edits.add(new EditsCommand.Edit(() -> target.getProfiles().add(copy), () -> target.getProfiles().remove(copy)));
                found = copy;
            }
            profiles.put(profile, found);
            return found;
        }

        // -------- views

        /** Copies a view's objects without the links that leave the view (set by fixView). */
        private static final class ViewCopier extends EcoreUtil.Copier {
            private static final long serialVersionUID = 1L;

            @Override
            protected void copyReference(EReference reference, EObject object, EObject copy) {
                Class<?> type = reference.getEReferenceType().getInstanceClass();
                if(type != null && (IArchimateConcept.class.isAssignableFrom(type) || IDiagramModel.class.isAssignableFrom(type)
                        || IProfile.class.isAssignableFrom(type))) {
                    return;
                }
                super.copyReference(reference, object, copy);
            }
        }

        private void fixView(IDiagramModel view, IDiagramModel copy, Map<EObject, EObject> objects, Map<IDiagramModel, IDiagramModel> copies) {
            List<IDiagramModelReference> dropped = new ArrayList<>();
            for(var it = view.eAllContents(); it.hasNext();) {
                EObject object = it.next();
                EObject copied = objects.get(object);
                if(object instanceof IDiagramModelArchimateObject o && copied instanceof IDiagramModelArchimateObject c) {
                    c.setArchimateElement((IArchimateElement)mapped.get(o.getArchimateElement()));
                }
                else if(object instanceof IDiagramModelArchimateConnection o && copied instanceof IDiagramModelArchimateConnection c) {
                    c.setArchimateRelationship((IArchimateRelationship)mapped.get(o.getArchimateRelationship()));
                }
                else if(object instanceof IDiagramModelReference o && copied instanceof IDiagramModelReference c) {
                    IDiagramModel referenced = copies.get(o.getReferencedModel());
                    if(referenced != null) {
                        c.setReferencedModel(referenced);
                    }
                    else {
                        dropped.add(c);
                        notes.add("\"" + view.getName() + "\": the link to the view \"" + (o.getReferencedModel() == null ? "?" : o.getReferencedModel().getName())
                                + "\" was left out (that view was not imported).");
                    }
                }
                if(object instanceof IProfiles o && copied instanceof IProfiles c) {
                    for(IProfile profile : o.getProfiles()) {
                        c.getProfiles().add(profile(profile));
                    }
                }
                if(copied instanceof IDiagramModelImageProvider c && c.getImagePath() != null) {
                    c.setImagePath(image(c.getImagePath()));
                }
            }
            for(IDiagramModelReference reference : dropped) {
                remove(reference);
            }
            newId(copy);
            for(var it = copy.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IIdentifier identifier) {
                    newId(identifier);
                }
            }
        }

        /** Takes an object out of a copied view, with the connections that end on it. */
        private static void remove(IDiagramModelObject object) {
            for(var it = object.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IConnectable inner) {
                    dropConnections(inner);
                }
            }
            dropConnections(object);
            if(object.eContainer() instanceof IDiagramModelContainer container) {
                container.getChildren().remove(object);
            }
        }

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

        private List<IDiagramModel> sameNamedViews(String name) {
            List<IDiagramModel> same = new ArrayList<>();
            for(var it = target.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModel view && DuplicateNames.normalise(view.getName()).equals(DuplicateNames.normalise(name))) {
                    same.add(view);
                }
            }
            return same;
        }

        // -------- shared

        /** The object keeps its id unless the target model already uses it. */
        private void newId(IIdentifier object) {
            if(object.getId() == null || !ids.add(object.getId())) {
                UUIDFactory.generateNewID(object);
                ids.add(object.getId());
            }
        }

        /** The image copied into the target model's archive; the same path when it cannot be copied. */
        private String image(String path) {
            if(path == null || sourceArchive == null || targetArchive == null) {
                return path;
            }
            return images.computeIfAbsent(path, p -> {
                try {
                    String copied = targetArchive.copyImageBytes(sourceArchive, p);
                    return copied == null ? p : copied;
                }
                catch(Exception ex) {
                    notes.add("The image " + p + " could not be copied: " + ex.getMessage());
                    return p;
                }
            });
        }

        /** The folder in the target model matching the object's folder; its missing levels are created. */
        private IFolder folderFor(EObject object) {
            IFolder top = target.getDefaultFolderForObject(object);
            if(!(object.eContainer() instanceof IFolder folder)) {
                return top;
            }
            List<IFolder> path = FolderLookup.path(folder);
            if(path.isEmpty()) {
                return top;
            }
            IFolder known = foldersFor.get(folder);
            if(known != null) {
                return known;
            }
            FolderLookup.Found found = lookup.find(path, top);
            IFolder current = found.folder();
            String where = fullPath(current);
            for(IFolder missing : path.subList(found.levels(), path.size())) {
                IFolder parent = current;
                String name = missing.getName() == null ? "" : missing.getName();
                current = newFolders.computeIfAbsent(parent, p -> new HashMap<>())
                        .computeIfAbsent(FolderLookup.key(name), k -> createFolder(parent, name, missing.getId()));
                where += " / " + current.getName();
            }
            foldersFor.put(folder, current);
            String line = "\"" + fullPath(folder) + "\" went into \"" + where + "\"";
            if(!found.ambiguous().isEmpty()) {
                foldersAmbiguous.add(line + " (matches: " + String.join(", ", found.ambiguous().stream().map(f -> "\"" + fullPath(f) + "\"").toList()) + ")");
            }
            else if(found.how() == FolderLookup.How.SAME_ID || found.how() == FolderLookup.How.ELSEWHERE) {
                foldersElsewhere.add(line);
            }
            return current;
        }

        /** The folder asked for in the window: at each level, the one already there, or a new one. */
        private IFolder namedViewFolder() {
            IFolder folder = target.getDefaultFolderForObject(views.get(0));
            boolean created = false;
            for(String name : folderNames(newFolder)) {
                IFolder there = created ? null : FolderLookup.child(folder, name);
                created = there == null;
                folder = created ? createFolder(folder, name, null) : there;
            }
            if(!created) {
                notes.add("The views went into the folder \"" + fullPath(folder) + "\", which was already there.");
            }
            return folder;
        }

        /** "Views / Sales / Orders", the folder's own name included. */
        private static String fullPath(IFolder folder) {
            String parents = folderPath(folder);
            return (parents.isEmpty() ? "" : parents + " / ") + folder.getName();
        }

        /** Adds the lines to the report under the title, the first 10 of them. */
        private void note(String title, List<String> lines) {
            if(!lines.isEmpty()) {
                notes.add(title + "\n- " + String.join("\n- ", lines.subList(0, Math.min(10, lines.size())))
                        + (lines.size() > 10 ? "\n- and " + (lines.size() - 10) + " more" : ""));
            }
        }

        /**
         * A new folder named name in parent, added by the import's command (undone with it). It
         * keeps the id of the folder it stands for, as copied elements do, so that the next
         * import finds it even if it is renamed or moved.
         */
        private IFolder createFolder(IFolder parent, String name, String id) {
            IFolder created = IArchimateFactory.eINSTANCE.createFolder();
            created.setName(name);
            if(id != null) {
                created.setId(id);
            }
            newId(created);
            edits.add(new EditsCommand.Edit(() -> parent.getFolders().add(created), () -> parent.getFolders().remove(created)));
            return created;
        }

        private void add(IFolder folder, EObject object) {
            if(object instanceof IArchimateConcept || object instanceof IDiagramModel) {
                edits.add(new EditsCommand.Edit(() -> folder.getElements().add(object), () -> folder.getElements().remove(object)));
            }
        }
    }
}
