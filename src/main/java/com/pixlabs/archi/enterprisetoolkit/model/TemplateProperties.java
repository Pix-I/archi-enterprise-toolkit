package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.gef.EditPart;

import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IGrouping;
import com.archimatetool.model.IProperty;
import com.archimatetool.model.util.ArchimateModelUtils;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Template properties (template project only): the properties that make a Grouping a pattern
 * or a technology stack of its own ({@code template} and its matching rules), read from the
 * grouping and written back as one undo step. The layout is the one the build reads
 * (src/build/patterns.xsl):
 * <ul>
 * <li>technology stack: {@code template = technology-stack}, {@code elementType} (the element
 * types it fits) and every other {@code key = value} a property the element must have;</li>
 * <li>technical pattern: {@code template = technical-pattern}, {@code connectionType} (relationship types),
 * {@code source.<key>} / {@code target.<key>} (properties the ends must have) and every other
 * {@code key = value} a property the relationship must have. All optional.</li>
 * </ul>
 */
final class TemplateProperties {

    static final String TEMPLATE = "template";
    static final String ELEMENT_TYPE = "elementType";
    static final String CONNECTION_TYPE = "connectionType";

    /** The rules as the wizard shows them. */
    record Rules(String kind, List<EClass> elementTypes, List<String[]> stackRules, List<EClass> connectionTypes,
            List<String[]> sourceRules, List<String[]> targetRules, List<String[]> relationshipRules) {
    }

    /** What the grouping's figures hold: how many {source} and {target} there are. */
    record Ends(int sources, int targets, EClass sourceType, List<String> targetNames) {
    }

    private TemplateProperties() {
    }

    /** The grouping a selected item stands for (a figure on a view, or the element in the model tree), or null. */
    static IGrouping groupingOf(Object item) {
        Object object = item instanceof EditPart part ? part.getModel() : item;
        if(object instanceof IDiagramModelArchimateObject figure) {
            object = figure.getArchimateElement();
        }
        return object instanceof IGrouping grouping ? grouping : null;
    }

    /** Whether the item is a grouping of the template project. */
    static boolean isTemplateGrouping(Object item) {
        IGrouping grouping = groupingOf(item);
        return grouping != null && TemplateViews.isTemplateProject(grouping.getArchimateModel()) && !RuleProperties.isRule(grouping);
    }

