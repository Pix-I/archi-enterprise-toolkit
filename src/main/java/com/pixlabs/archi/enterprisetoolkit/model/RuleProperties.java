package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.gef.EditPart;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDocumentable;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IGrouping;
import com.archimatetool.model.INameable;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * A validation rule of the template project (the patterns model): a view or a grouping with
 * {@code template = rule} (see rules.md and src/build/rules.xsl). Reads what a rule's view or
 * grouping has (its properties, and what is drawn: {source}, {target} and the relationship
 * between them), writes it back as one undo step, and creates a new rule view.
 */
final class RuleProperties {

    static final String RULE = "rule";

    /** The kinds of rule, as the dialog offers them. */
    enum Kind {
        CONNECTION("A connection between two elements", "{source} and {target}, and the relationship between them that breaks the rule"),
        ELEMENT("An element that lacks something", "{source} alone: each such element must have properties, a link or a real name"),
        VIEW("Too many or too few elements on a view", "{source} alone, with a minimum and/or maximum: the elements of its type on a view are counted");

        final String label;
        final String hint;

        Kind(String label, String hint) {
            this.label = label;
            this.hint = hint;
        }
    }

    /** What a rule's view or grouping draws: the kind, {source}'s and {target}'s types, and the relationships between them. */
    record Drawn(int sources, int targets, EClass sourceType, EClass targetType, List<EClass> relationships, List<String> conditions) {

        /** "{source} (Application Component) -- Flow --> {target} (Node)" */
        String describe() {
            if(sources != 1) {
                return sources == 0 ? "Nothing yet: draw an element named {source} (and {target} for a connection rule)."
                        : "{source} is drawn " + sources + " times: draw it once.";
            }
            String source = "{source} (" + TemplateViews.label(sourceType) + ")";
            if(targets == 0) {
                return source + " alone";
            }
            if(targets > 1) {
                return source + ", and {target} " + targets + " times: draw it once.";
            }
            String target = "{target} (" + TemplateViews.label(targetType) + ")";
            return relationships.isEmpty() ? source + " and " + target + ", with no relationship drawn between them"
                    : source + " -- " + String.join(" / ", relationships.stream().map(TemplateViews::label).toList()) + " --> " + target;
        }
    }

    /** Every field of a rule, as text ("" when not given). */
    record Values(String name, String severity, boolean active, List<String> diagramTypes, String elementType, String targetElementType,
            String connectionType, String requiredProperties, String linkConnectionType, String linkElementType, boolean realName,
            String min, String max, String fix, String fixElement, String fixKey, String fixValue, String fixRelationship,
            String fixName, String fixElementType, String fixSource, String fixTarget, String documentation, List<String> links) {

        /** The rule's properties, in a fixed order, the empty ones left out. */
        List<String[]> properties() {
            List<String[]> result = new ArrayList<>();
            add(result, "template", RULE);
            add(result, "severity", severity);
            if(!active) {
                add(result, "active", "false");
            }
            add(result, DiagramTypes.PROPERTY, String.join(", ", diagramTypes));
            for(String link : links) {
                add(result, "link", link);
            }
            add(result, "elementType", elementType);
            add(result, "targetElementType", targetElementType);
            add(result, "connectionType", connectionType);
            add(result, "requiredProperties", requiredProperties);
            add(result, "requiredLink.connectionType", linkElementType.isBlank() ? "" : linkConnectionType);
            add(result, "requiredLink.elementType", linkElementType);
            if(realName) {
                add(result, "realName", "true");
            }
            add(result, "min", min);
            add(result, "max", max);
            add(result, "fix", fix);
            if(!fix.isBlank()) {
                add(result, "fix.element", fixElement);
                add(result, "fix.key", fixKey);
                add(result, "fix.value", fixValue);
                add(result, "fix.relationship", fixRelationship);
                add(result, "fix.name", fixName);
                add(result, "fix.elementType", fixElementType);
                add(result, "fix.source", fixSource);
                add(result, "fix.target", fixTarget);
            }
            return result;
        }

        private static void add(List<String[]> list, String key, String value) {
            if(value != null && !value.isBlank()) {
                list.add(new String[] {key, value.strip()});
            }
        }
    }

