package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Remove unused elements: the elements of a model drawn on no view, deleted with their
 * relationships (and the relationships linked to those). Relationships drawn on no view
 * between elements that stay are kept. One undo step.
 */
public final class UnusedElements {

    public record Planned(EditsCommand command, List<IArchimateElement> elements, int relationships) {
    }

    private UnusedElements() {
    }

    /** The model's elements on no view, in the model tree's order. */
    public static List<IArchimateElement> find(IArchimateModel model) {
        List<IArchimateElement> unused = new ArrayList<>();
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement element && element.getReferencingDiagramComponents().isEmpty()) {
                unused.add(element);
            }
        }
        return unused;
    }

    public static Planned plan(List<IArchimateElement> elements) {
        Set<IArchimateRelationship> relationships = new LinkedHashSet<>();
        for(IArchimateElement element : elements) {
            collect(element, relationships);
        }
        List<EditsCommand.Edit> edits = new ArrayList<>();
        // the relationships first (those linked to a relationship before it), then the elements
        List<IArchimateRelationship> ordered = new ArrayList<>(relationships);
        java.util.Collections.reverse(ordered);
        for(IArchimateRelationship relationship : ordered) {
            if(relationship.eContainer() instanceof IFolder folder) {
                IArchimateConcept source = relationship.getSource();
                IArchimateConcept target = relationship.getTarget();
                int[] index = new int[1];
                edits.add(new EditsCommand.Edit(() -> {
                    index[0] = folder.getElements().indexOf(relationship);
                    folder.getElements().remove(relationship);
                    relationship.disconnect();
                }, () -> {
                    relationship.connect(source, target);
                    folder.getElements().add(index[0], relationship);
                }));
            }
        }
        for(IArchimateElement element : elements) {
            if(element.eContainer() instanceof IFolder folder) {
                int[] index = new int[1];
                edits.add(new EditsCommand.Edit(() -> {
                    index[0] = folder.getElements().indexOf(element);
                    folder.getElements().remove(element);
                }, () -> folder.getElements().add(index[0], element)));
            }
        }
        return new Planned(new EditsCommand("Remove unused elements", edits), List.copyOf(elements), relationships.size());
    }

    /** The concept's relationships, and those linked to them, in the order they can be put back. */
    private static void collect(IArchimateConcept concept, Set<IArchimateRelationship> into) {
        List<IArchimateRelationship> linked = new ArrayList<>(concept.getSourceRelationships());
        linked.addAll(concept.getTargetRelationships());
        for(IArchimateRelationship relationship : linked) {
            if(into.add(relationship)) {
                collect(relationship, into);
            }
        }
    }
}
