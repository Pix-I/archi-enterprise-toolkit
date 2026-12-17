package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.expressions.PropertyTester;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.gef.EditPart;

import com.archimatetool.model.IApplicationComponent;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;

/**
 * The patterns and technology stacks linked to an application: those whose {source} is
 * named after the application in braces in the patterns model (its appName or shortAppName in
 * the applications CSV, case and extra spaces ignored), e.g. {CRM} for the application
 * component CRM. Right-click an application component >
 * Linked patterns... lists them ({@link LinkedPatternsDialog}).
 * <p>
 * As a property tester, "linkedPatternsApplicable" is true for an application component, on a
 * view or in the model tree.
 */
public class LinkedPatterns extends PropertyTester {

    /** A linked template: whether it is a technology stack, and its row (what it is made of, its ends' types). */
    record Linked(boolean stack, TemplateListDialog.Row row) {

        String name() {
            return row.cells()[0];
        }

        String kind() {
            return stack ? "Technology stack" : "Technical pattern";
        }

        /** "Node ({target})", or the targets' types; "-" for a technology stack. */
        String targets() {
            if(row.targets().isEmpty()) {
                return "-";
            }
            List<String> parts = new ArrayList<>();
            row.targets().forEach((key, type) -> parts.add(TemplateListDialog.label(type) + " ({" + key + "})"));
            return String.join(", ", parts);
        }
    }

    @Override
    public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
        return applicationOf(receiver) != null;
    }

    /** The application component of a selection item (a figure, an edit part or the element), or null. */
    static IArchimateElement applicationOf(Object item) {
        Object object = item instanceof EditPart part ? part.getModel() : item;
        if(object instanceof IDiagramModelArchimateObject figure) {
            object = figure.getArchimateElement();
        }
        return object instanceof IApplicationComponent component ? component : null;
    }

    /** The application a template is linked to: the name in its {<application>} source, or null. */
    static String applicationOf(IDiagramModelContainer root) {
        for(var it = root.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
                String application = TemplateViews.linkedApplication(figure.getArchimateElement().getName());
                if(application != null) {
                    return application;
                }
            }
        }
        return null;
    }

    /** The technical patterns, then the technology stacks, linked to the application (by name). */
    static List<Linked> of(String application) throws Exception {
        return of(List.of(application));
    }

    /** The same, for an application known by several names (its appName and shortAppName in the CSV). */
    static List<Linked> of(List<String> names) throws Exception {
        Set<String> wanted = new HashSet<>();
        for(String name : names) {
            if(name != null && !name.isBlank()) {
                wanted.add(DuplicateNames.normalise(name));
            }
        }
        List<Linked> result = new ArrayList<>();
        for(TemplateListDialog.Kind kind : TemplateListDialog.Kind.values()) {
            for(TemplateListDialog.Row row : TemplateListDialog.rows(kind)) {
                String linked = applicationOf(row.root());
                if(linked != null && wanted.contains(DuplicateNames.normalise(linked))) {
                    result.add(new Linked(kind == TemplateListDialog.Kind.STACKS, row));
                }
            }
        }
        return result;
    }

    /**
     * The names an application is known by: the name given, and, when the applications CSV has an
     * application of that name or short name, its appName and shortAppName.
     */
    static List<String> names(String name) {
        List<String> names = new ArrayList<>(List.of(name));
        try {
            String wanted = DuplicateNames.normalise(name);
            for(FindMyApplication.Application application : FindMyApplication.applications()) {
                if(DuplicateNames.normalise(application.name()).equals(wanted) || DuplicateNames.normalise(application.shortName()).equals(wanted)) {
                    for(String other : List.of(application.name(), application.shortName())) {
                        if(!other.isBlank() && names.stream().noneMatch(n -> DuplicateNames.normalise(n).equals(DuplicateNames.normalise(other)))) {
                            names.add(other);
                        }
                    }
                    break;
                }
            }
        }
        catch(Exception ex) {
            org.eclipse.core.runtime.ILog.of(LinkedPatterns.class).warn("Could not read the applications: " + ex.getMessage());
        }
        return names;
    }

    /** Every application some template is linked to, as written in the patterns model (sorted, case ignored). */
    static Set<String> applications() throws Exception {
        java.util.TreeSet<String> names = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for(TemplateListDialog.Kind kind : TemplateListDialog.Kind.values()) {
            for(TemplateListDialog.Row row : TemplateListDialog.rows(kind)) {
                String linked = applicationOf(row.root());
                if(linked != null) {
                    names.add(linked);
                }
            }
        }
        return names;
    }

    /**
     * The names the target lists start with: for each target, an element of its type the source
     * already has a relationship to (one drawn on the view first), each used once; none when the
     * source has none.
     */
    static Map<String, String> defaultTargets(IArchimateElement source, Map<String, EClass> targets, IArchimateDiagramModel view) {
        Map<String, String> names = new LinkedHashMap<>();
        if(source == null || source.getArchimateModel() == null) {
            return names;
        }
        Set<IArchimateElement> onView = new HashSet<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
                onView.add(figure.getArchimateElement());
            }
        }
        Set<IArchimateElement> used = new HashSet<>();
        for(Map.Entry<String, EClass> target : targets.entrySet()) {
            IArchimateElement best = null;
            for(IArchimateRelationship relationship : source.getSourceRelationships()) {
                if(relationship.getTarget() instanceof IArchimateElement end && end.eClass() == target.getValue() && !used.contains(end)
                        && end.getName() != null && !end.getName().isBlank()) {
                    if(best == null || (onView.contains(end) && !onView.contains(best))) {
                        best = end;
                    }
                }
            }
            if(best != null) {
                used.add(best);
                names.put(target.getKey(), best.getName().strip());
            }
        }
        return names;
    }
}
