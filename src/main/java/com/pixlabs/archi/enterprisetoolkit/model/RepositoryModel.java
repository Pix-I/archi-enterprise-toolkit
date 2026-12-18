package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.eclipse.core.runtime.ILog;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.eclipse.emf.ecore.xmi.impl.XMLResourceImpl;

import com.archimatetool.editor.model.IArchiveManager;
import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.editor.model.compatibility.CompatibilityHandlerException;
import com.archimatetool.editor.model.compatibility.IncompatibleModelException;
import com.archimatetool.editor.model.compatibility.ModelCompatibility;
import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelImageProvider;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IDiagramModelReference;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IIdentifier;
import com.archimatetool.model.IProfile;

/**
 * The model of a git repository, put together in memory from the repository's files (path to
 * bytes); it is never opened in Archi. Two layouts are read:
 * <ul>
 * <li>the one coArchi publishes (Grafico): model/folder.xml is the model, each folder is a
 * directory with its own folder.xml, each element, relationship and view a file that names the
 * others by id (href="BusinessActor_id.xml#id"), and the images are in images/. It is read as
 * coArchi's GraficoModelImporter does;</li>
 * <li>an Archi file (.archimate) anywhere in the repository.</li>
 * </ul>
 */
public final class RepositoryModel implements AutoCloseable {

    private static final String MODEL = "model/";
    private static final String IMAGES = "images/";
    private static final String FOLDER_XML = "folder.xml";
    static final String EXTENSION = ".archimate";

    private final IArchimateModel model;
    private final List<String> notes;
    /** The Archi file being read: its images are read from it when they are copied. */
    private final Path file;

    private RepositoryModel(IArchimateModel model, List<String> notes, Path file) {
        this.model = model;
        this.notes = List.copyOf(notes);
        this.file = file;
    }

    /** What could not be read, for the user. */
    public List<String> notes() {
        return notes;
    }

