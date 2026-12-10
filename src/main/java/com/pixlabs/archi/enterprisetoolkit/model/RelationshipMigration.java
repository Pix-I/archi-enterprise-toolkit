package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EClass;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.util.ArchimateModelUtils;

/**
 * Migrates relationships to the current ArchiMate rules when views are imported into
 * another model.
 * <p>
 * When Archi opens an Archi 3 model (ArchiMate 2.1) it renames the old types (Used by
 * becomes Serving, Realisation becomes Realization, Infrastructure Service becomes
 * Technology Service...), but keeps relationships that ArchiMate 3 no longer allows
 * between their two ends, such as a Location assigned to an element. Such a
 * relationship becomes the first type of its list below that is allowed between its
 * ends, or else Association, which is allowed between any two elements. A relationship
 * that is already allowed is not changed.
 */
final class RelationshipMigration {

    private RelationshipMigration() {
    }

    private static final IArchimatePackage P = IArchimatePackage.eINSTANCE;

    /** For each type, the closest types to try, best first (Association comes last for all). */
    private static final Map<EClass, List<EClass>> CLOSEST = Map.ofEntries(
            Map.entry(P.getAssignmentRelationship(), List.of(P.getRealizationRelationship(), P.getAggregationRelationship(), P.getServingRelationship())),
            Map.entry(P.getRealizationRelationship(), List.of(P.getAssignmentRelationship(), P.getServingRelationship(), P.getInfluenceRelationship())),
            Map.entry(P.getServingRelationship(), List.of(P.getFlowRelationship(), P.getTriggeringRelationship())),
            Map.entry(P.getTriggeringRelationship(), List.of(P.getFlowRelationship())),
            Map.entry(P.getFlowRelationship(), List.of(P.getTriggeringRelationship(), P.getServingRelationship())),
            Map.entry(P.getCompositionRelationship(), List.of(P.getAggregationRelationship(), P.getAssignmentRelationship())),
            Map.entry(P.getAggregationRelationship(), List.of(P.getCompositionRelationship(), P.getAssignmentRelationship())),
            Map.entry(P.getAccessRelationship(), List.of()),
            Map.entry(P.getInfluenceRelationship(), List.of(P.getRealizationRelationship())),
            Map.entry(P.getSpecializationRelationship(), List.of()),
            Map.entry(P.getAssociationRelationship(), List.of()));

    /** True for a model saved by Archi 3 or earlier (model version before 4.0.0). */
    static boolean isArchi3(String version) {
        if(version == null || version.isBlank()) {
            return false;
        }
        try {
            return Integer.parseInt(version.trim().split("\\.")[0]) < 4;
        }
        catch(NumberFormatException ex) {
            return false;
        }
    }

    /** The type to use for a relationship of this type between these ends: itself when allowed. */
    static EClass type(EClass type, IArchimateConcept source, IArchimateConcept target) {
        if(allowed(source, target, type)) {
            return type;
        }
        for(EClass closest : CLOSEST.getOrDefault(type, List.of())) {
            if(allowed(source, target, closest)) {
                return closest;
            }
        }
        if(allowed(source, target, P.getAssociationRelationship())) {
            return P.getAssociationRelationship();
        }
        return type; // nothing is allowed between these ends: leave it as it is
    }

    /** Whether a relationship type is allowed between two concepts. */
    interface Rules {
        boolean allowed(IArchimateConcept source, IArchimateConcept target, EClass type);
    }

    /** Archi's own rules; tests outside Archi replace them (Archi's table needs its bundle). */
    static Rules rules = ArchimateModelUtils::isValidRelationship;

    private static boolean allowed(IArchimateConcept source, IArchimateConcept target, EClass type) {
        return rules.allowed(source, target, type);
    }

    /** "Serving" for ServingRelationship. */
    static String name(EClass type) {
        return type.getName().replaceFirst("Relationship$", "");
    }

    /** The migrated relationships, grouped by old and new type, for the import report. */
    static final class Log {
        private static final int EXAMPLES = 3;
        private final Map<String, List<String>> changes = new LinkedHashMap<>();

        void add(IArchimateRelationship relationship, EClass type) {
            changes.computeIfAbsent(name(relationship.eClass()) + " → " + name(type), k -> new ArrayList<>())
                    .add(label(relationship.getSource()) + " → " + label(relationship.getTarget()));
        }

        boolean isEmpty() {
            return changes.isEmpty();
        }

        int size() {
            return changes.values().stream().mapToInt(List::size).sum();
        }

        String report(boolean archi3) {
            int count = size();
            StringBuilder out = new StringBuilder();
            out.append(count).append(count == 1 ? " relationship was" : " relationships were")
               .append(" migrated to the current ArchiMate rules")
               .append(archi3 ? " (the views come from an Archi 3 model)" : "")
               .append(", as the old type is no longer allowed between its ends:");
            for(Map.Entry<String, List<String>> change : changes.entrySet()) {
                List<String> ends = change.getValue();
                out.append("\n• ").append(ends.size()).append(" × ").append(change.getKey()).append(": ")
                   .append(String.join("; ", ends.subList(0, Math.min(EXAMPLES, ends.size()))));
                if(ends.size() > EXAMPLES) {
                    out.append("; and ").append(ends.size() - EXAMPLES).append(" more");
                }
            }
            return out.toString();
        }

        private static String label(IArchimateConcept concept) {
            String name = concept.getName() == null || concept.getName().isBlank() ? "(no name)" : concept.getName();
            return name + " (" + name(concept.eClass()) + ")";
        }
    }
}
