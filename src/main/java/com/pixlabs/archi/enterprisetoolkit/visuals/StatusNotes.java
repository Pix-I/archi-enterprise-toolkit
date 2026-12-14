package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.core.runtime.ILog;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IProperty;
import com.archimatetool.model.ITextAlignment;
import com.archimatetool.model.ITextPosition;

/**
 * Status notes: a small coloured note with a letter in the top-left corner of an
 * element on a view, chosen by the element's status property.
 * <p>
 * The statuses, letters and colours are the values of config/model/status.json that
 * have a "letter" and a "colour" (the same file as the Set status menu), which the
 * build turns into /status.xml inside this bundle. Set status adds the note itself.
 */
public final class StatusNotes {

    static final String CONFIG = "/status.xml";

    /** Marks the notes this feature added, so running it again replaces them instead of adding more. */
    static final String FEATURE = "enterprisetoolkit.statusNote";

    /** The note's property holding the id of the element it belongs to. */
    public static final String ELEMENT_PROPERTY = "statusNoteFor";

    static final int SIZE = 24;
    static final int INSET = 2;

    /** One configured status. */
    record Note(String status, String letter, String colour) {
    }

    /** A note to add to, or remove from, an element on a view. */
    record Change(com.archimatetool.model.IDiagramModelContainer parent, IDiagramModelNote note, boolean add) {
    }

    private final String propertyName;
    private final List<Note> notes;

    StatusNotes(String propertyName, List<Note> notes) {
        this.propertyName = propertyName;
        this.notes = List.copyOf(notes);
    }

    /** Reads the configuration built into this bundle. */
    public static StatusNotes load() {
        try(InputStream in = StatusNotes.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                return new StatusNotes("Status", List.of());
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
            NodeList list = root.getElementsByTagName("value");
            List<Note> notes = new ArrayList<>();
            for(int i = 0; i < list.getLength(); i++) {
                Element value = (Element)list.item(i);
                if(!value.getAttribute("letter").isEmpty()) { // a value without a letter has no note
                    notes.add(new Note(value.getAttribute("name"), value.getAttribute("letter"), value.getAttribute("colour")));
                }
            }
            return new StatusNotes(root.getAttribute("propertyName"), notes);
        }
        catch(Exception ex) {
            ILog.of(StatusNotes.class).error("Could not read status notes from " + CONFIG, ex);
            return new StatusNotes("Status", List.of());
        }
    }

    /**
     * Works out which notes to add and remove so that each element shows the note
     * for its current status: elements whose status has no note lose their old one,
     * and elements already showing the right note are left alone.
     */
    List<Change> changesFor(Collection<IDiagramModelArchimateObject> objects) {
        return changesFor(objects, object -> noteFor(object.getArchimateConcept()));
    }