    /** The keys this file writes (lower case); source.*, target.* and relationship.* conditions are kept as they are. */
    private static final Set<String> KEYS = Set.of("template", "severity", "active", "diagramtype", "link", "elementtype", "targetelementtype",
            "connectiontype", "requiredproperties", "requiredlink.connectiontype", "requiredlink.elementtype", "realname", "min", "max", "fix",
            "fix.element", "fix.key", "fix.value", "fix.relationship", "fix.name", "fix.elementtype", "fix.source", "fix.target");

    private RuleProperties() {
    }

    /**
     * What a selected item stands for as a rule: a view (in the model tree, or the background of
     * its open diagram), or a grouping (its figure, or the element in the model tree); null
     * otherwise or outside the template project.
     */
    static IProperties ownerOf(Object item) {
        Object object = item instanceof EditPart part ? part.getModel() : item;
        if(object instanceof IDiagramModelArchimateObject figure) {
            object = figure.getArchimateElement();
        }
        if(object instanceof IArchimateDiagramModel || object instanceof IGrouping) {
            IArchimateModel model = ((com.archimatetool.model.IArchimateModelObject)object).getArchimateModel();
            return TemplateViews.isTemplateProject(model) ? (IProperties)object : null;
        }
        return null;
    }

    /** Whether the item is a view or grouping of the template project that is (or could become) a rule. */
    static boolean isRuleCandidate(Object item) {
        IProperties owner = ownerOf(item);
        if(owner == null) {
            return false;
        }
        String template = TemplateViews.template(owner);
        return template == null || template.isBlank() || RULE.equalsIgnoreCase(template.strip());
    }

    /** Whether the view or grouping is a rule (template = rule). */
    static boolean isRule(IProperties owner) {
        String template = TemplateViews.template(owner);
        return template != null && RULE.equalsIgnoreCase(template.strip());
    }

    private static String get(IProperties owner, String key) {
        List<String> all = all(owner, key);
        return all.isEmpty() ? "" : all.get(0);
    }

    private static List<String> all(IProperties owner, String key) {
        List<String> values = new ArrayList<>();
        for(IProperty property : owner.getProperties()) {
            if(key.equalsIgnoreCase(String.valueOf(property.getKey()).strip()) && property.getValue() != null) {
                values.add(property.getValue().strip());
            }
        }
        return values;
    }

    /** What the view or grouping has now. */
    static Values read(IProperties owner) {
        String active = get(owner, "active").toLowerCase(Locale.ROOT);
        List<String> types = new ArrayList<>();
        for(String type : get(owner, DiagramTypes.PROPERTY).split(",")) {
            if(!type.isBlank()) {
                types.add(type.strip());
            }
        }
        return new Values(((INameable)owner).getName() == null ? "" : ((INameable)owner).getName().strip(),
                get(owner, "severity").isEmpty() ? "error" : get(owner, "severity").toLowerCase(Locale.ROOT),
                !(active.equals("false") || active.equals("no") || active.equals("off")), types,
                get(owner, "elementType"), get(owner, "targetElementType"), get(owner, "connectionType"), get(owner, "requiredProperties"),
                get(owner, "requiredLink.connectionType"), get(owner, "requiredLink.elementType"),
                get(owner, "realName").equalsIgnoreCase("true"), get(owner, "min"), get(owner, "max"),
                get(owner, "fix").toLowerCase(Locale.ROOT), get(owner, "fix.element"), get(owner, "fix.key"), get(owner, "fix.value"),
                get(owner, "fix.relationship"), get(owner, "fix.name"), get(owner, "fix.elementType"), get(owner, "fix.source"),
                get(owner, "fix.target"),
                ((IDocumentable)owner).getDocumentation() == null ? "" : ((IDocumentable)owner).getDocumentation().strip(),
                all(owner, "link"));
    }