    /** The model's views, in tree order. */
    public List<IDiagramModel> views() {
        List<IDiagramModel> views = new ArrayList<>();
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModel view) {
                views.add(view);
            }
        }
        return views;
    }

    /** Lets go of the images and deletes the temporary file. Call it once the views are imported. */
    @Override
    public void close() {
        if(model.getAdapter(IArchiveManager.class) instanceof IArchiveManager archive) {
            archive.dispose();
        }
        delete(file);
    }

    private static void delete(Path file) {
        if(file != null) {
            try {
                Files.deleteIfExists(file);
            }
            catch(IOException ex) {
                file.toFile().deleteOnExit();
            }
        }
    }

    /** Whether the file at this path of a repository may be part of a model, so is worth reading. */
    public static boolean wanted(String path) {
        return path.startsWith(MODEL) && path.endsWith(".xml") || path.startsWith(IMAGES) || path.endsWith(EXTENSION);
    }

    /** Whether the files are a model published with coArchi. */
    public static boolean isCoArchi(Map<String, byte[]> files) {
        return files.containsKey(MODEL + FOLDER_XML);
    }

    /** The Archi files of the repository. */
    public static List<String> archiFiles(Map<String, byte[]> files) {
        return files.keySet().stream().filter(path -> path.endsWith(EXTENSION)).sorted().toList();
    }

    // ---------------------------------------------------------------- an Archi file

    /** Reads the Archi file at this path of the repository. */
    public static RepositoryModel archiFile(Map<String, byte[]> files, String path) throws IOException {
        Path file = Files.createTempFile("archi-quick-import-", EXTENSION);
        try {
            Files.write(file, files.get(path));
            IArchimateModel model = IEditorModelManager.INSTANCE.load(file.toFile());
            if(model == null) {
                throw new IOException("Archi could not read \"" + path + "\".");
            }
            List<String> notes = new ArrayList<>();
            addImages(model, files, notes); // coArchi 2 keeps them next to the file
            return new RepositoryModel(model, notes, file);
        }
        catch(IOException | RuntimeException ex) {
            delete(file);
            throw ex;
        }
    }

    // ---------------------------------------------------------------- coArchi

    /** A directory of model/: its files and sub-directories, by name. */
    private record Directory(Map<String, byte[]> files, Map<String, Directory> directories) {
        Directory() {
            this(new TreeMap<>(), new TreeMap<>());
        }
    }

    /** Reads the model published with coArchi. */
    public static RepositoryModel coArchi(Map<String, byte[]> files) throws IOException {
        Directory root = new Directory();
        files.forEach((path, bytes) -> {
            if(path.startsWith(MODEL)) {
                String[] names = path.substring(MODEL.length()).split("/");
                Directory directory = root;
                for(int i = 0; i < names.length - 1; i++) {
                    directory = directory.directories().computeIfAbsent(names[i], n -> new Directory());
                }
                directory.files().put(names[names.length - 1], bytes);
            }
        });
        Map<String, IIdentifier> byId = new HashMap<>();
        if(!(read(root, FOLDER_XML, "model", byId) instanceof IArchimateModel model)) {
            throw new IOException("model/folder.xml does not describe an Archi model.");
        }
        for(IProfile profile : model.getProfiles()) {
            byId.put(profile.getId(), profile);
        }
        for(Map.Entry<String, Directory> directory : root.directories().entrySet()) {
            model.getFolders().add(folder(directory.getValue(), "model/" + directory.getKey(), byId));
        }
        List<String> notes = new ArrayList<>();
        resolve(model, byId, notes);

        // as Archi does when it opens a file: brings a model of an older version up to date
        Resource resource = new XMLResourceImpl();
        resource.getContents().add(model);
        try {
            new ModelCompatibility(resource).fixCompatibility();
        }
        catch(CompatibilityHandlerException ex) {
            ILog.of(RepositoryModel.class).warn("Quick import: the model could not be brought up to date", ex);
        }
        resource.getContents().remove(model);

        model.setAdapter(IArchiveManager.class, IArchiveManager.FACTORY.createArchiveManager(model));
        addImages(model, files, notes);
        return new RepositoryModel(model, notes, null);
    }

    private static IFolder folder(Directory directory, String path, Map<String, IIdentifier> byId) throws IOException {
        if(!(read(directory, FOLDER_XML, path, byId) instanceof IFolder folder)) {
            throw new IOException(path + "/folder.xml does not describe a folder.");
        }
        for(String name : directory.files().keySet()) {
            if(!name.equals(FOLDER_XML)) {
                folder.getElements().add(read(directory, name, path, byId));
            }
        }
        for(Map.Entry<String, Directory> sub : directory.directories().entrySet()) {
            folder.getFolders().add(folder(sub.getValue(), path + "/" + sub.getKey(), byId));
        }
        return folder;
    }

    /** Reads the object of one file; its links to other files stay to be resolved. */
    private static IIdentifier read(Directory directory, String name, String path, Map<String, IIdentifier> byId) throws IOException {
        String where = path + "/" + name;
        byte[] bytes = directory.files().get(name);
        if(bytes == null) {
            throw new IOException("The repository has no " + where + ": its coArchi model is incomplete.");
        }
        XMLResource resource = new XMLResourceImpl();
        resource.getDefaultLoadOptions().put(XMLResource.OPTION_ENCODING, "UTF-8");
        resource.getDefaultLoadOptions().put(XMLResource.OPTION_PARSER_FEATURES, Map.of(
                "http://apache.org/xml/features/disallow-doctype-decl", Boolean.TRUE,
                "http://apache.org/xml/features/nonvalidating/load-external-dtd", Boolean.FALSE,
                "http://xml.org/sax/features/external-general-entities", Boolean.FALSE,
                "http://xml.org/sax/features/external-parameter-entities", Boolean.FALSE));
        ModelCompatibility compatibility = new ModelCompatibility(resource);
        try {
            resource.load(new ByteArrayInputStream(bytes), null);
        }
        catch(IOException ex) {
            try {
                if(resource.getErrors().isEmpty()) {
                    throw ex;
                }
                compatibility.checkErrors(); // some differences between versions are harmless
            }
            catch(IOException | IncompatibleModelException ex1) {
                throw new IOException("Could not read " + where + ": " + ex.getMessage(), ex);
            }
        }
        if(resource.getContents().isEmpty() || !(resource.getContents().get(0) instanceof IIdentifier object)) {
            throw new IOException("Could not read " + where + ": it holds no element, relationship, view or folder.");
        }
        resource.getContents().remove(object);
        byId.put(object.getId(), object);
        return object;
    }

    /**
     * Replaces the links between files by the objects. What links to a file that is not in the
     * repository (coArchi calls it an unresolved object) is left out: it can't be imported.
     */
    private static void resolve(IArchimateModel model, Map<String, IIdentifier> byId, List<String> notes) {
        List<IArchimateRelationship> relationships = new ArrayList<>();
        List<IDiagramModelArchimateConnection> connections = new ArrayList<>();
        List<IDiagramModelObject> broken = new ArrayList<>();
        for(var it = model.eAllContents(); it.hasNext();) {
            EObject object = it.next();
            if(object instanceof IArchimateConcept concept && !concept.getProfiles().isEmpty()) {
                List<IProfile> profiles = new ArrayList<>();
                for(IProfile profile : concept.getProfiles()) {
                    IProfile found = find(profile, IProfile.class, byId);
                    if(found != null) {
                        profiles.add(found);
                    }
                }
                concept.getProfiles().clear();
                concept.getProfiles().addAll(profiles);
            }
            if(object instanceof IArchimateRelationship relationship) {
                relationships.add(relationship);
            }
            else if(object instanceof IDiagramModelArchimateConnection connection) {
                connections.add(connection);
            }
            else if(object instanceof IDiagramModelArchimateObject figure) {
                IArchimateElement element = find(figure.getArchimateElement(), IArchimateElement.class, byId);
                figure.setArchimateElement(element);
                if(element == null) {
                    broken.add(figure);
                }
            }
            else if(object instanceof IDiagramModelReference reference) {
                IDiagramModel view = find(reference.getReferencedModel(), IDiagramModel.class, byId);
                reference.setReferencedModel(view);
                if(view == null) {
                    broken.add(reference);
                }
            }
        }

        // a relationship can end on another one, so leaving one out may leave out more
        Map<IArchimateRelationship, IArchimateConcept[]> ends = new HashMap<>();
        for(IArchimateRelationship relationship : relationships) {
            ends.put(relationship, new IArchimateConcept[] { find(relationship.getSource(), IArchimateConcept.class, byId),
                    find(relationship.getTarget(), IArchimateConcept.class, byId) });
        }
        Set<IArchimateRelationship> incomplete = new HashSet<>();
        for(boolean changed = true; changed;) {
            changed = false;
            for(IArchimateRelationship relationship : relationships) {
                IArchimateConcept[] end = ends.get(relationship);
                if(!incomplete.contains(relationship)
                        && (end[0] == null || end[1] == null || incomplete.contains(end[0]) || incomplete.contains(end[1]))) {
                    changed = incomplete.add(relationship);
                }
            }
        }
        for(IArchimateRelationship relationship : relationships) {
            if(incomplete.contains(relationship)) {
                relationship.setSource(null);
                relationship.setTarget(null);
                EcoreUtil.remove(relationship);
            }
            else {
                relationship.setSource(ends.get(relationship)[0]);
                relationship.setTarget(ends.get(relationship)[1]);
            }
        }
        List<IDiagramModelConnection> brokenConnections = new ArrayList<>();
        for(IDiagramModelArchimateConnection connection : connections) {
            IArchimateRelationship relationship = find(connection.getArchimateRelationship(), IArchimateRelationship.class, byId);
            if(relationship == null || incomplete.contains(relationship)) {
                brokenConnections.add(connection);
                connection.setArchimateRelationship(null);
            }
            else {
                connection.setArchimateRelationship(relationship);
            }
        }
        for(IDiagramModelConnection connection : brokenConnections) {
            if(connection.eContainer() != null) { // not already gone with another one
                ImportIntoModel.removeConnection(connection);
            }
        }
        for(IDiagramModelObject figure : broken) {
            ImportIntoModel.removeFigure(figure);
        }
        int left = incomplete.size() + brokenConnections.size() + broken.size();
        if(left > 0) {
            notes.add("The repository's model is incomplete: " + incomplete.size() + " relationships, " + brokenConnections.size()
                    + " connections and " + broken.size() + " figures were left out because they refer to files it does not have.");
        }
    }

    /** The object a link stands for (the object itself when it is no link), or null. */
    private static <T extends IIdentifier> T find(T object, Class<T> type, Map<String, IIdentifier> byId) {
        if(object == null || !object.eIsProxy()) {
            return object;
        }
        IIdentifier found = byId.get(EcoreUtil.getURI(object).fragment());
        return type.isInstance(found) ? type.cast(found) : null;
    }

    /** Gives the model the repository's images (images/), when it doesn't hold them itself. */
    private static void addImages(IArchimateModel model, Map<String, byte[]> files, List<String> notes) {
        if(!(model.getAdapter(IArchiveManager.class) instanceof IArchiveManager archive)) {
            return;
        }
        for(String path : List.copyOf(archive.getImagePaths())) {
            byte[] bytes = files.get(path);
            if(bytes == null || archive.getBytesFromEntry(path) != null) {
                continue;
            }
            try {
                String stored = archive.addByteContentEntry(path, bytes);
                if(stored != null && !stored.equals(path)) { // the same image as one already added
                    usePath(model, path, stored);
                }
            }
            catch(IOException ex) {
                notes.add("The image " + path + " could not be read: " + ex.getMessage());
            }
        }
    }

    /** Makes what shows the image at one path show the one at the other. */
    private static void usePath(IArchimateModel model, String path, String instead) {
        for(var it = model.eAllContents(); it.hasNext();) {
            EObject object = it.next();
            if(object instanceof IDiagramModelImageProvider figure && path.equals(figure.getImagePath())) {
                figure.setImagePath(instead);
            }
            else if(object instanceof IProfile profile && path.equals(profile.getImagePath())) {
                profile.setImagePath(instead);
            }
        }
    }
}