    /** The {source} and {target} drawn inside the grouping's figures (on every view). */
    static Ends ends(IGrouping grouping) {
        // counted as elements: one element can be drawn several times ({source} with its own labels)
        java.util.Set<com.archimatetool.model.IArchimateElement> sources = new java.util.LinkedHashSet<>();
        java.util.Set<com.archimatetool.model.IArchimateElement> targets = new java.util.LinkedHashSet<>();
        EClass sourceType = null;
        IArchimateModel model = grouping.getArchimateModel();
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() == grouping) {
                for(var inside = figure.eAllContents(); inside.hasNext();) {
                    if(inside.next() instanceof IDiagramModelArchimateObject child && child.getArchimateElement() != null) {
                        String name = String.valueOf(child.getArchimateElement().getName()).strip();
                        if(TemplateViews.isSourceName(name)) {
                            sources.add(child.getArchimateElement());
                            sourceType = sourceType == null ? child.getArchimateElement().eClass() : sourceType;
                        }
                        else if(TemplateViews.isTargetName(name)) {
                            targets.add(child.getArchimateElement());
                        }
                    }
                }
            }
        }
        return new Ends(sources.size(), targets.size(), sourceType,
                targets.stream().map(e -> String.valueOf(e.getName()).strip()).toList());
    }

    /** The rules the grouping has now, read both ways (as a stack and as a pattern). */
    static Rules read(IGrouping grouping) {
        String kind = null;
        List<EClass> elementTypes = new ArrayList<>();
        List<EClass> connectionTypes = new ArrayList<>();
        List<String[]> stackRules = new ArrayList<>();
        List<String[]> sourceRules = new ArrayList<>();
        List<String[]> targetRules = new ArrayList<>();
        List<String[]> relationshipRules = new ArrayList<>();
        for(IProperty property : grouping.getProperties()) {
            String key = String.valueOf(property.getKey()).strip();
            String value = property.getValue() == null ? "" : property.getValue().strip();
            if(key.isEmpty()) {
                continue;
            }
            String lower = key.toLowerCase(Locale.ROOT);
            if(TemplateStatus.isKey(key)) {
                continue; // the status is not a rule
            }
            if(lower.equals(TEMPLATE.toLowerCase(Locale.ROOT))) {
                kind = kind == null ? value.toLowerCase(Locale.ROOT) : kind;
            }
            else if(lower.equals(ELEMENT_TYPE.toLowerCase(Locale.ROOT))) {
                elementTypes.addAll(types(value, elementTypes(), false));
            }
            else if(lower.equals(CONNECTION_TYPE.toLowerCase(Locale.ROOT))) {
                connectionTypes.addAll(types(value, relationshipTypes(), true));
            }
            else {
                stackRules.add(new String[] {key, value});
                if(lower.startsWith("source.") && key.length() > 7) {
                    sourceRules.add(new String[] {key.substring(7).strip(), value});
                }
                else if(lower.startsWith("target.") && key.length() > 7) {
                    targetRules.add(new String[] {key.substring(7).strip(), value});
                }
                else {
                    relationshipRules.add(new String[] {key, value});
                }
            }
        }
        return new Rules(kind, elementTypes, stackRules, connectionTypes, sourceRules, targetRules, relationshipRules);
    }

    /** The properties to give the grouping, in order: template first, then the rules. */
    static List<String[]> properties(Rules rules) {
        List<String[]> result = new ArrayList<>();
        result.add(new String[] {TEMPLATE, rules.kind()});
        if(TemplateViews.STACK.equals(rules.kind())) {
            result.add(new String[] {ELEMENT_TYPE, String.join(", ", rules.elementTypes().stream().map(TemplateViews::configName).toList())});
            result.addAll(rules.stackRules());
        }
        else {
            if(!rules.connectionTypes().isEmpty()) {
                result.add(new String[] {CONNECTION_TYPE, String.join(", ", rules.connectionTypes().stream().map(TemplateProperties::relationshipName).toList())});
            }
            rules.sourceRules().forEach(r -> result.add(new String[] {"source." + r[0], r[1]}));
            rules.targetRules().forEach(r -> result.add(new String[] {"target." + r[0], r[1]}));
            result.addAll(rules.relationshipRules());
        }
        return result;
    }

    /**
     * Renames the grouping and replaces its properties with the new ones (all the grouping's
     * properties are template properties: template and its rules). One undo step.
     */
    static EditsCommand command(IGrouping grouping, String name, List<String[]> properties) {
        String oldName = grouping.getName();
        List<IProperty> oldProperties = List.copyOf(grouping.getProperties());
        List<IProperty> newProperties = new ArrayList<>();
        for(String[] p : properties) {
            newProperties.add(com.archimatetool.model.IArchimateFactory.eINSTANCE.createProperty(p[0], p[1]));
        }
        // the status stays, just after template
        for(IProperty old : oldProperties) {
            if(TemplateStatus.isKey(old.getKey()) && newProperties.stream().noneMatch(p -> TemplateStatus.isKey(p.getKey()))) {
                int at = 0;
                while(at < newProperties.size() && !TEMPLATE.equalsIgnoreCase(String.valueOf(newProperties.get(at).getKey()).strip())) {
                    at++;
                }
                newProperties.add(Math.min(at + 1, newProperties.size()), com.archimatetool.model.IArchimateFactory.eINSTANCE.createProperty(old.getKey(), old.getValue()));
            }
        }
        List<EditsCommand.Edit> edits = new ArrayList<>();
        if(!String.valueOf(oldName).equals(name)) {
            edits.add(new EditsCommand.Edit(() -> grouping.setName(name), () -> grouping.setName(oldName)));
        }
        edits.add(new EditsCommand.Edit(() -> {
            grouping.getProperties().clear();
            grouping.getProperties().addAll(newProperties);
        }, () -> {
            grouping.getProperties().clear();
            grouping.getProperties().addAll(oldProperties);
        }));
        return new EditsCommand("Template properties", edits);
    }

    /** The element types a stack can fit: every ArchiMate element type but junction. */
    static List<EClass> elementTypes() {
        return TemplateViews.elementTypes();
    }

    /** The relationship types, as Archi lists them. */
    static List<EClass> relationshipTypes() {
        return List.of(ArchimateModelUtils.getRelationsClasses());
    }

    /** As connectionType writes a relationship type: FlowRelationship -> flow. */
    static String relationshipName(EClass type) {
        return TemplateViews.configName(type).replaceAll("-relationship$", "");
    }

    /**
     * The types named in a comma-separated list, matched as the build does: application-component,
     * ApplicationComponent or Application Component; for relationships, with or without "Relationship".
     * Unknown names are left out.
     */
    static List<EClass> types(String list, List<EClass> known, boolean relationships) {
        Set<EClass> found = new LinkedHashSet<>();
        for(String raw : list.split(",")) {
            String key = raw.replaceAll("[^A-Za-z]", "").toLowerCase(Locale.ROOT);
            if(key.isEmpty()) {
                continue;
            }
            if(relationships && !key.endsWith("relationship")) {
                key += "relationship";
            }
            for(EClass type : known) {
                if(type.getName().toLowerCase(Locale.ROOT).equals(key)) {
                    found.add(type);
                }
            }
        }
        return List.copyOf(found);
    }

    /** "key = value" lines, one per rule. */
    static String lines(List<String[]> rules) {
        StringBuilder text = new StringBuilder();
        for(String[] r : rules) {
            text.append(text.length() == 0 ? "" : "\n").append(r[0]).append(" = ").append(r[1]);
        }
        return text.toString();
    }

    /**
     * The rules written one per line as key = value (or key: value); blank lines skipped.
     * Throws IllegalArgumentException naming the first line that isn't one.
     */
    static List<String[]> parse(String text) {
        List<String[]> rules = new ArrayList<>();
        for(String line : text.split("\\R")) {
            if(line.isBlank()) {
                continue;
            }
            int at = line.indexOf('=') >= 0 ? line.indexOf('=') : line.indexOf(':');
            String key = at < 0 ? "" : line.substring(0, at).strip();
            String value = at < 0 ? "" : line.substring(at + 1).strip();
            if(key.isEmpty() || value.isEmpty()) {
                throw new IllegalArgumentException(line.strip());
            }
            rules.add(new String[] {key, value});
        }
        return rules;
    }
}