    private List<Change> changesFor(Collection<IDiagramModelArchimateObject> objects,
            java.util.function.Function<IDiagramModelArchimateObject, Note> noteOf) {
        List<Change> changes = new ArrayList<>();
        java.util.Set<String> ids = new java.util.HashSet<>();
        java.util.Set<com.archimatetool.model.IDiagramModel> views = new java.util.LinkedHashSet<>();
        for(IDiagramModelArchimateObject object : objects) {
            Note wanted = noteOf.apply(object);
            List<IDiagramModelNote> existing = existingNotes(object);
            if(object.getArchimateElement() != null) {
                ids.add(object.getArchimateElement().getId());
            }
            if(object.getDiagramModel() != null) {
                views.add(object.getDiagramModel());
            }

            // the right note, in the top-left corner, marked with the element's id: left alone
            if(wanted != null && existing.size() == 1 && matches(existing.get(0), wanted) && inPlace(existing.get(0), object)) {
                continue;
            }
            for(IDiagramModelNote note : existing) {
                changes.add(new Change(object, note, false));
            }
            if(wanted != null) {
                changes.add(new Change(object, createNote(wanted, object.getArchimateElement() == null ? null : object.getArchimateElement().getId()), true));
            }
        }
        // a note of one of these elements that is not in its element's corner (moved out by hand
        // or by a layout): removed, the element's own figure gets its note above
        for(com.archimatetool.model.IDiagramModel view : views) {
            for(var it = view.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelNote note && note.getFeatures().getString(FEATURE, null) != null
                        && note.eContainer() instanceof com.archimatetool.model.IDiagramModelContainer parent) {
                    String of = elementOf(note);
                    boolean ownCorner = parent instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                            && (of == null || of.equals(figure.getArchimateElement().getId()));
                    if(!ownCorner && (of == null || ids.contains(of)) && changes.stream().noneMatch(c -> c.note() == note)) {
                        changes.add(new Change(parent, note, false));
                    }
                }
            }
        }
        return changes;
    }

    /**
     * The edits that make every place the elements appear on a view show the note for
     * the status they are about to get (null: no status, so no note). Used by Set status,
     * in the same undoable step as the status itself.
     */
    public List<com.pixlabs.archi.enterprisetoolkit.EditsCommand.Edit> editsFor(Collection<? extends IArchimateConcept> elements, String status) {
        Note wanted = noteFor(status);
        List<IDiagramModelArchimateObject> objects = new ArrayList<>();
        for(IArchimateConcept element : elements) {
            for(var component : element.getReferencingDiagramComponents()) {
                if(component instanceof IDiagramModelArchimateObject object) {
                    objects.add(object);
                }
            }
        }
        List<com.pixlabs.archi.enterprisetoolkit.EditsCommand.Edit> edits = new ArrayList<>();
        for(Change change : changesFor(objects, object -> wanted)) {
            com.archimatetool.model.IDiagramModelContainer parent = change.parent();
            IDiagramModelNote note = change.note();
            if(change.add()) {
                edits.add(new com.pixlabs.archi.enterprisetoolkit.EditsCommand.Edit(() -> parent.getChildren().add(note),
                        () -> parent.getChildren().remove(note)));
            }
            else {
                int[] index = new int[1];
                edits.add(new com.pixlabs.archi.enterprisetoolkit.EditsCommand.Edit(() -> {
                    index[0] = parent.getChildren().indexOf(note);
                    parent.getChildren().remove(note);
                }, () -> parent.getChildren().add(Math.max(0, Math.min(index[0], parent.getChildren().size())), note)));
            }
        }
        return edits;
    }

    /**
     * A new note for the element's current status (e.g. New), for the top-left corner of a
     * figure of it that is being drawn; null when that status has no note (or there is none).
     */
    public IDiagramModelNote newNoteFor(IArchimateConcept element) {
        Note wanted = noteFor(element);
        return wanted == null ? null : createNote(wanted, element.getId());
    }

    /**
     * Puts the note for the element's current status in the figure's top-left corner, right
     * away (not as a command: used while Archi's own command runs, e.g. a new element getting
     * its default properties). Does nothing when the figure already has a status note or the
     * status has none.
     */
    public void addNoteNow(IDiagramModelArchimateObject figure) {
        if(!existingNotes(figure).isEmpty()) {
            return;
        }
        IDiagramModelNote note = newNoteFor(figure.getArchimateConcept());
        if(note != null) {
            figure.getChildren().add(0, note);
        }
    }

    /** Marks a connection whose line colour Set status gave it (the status), so Clear only resets those. */
    static final String LINE_FEATURE = "enterprisetoolkit.statusLine";

    /**
     * The edits that colour the relationships' connections on one view (the active view)
     * with the colour of the status they are about to get. A status without a colour, or
     * null (Clear), puts back the default line colour, but only on connections whose colour
     * Set status gave; a colour chosen by hand is then left alone. Other views don't change.
     */
    public List<com.pixlabs.archi.enterprisetoolkit.EditsCommand.Edit> lineEditsFor(Collection<? extends IArchimateConcept> relationships,
            String status, com.archimatetool.model.IDiagramModel view) {
        List<com.pixlabs.archi.enterprisetoolkit.EditsCommand.Edit> edits = new ArrayList<>();
        if(view == null) {
            return edits;
        }
        Note wanted = noteFor(status);
        for(IArchimateConcept concept : relationships) {
            if(!(concept instanceof com.archimatetool.model.IArchimateRelationship relationship)) {
                continue;
            }
            for(com.archimatetool.model.IDiagramModelArchimateConnection connection : relationship.getReferencingDiagramConnections()) {
                if(connection.getDiagramModel() != view) {
                    continue;
                }
                String oldColour = connection.getLineColor();
                String oldMark = connection.getFeatures().getString(LINE_FEATURE, null);
                String newColour;
                String newMark;
                if(wanted != null) {
                    newColour = wanted.colour();
                    newMark = wanted.status();
                }
                else if(oldMark != null) {
                    newColour = null; // back to the default line colour
                    newMark = null;
                }
                else {
                    continue; // never coloured by a status: keep its colour
                }
                if(java.util.Objects.equals(oldColour, newColour) && java.util.Objects.equals(oldMark, newMark)) {
                    continue;
                }
                edits.add(new com.pixlabs.archi.enterprisetoolkit.EditsCommand.Edit(
                        () -> mark(connection, newColour, newMark), () -> mark(connection, oldColour, oldMark)));
            }
        }
        return edits;
    }

    private static void mark(com.archimatetool.model.IDiagramModelArchimateConnection connection, String colour, String status) {
        connection.setLineColor(colour);
        if(status == null) {
            connection.getFeatures().remove(LINE_FEATURE);
        }
        else {
            connection.getFeatures().putString(LINE_FEATURE, status);
        }
    }

    /** The configured note for a status, or null. Statuses match ignoring case and spaces at the ends. */
    Note noteFor(String status) {
        if(status == null) {
            return null;
        }
        String key = status.trim().toLowerCase(Locale.ROOT);
        for(Note note : notes) {
            if(note.status().trim().toLowerCase(Locale.ROOT).equals(key)) {
                return note;
            }
        }
        return null;
    }

    /** The configured note for the concept's status, or null. Statuses match ignoring case and spaces at the ends. */
    Note noteFor(IArchimateConcept concept) {
        if(concept == null) {
            return null;
        }
        String status = null;
        for(IProperty property : concept.getProperties()) {
            if(propertyName.equals(property.getKey())) {
                status = property.getValue();
                break;
            }
        }
        return noteFor(status);
    }

    static List<IDiagramModelNote> existingNotes(IDiagramModelArchimateObject object) {
        List<IDiagramModelNote> result = new ArrayList<>();
        for(IDiagramModelObject child : object.getChildren()) {
            if(child instanceof IDiagramModelNote note && note.getFeatures().getString(FEATURE, null) != null) {
                result.add(note);
            }
        }
        return result;
    }

    /** The id of the element the note belongs to (its statusNoteFor property), or null for a note made before it was set. */
    public static String elementOf(IDiagramModelNote note) {
        for(IProperty property : note.getProperties()) {
            if(ELEMENT_PROPERTY.equals(property.getKey())) {
                return property.getValue();
            }
        }
        return null;
    }

    /** Whether a node is one of these notes (a status note). */
    public static boolean isStatusNote(Object figure) {
        return figure instanceof IDiagramModelNote note && note.getFeatures().getString(FEATURE, null) != null;
    }

    /** In the figure's top-left corner, at its size, marked with the figure's element. */
    private static boolean inPlace(IDiagramModelNote note, IDiagramModelArchimateObject object) {
        var b = note.getBounds();
        String id = object.getArchimateElement() == null ? null : object.getArchimateElement().getId();
        return b.getX() == INSET && b.getY() == INSET && b.getWidth() == SIZE && b.getHeight() == SIZE
                && java.util.Objects.equals(elementOf(note), id);
    }

    private static boolean matches(IDiagramModelNote note, Note wanted) {
        return wanted.letter().equals(note.getContent()) && wanted.colour().equalsIgnoreCase(note.getFillColor());
    }

    static IDiagramModelNote createNote(Note wanted) {
        return createNote(wanted, null);
    }

    /** The note, in the top-left corner, with the id of the element it belongs to as its statusNoteFor property. */
    static IDiagramModelNote createNote(Note wanted, String elementId) {
        IDiagramModelNote note = IArchimateFactory.eINSTANCE.createDiagramModelNote();
        note.setContent(wanted.letter());
        note.setBounds(INSET, INSET, SIZE, SIZE);
        note.setFillColor(wanted.colour());
        note.setFontColor(textColourFor(wanted.colour()));
        note.setTextAlignment(ITextAlignment.TEXT_ALIGNMENT_CENTER);
        note.setTextPosition(ITextPosition.TEXT_POSITION_CENTRE);
        note.setBorderType(IDiagramModelNote.BORDER_DOGEAR);
        note.getFeatures().putString(FEATURE, wanted.status());
        if(elementId != null) {
            note.getProperties().add(IArchimateFactory.eINSTANCE.createProperty(ELEMENT_PROPERTY, elementId));
        }
        return note;
    }

    /** White text on dark colours, dark text on light ones (e.g. yellow). */
    static String textColourFor(String hex) {
        int rgb = Integer.parseInt(hex.substring(1), 16);
        double r = (rgb >> 16 & 0xFF) / 255.0, g = (rgb >> 8 & 0xFF) / 255.0, b = (rgb & 0xFF) / 255.0;
        double luminance = 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b);
        // Pick whichever of white or near-black has the higher contrast
        double contrastWhite = 1.05 / (luminance + 0.05);
        double contrastDark = (luminance + 0.05) / (0.0123 + 0.05);
        return contrastWhite >= contrastDark ? "#FFFFFF" : "#222222";
    }

    private static double linear(double c) {
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
