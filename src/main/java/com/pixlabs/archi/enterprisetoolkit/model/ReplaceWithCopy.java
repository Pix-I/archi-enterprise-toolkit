package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.util.EcoreUtil;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IIdentifier;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Replace with a copy: each selected figure gets a new element, identical to the one it
 * shows (type, name as it is, without "(copy)", documentation, properties, specialization),
 * added next to it in the model. The figure's connections on its view get copies of their
 * relationships, to the same other ends (or to the other copy when both ends are replaced),
 * and the figure and its connections then show the copies. The original elements and
 * relationships stay in the model and on the other views. One undo step.
 */
public final class ReplaceWithCopy {

    public record Planned(EditsCommand command, List<String> elements, int relationships) {
    }

    private ReplaceWithCopy() {
    }

    public static Planned plan(Set<IDiagramModelArchimateObject> figures) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        Map<IArchimateConcept, IArchimateConcept> copies = new LinkedHashMap<>();
        Map<IDiagramModelArchimateObject, IArchimateElement> figureCopies = new LinkedHashMap<>();
        List<String> names = new ArrayList<>();

        // the elements: one copy per element (several figures of it share that copy)
        for(IDiagramModelArchimateObject figure : figures) {
            IArchimateElement original = figure.getArchimateElement();
            if(original == null || !(original.eContainer() instanceof IFolder folder)) {
                continue;
            }
            IArchimateElement copy = (IArchimateElement)copies.get(original);
            if(copy == null) {
                copy = copyOf(original);
                copies.put(original, copy);
                names.add(RuleFixes.label(original));
                IArchimateElement add = copy;
                edits.add(new EditsCommand.Edit(() -> folder.getElements().add(add), () -> folder.getElements().remove(add)));
            }
            figureCopies.put(figure, copy);
        }

        // the relationships drawn by the figures' connections (and by connections onto those)
        Set<IDiagramModelArchimateConnection> connections = new LinkedHashSet<>();
        for(IDiagramModelArchimateObject figure : figureCopies.keySet()) {
            collect(figure.getSourceConnections(), connections);
            collect(figure.getTargetConnections(), connections);
        }
        Map<IArchimateRelationship, IArchimateRelationship> relationshipCopies = new LinkedHashMap<>();
        for(IDiagramModelArchimateConnection connection : connections) {
            IArchimateRelationship original = connection.getArchimateRelationship();
            if(original != null && !relationshipCopies.containsKey(original) && original.eContainer() instanceof IFolder) {
                IArchimateRelationship copy = copyOf(original);
                relationshipCopies.put(original, copy);
                copies.put(original, copy);
            }
        }
        for(var entry : relationshipCopies.entrySet()) {
            IArchimateRelationship original = entry.getKey();
            IArchimateRelationship copy = entry.getValue();
            IFolder folder = (IFolder)original.eContainer();
            IArchimateConcept source = copies.getOrDefault(original.getSource(), original.getSource());
            IArchimateConcept target = copies.getOrDefault(original.getTarget(), original.getTarget());
            edits.add(new EditsCommand.Edit(() -> {
                copy.connect(source, target);
                folder.getElements().add(copy);
            }, () -> {
                folder.getElements().remove(copy);
                copy.disconnect();
            }));
        }

        // the view now shows the copies
        for(var entry : figureCopies.entrySet()) {
            IDiagramModelArchimateObject figure = entry.getKey();
            IArchimateElement original = figure.getArchimateElement();
            IArchimateElement copy = entry.getValue();
            edits.add(new EditsCommand.Edit(() -> figure.setArchimateElement(copy), () -> figure.setArchimateElement(original)));
        }
        for(IDiagramModelArchimateConnection connection : connections) {
            IArchimateRelationship original = connection.getArchimateRelationship();
            IArchimateRelationship copy = relationshipCopies.get(original);
            if(copy != null) {
                edits.add(new EditsCommand.Edit(() -> connection.setArchimateRelationship(copy),
                        () -> connection.setArchimateRelationship(original)));
            }
        }
        return new Planned(new EditsCommand("Replace with a copy", edits), names, relationshipCopies.size());
    }

    private static void collect(List<IDiagramModelConnection> from, Set<IDiagramModelArchimateConnection> into) {
        for(IDiagramModelConnection connection : from) {
            if(connection instanceof IDiagramModelArchimateConnection archimate && into.add(archimate)) {
                collect(archimate.getSourceConnections(), into);
                collect(archimate.getTargetConnections(), into);
            }
        }
    }

    /** An identical concept with a new id (name kept as it is: no "(copy)"), not yet in the model. */
    @SuppressWarnings("unchecked")
    static <T extends IArchimateConcept> T copyOf(T original) {
        T copy = EcoreUtil.copy(original);
        ((IIdentifier)copy).setId(((IIdentifier)IArchimateFactory.eINSTANCE.create(original.eClass())).getId());
        if(copy instanceof IArchimateRelationship relationship) {
            relationship.setSource(null);
            relationship.setTarget(null);
        }
        return copy;
    }
}
