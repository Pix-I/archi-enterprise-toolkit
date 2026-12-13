package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.util.UUIDFactory;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * The folder structures of config/model/folder-structures.json (built into
 * /folder-structures.xml), and creating one inside a folder of the model tree
 * (Archi Toolbox > Init folder structure > (structure)); and the single structure of
 * config/model/init-folder.json (built into /init-folder.xml, Archi Toolbox > Init folder).
 * <p>
 * A folder that is already there (same name, case and extra spaces ignored) is kept and
 * filled in; only the missing folders are created, so a structure can be applied again.
 */
public final class FolderStructures {

    static final String CONFIG = "/folder-structures.xml";
    static final String INIT_FOLDER = "/init-folder.xml";

    /** A folder to create, with the folders inside it. */
    public record Folder(String name, List<Folder> folders) {
    }

    /** A named structure: the folders it creates in the chosen folder. */
    public record Structure(String name, List<Folder> folders) {
    }

    /** What applying a structure does: one undoable step, and how many folders it creates or keeps. */
    public record Planned(EditsCommand command, int created, int kept) {
    }

    private static List<Structure> structures;
    private static Structure initFolder;

    private FolderStructures() {
    }

    /** The structures built into this bundle, in file order (read once). */
    public static synchronized List<Structure> get() throws Exception {
        if(structures == null) {
            structures = load();
        }
        return structures;
    }

    static List<Structure> load() throws Exception {
        try(InputStream in = FolderStructures.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                return List.of();
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
            List<Structure> result = new ArrayList<>();
            for(Element structure : children(root, "structure")) {
                result.add(new Structure(structure.getAttribute("name"), folders(structure)));
            }
            return List.copyOf(result);
        }
    }

    /** The Init folder structure (config/model/init-folder.json), or null when there is none (read once). */
    public static synchronized Structure initFolder() throws Exception {
        if(initFolder == null) {
            initFolder = loadInitFolder();
        }
        return initFolder;
    }

    static Structure loadInitFolder() throws Exception {
        try(InputStream in = FolderStructures.class.getResourceAsStream(INIT_FOLDER)) {
            if(in == null) {
                return null;
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
            return new Structure(root.getAttribute("name"), folders(root));
        }
    }

    private static List<Folder> folders(Element parent) {
        return children(parent, "folder").stream().map(e -> new Folder(e.getAttribute("name"), folders(e))).toList();
    }

    private static List<Element> children(Element parent, String name) {
        List<Element> result = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for(int i = 0; i < nodes.getLength(); i++) {
            if(nodes.item(i).getNodeType() == Node.ELEMENT_NODE && name.equals(nodes.item(i).getNodeName())) {
                result.add((Element)nodes.item(i));
            }
        }
        return result;
    }

    /** The structure with this name, or null. */
    public static Structure named(String name) throws Exception {
        for(Structure structure : get()) {
            if(structure.name().equals(name)) {
                return structure;
            }
        }
        return null;
    }

    /** Plans the structure inside each folder. Nothing changes until the command runs. */
    public static Planned plan(Structure structure, List<IFolder> parents) {
        return plan(structure, parents, "Init folder structure " + structure.name());
    }

    /** As {@link #plan(Structure, List)}, with the step's name on the undo stack. */
    public static Planned plan(Structure structure, List<IFolder> parents, String label) {
        return plan(structure, parents, label, false);
    }

    /**
     * As {@link #plan(Structure, List, String)}; with numbered, each new folder's name starts with
     * its position in its list ("1. Context", "2. Business support", at every level). A folder
     * already there counts with or without its number, and is kept as it is.
     */
    public static Planned plan(Structure structure, List<IFolder> parents, String label, boolean numbered) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        int[] counts = {0, 0};
        for(IFolder parent : parents) {
            add(parent, structure.folders(), edits, counts, numbered);
        }
        return new Planned(new EditsCommand(label, edits), counts[0], counts[1]);
    }

    private static void add(IFolder parent, List<Folder> folders, List<EditsCommand.Edit> edits, int[] counts, boolean numbered) {
        for(int i = 0; i < folders.size(); i++) {
            Folder folder = folders.get(i);
            IFolder there = existing(parent, folder.name());
            if(there == null) {
                IFolder created = IArchimateFactory.eINSTANCE.createFolder(); // a user folder
                created.setName(numbered ? (i + 1) + ". " + folder.name() : folder.name());
                if(created.getId() == null) {
                    UUIDFactory.generateNewID(created);
                }
                edits.add(new EditsCommand.Edit(() -> parent.getFolders().add(created), () -> parent.getFolders().remove(created)));
                counts[0]++;
                there = created;
            }
            else {
                counts[1]++;
            }
            add(there, folder.folders(), edits, counts, numbered);
        }
    }

    /** The subfolder with this name (case, extra spaces and a leading "1. " ignored), or null. */
    private static IFolder existing(IFolder parent, String name) {
        String wanted = DuplicateNames.normalise(unnumbered(name));
        for(IFolder child : parent.getFolders()) {
            if(DuplicateNames.normalise(unnumbered(child.getName())).equals(wanted)) {
                return child;
            }
        }
        return null;
    }

    /** The name without a leading position number ("2. Business" gives "Business"). */
    static String unnumbered(String name) {
        return name == null ? "" : name.replaceFirst("^\\s*\\d+\\s*[.)-]\\s*", "");
    }
}