    /** What the rule's view or grouping draws (a grouping: inside its figures, on every view). */
    static Drawn drawn(IProperties owner) {
        List<EObject> roots = new ArrayList<>();
        if(owner instanceof IArchimateDiagramModel view) {
            roots.add(view);
        }
        else if(owner instanceof IGrouping grouping) {
            for(var it = grouping.getArchimateModel().eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() == grouping) {
                    roots.add(figure);
                }
            }
        }
        int sources = 0;
        int targets = 0;
        IArchimateElement source = null;
        IArchimateElement target = null;
        Set<EClass> relationships = new LinkedHashSet<>();
        List<IDiagramModelArchimateConnection> connections = new ArrayList<>();
        for(EObject root : roots) {
            for(var it = root.eAllContents(); it.hasNext();) {
                EObject object = it.next();
                if(object instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
                    String name = String.valueOf(figure.getArchimateElement().getName()).strip();
                    if(name.equals("{source}")) {
                        sources++;
                        source = figure.getArchimateElement();
                    }
                    else if(name.equals("{target}")) {
                        targets++;
                        target = figure.getArchimateElement();
                    }
                }
                else if(object instanceof IDiagramModelArchimateConnection connection) {
                    connections.add(connection);
                }
            }
        }
        List<String> conditions = new ArrayList<>();
        for(IDiagramModelArchimateConnection connection : connections) {
            IArchimateRelationship relationship = connection.getArchimateRelationship();
            if(relationship != null && source != null && target != null && relationship.getSource() == source && relationship.getTarget() == target) {
                relationships.add(relationship.eClass());
                for(IProperty p : relationship.getProperties()) {
                    conditions.add("relationship: " + p.getKey() + " = " + p.getValue());
                }
            }
        }
        if(source != null) {
            for(IProperty p : source.getProperties()) {
                conditions.add("{source}: " + p.getKey() + " = " + p.getValue());
            }
        }
        if(target != null) {
            for(IProperty p : target.getProperties()) {
                conditions.add("{target}: " + p.getKey() + " = " + p.getValue());
            }
        }
        for(IProperty p : owner.getProperties()) {
            String key = String.valueOf(p.getKey()).strip();
            if(key.matches("(?i)(source|target|relationship)\\..+")) {
                conditions.add("rule: " + key + " = " + p.getValue());
            }
        }
        return new Drawn(sources, targets, source == null ? null : source.eClass(), target == null ? null : target.eClass(),
                List.copyOf(relationships), List.copyOf(conditions));
    }

    /** Replaces the rule's name, documentation and properties (conditions kept), as one undo step. */
    static EditsCommand command(IProperties owner, Values values) {
        INameable named = (INameable)owner;
        IDocumentable documented = (IDocumentable)owner;
        String oldName = named.getName();
        String oldDocumentation = documented.getDocumentation();
        List<IProperty> old = new ArrayList<>(owner.getProperties());
        List<IProperty> kept = new ArrayList<>();
        for(IProperty property : old) {
            if(!KEYS.contains(String.valueOf(property.getKey()).strip().toLowerCase(Locale.ROOT))) {
                kept.add(property);
            }
        }
        List<IProperty> replacement = new ArrayList<>();
        for(String[] p : values.properties()) {
            replacement.add(property(p[0], p[1]));
        }
        replacement.addAll(kept);
        return new EditsCommand("Rule properties", List.of(new EditsCommand.Edit(() -> {
            named.setName(values.name().strip());
            documented.setDocumentation(values.documentation().strip());
            owner.getProperties().clear();
            owner.getProperties().addAll(replacement);
        }, () -> {
            named.setName(oldName);
            documented.setDocumentation(oldDocumentation);
            owner.getProperties().clear();
            owner.getProperties().addAll(old);
        })));
    }

    private static IProperty property(String key, String value) {
        IProperty property = IArchimateFactory.eINSTANCE.createProperty();
        property.setKey(key);
        property.setValue(value);
        return property;
    }

    /**
     * A new rule view: {source} (and {target}, linked by the relationship, drawn in red for a
     * connection rule), with the rule's properties and documentation.
     */
    static TemplateViews.Created create(IArchimateModel model, IFolder folder, Values values, Kind kind, EClass source,
            EClass relationship, EClass target) {
        List<String[]> properties = values.properties();
        properties.remove(0); // template, which the builder adds
        return TemplateViews.rule(model, folder, values.name(), properties, values.documentation(), source,
                kind == Kind.CONNECTION ? relationship : null, kind == Kind.CONNECTION ? target : null);
    }

    /** The default element type of a new rule. */
    static EClass defaultSource() {
        return IArchimatePackage.Literals.APPLICATION_COMPONENT;
    }
}
