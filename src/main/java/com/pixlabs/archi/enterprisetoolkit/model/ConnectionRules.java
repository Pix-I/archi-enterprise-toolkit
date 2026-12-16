package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IJunction;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.connectors.Json;

/**
 * The validation rules, drawn in the patterns model (views and groupings with
 * {@code template = rule}) and turned into /rules.json inside this bundle by the build (see
 * src/build/rules.xsl and rules.md).
 * <p>
 * Every rule has a name, a severity, a documentation with links, and a diagram type scope:
 * the diagram types it applies to, or every type when it lists none. An inactive rule is
 * listed in the Validation rules window but never checked. There are three kinds:
 * <ul>
 * <li>a connection rule ({@link Rule}) describes a relationship drawn on a view that breaks
 * the rule: its type, its ends' types, and conditions on the ends and on itself;</li>
 * <li>an element rule ({@link ElementRule}) checks each element drawn on a view: the
 * properties it must have, a connection it must have on the view, a real name;</li>
 * <li>a view rule ({@link ViewRule}) counts the elements of some types on a view.</li>
 * </ul>
 * Conditions are written as in patterns ({@link Channels#fitsRule}): keys and values ignore
 * case, "a, b" means any of them, and "default" means no value.
 */
public final class ConnectionRules {

    static final String CONFIG = "/rules.json";

    public enum Severity {
        INFO, WARNING, ERROR;

        /** "Error" */
        public String label() {
            return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
        }
    }

    public enum Kind {
        CONNECTION("Connection"), ELEMENT("Element"), VIEW("Whole view");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** A link to an outside source about a rule. */
    public record WebLink(String label, String url) {
    }

    /**
     * What every rule has: its name, kind, whether it is checked, severity, the diagram types
     * it applies to (none: every type), its documentation and links, and where it is drawn in
     * the patterns model (its view, and its grouping's figure on that view, or "").
     */
    public record Info(String name, Kind kind, boolean active, Severity severity, List<String> diagramTypes,
            String documentation, List<WebLink> links, String viewId, String groupingId) {

        /** Whether the rule applies to a view of the diagram type (null: a view without one). */
        public boolean appliesTo(String diagramType) {
            if(diagramTypes.isEmpty()) {
                return true;
            }
            String key = diagramType == null ? null : key(diagramType);
            return key != null && diagramTypes.stream().anyMatch(t -> key(t).equals(key));
        }

        /** "All diagram types", or the diagram types. */
        public String scope() {
            return diagramTypes.isEmpty() ? "All diagram types" : String.join(", ", diagramTypes);
        }
    }

    /** A rule of any kind. */
    public sealed interface ValidationRule permits Rule, ElementRule, ViewRule {

        Info info();

        default String name() {
            return info().name();
        }

        default Severity severity() {
            return info().severity();
        }

        /** What the rule checks, in a sentence. */
        String summary();

        /** The rule's fix, or null. */
        Fix fix();
    }

    /**
     * A condition: a property the object must have, written as in patterns (see
     * {@link Channels#fitsRule}). realizedBy: when not empty, the property is read from the
     * elements of these types that realize the element (a service's component), and one of
     * them fitting is enough.
     */
    public record Condition(String key, String value, Set<String> realizedBy) {

        public Condition(String key, String value) {
            this(key, value, Set.of());
        }

        boolean matches(IProperties object) {
            if(!realizedBy.isEmpty()) {
                if(!(object instanceof IArchimateConcept concept)) {
                    return false;
                }
                return concept.getTargetRelationships().stream()
                        .filter(r -> r instanceof com.archimatetool.model.IRealizationRelationship
                                && realizedBy.contains(r.getSource().eClass().getName()))
                        .map(IArchimateRelationship::getSource)
                        .anyMatch(realizer -> Channels.fitsRule(realizer.getProperties(), key, value));
            }
            return Channels.fitsRule(object.getProperties(), key, value);
        }

        /** "Status is Existing or none", "access-channel is customer (on the Application Component realizing it)" */
        String describe() {
            List<String> values = new ArrayList<>();
            for(String v : value.split(",")) {
                String s = v.strip();
                if(!s.isEmpty()) {
                    values.add(s.equalsIgnoreCase(Channels.DEFAULT) ? "none" : s);
                }
            }
            return key + " is " + String.join(" or ", values)
                    + (realizedBy.isEmpty() ? "" : " (on the " + typesText(realizedBy, false) + " realizing it)");
        }
    }

    public enum FixType {
        REMOVE("Remove"),
        UPDATE_PROPERTY("Update property"),
        UPDATE_RELATIONSHIP("Update relationship"),
        CREATE_OBJECT("Create object"),
        CHANGE_TYPE("Change type");

        private final String label;

        FixType(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        static FixType of(String type) {
            return valueOf(type.toUpperCase(Locale.ROOT).replace('-', '_'));
        }
    }

    /**
     * A rule's fix. Which fields are used depends on the type:
     * <ul>
     * <li>UPDATE_PROPERTY: element ("source", "target" or "both"), key, value (proposed, may be null);</li>
     * <li>UPDATE_RELATIONSHIP: relationship (the type to change to);</li>
     * <li>CREATE_OBJECT: name ("{source}" and "{target}" are replaced by the ends' names),
     *     elementType, sourceRelationship and targetRelationship (null: the relationship's own type);</li>
     * <li>CHANGE_TYPE (element rules only): elementType (the type to change the element to).</li>
     * </ul>
     */
    public record Fix(FixType type, String element, String key, String value, String relationship,
            String name, String elementType, String sourceRelationship, String targetRelationship) {

        /** What the fix does, in general (not for one relationship). */
        public String describe() {
            return switch(type) {
                case REMOVE -> "Fix: removes the relationship from the model and every view.";
                case UPDATE_PROPERTY -> "Fix: sets the property \"" + key + "\" of the " + ("both".equals(element) ? "source and target"
                        : element == null ? "source" : element) + (value == null ? "" : " (proposed: \"" + value + "\")") + ".";
                case UPDATE_RELATIONSHIP -> "Fix: changes the relationship to " + typeLabel(relationship) + ".";
                case CREATE_OBJECT -> "Fix: puts " + article(typeLabel(elementType)) + " named \"" + name
                        + "\" between the two elements, and moves the relationship to it.";
                case CHANGE_TYPE -> "Fix: changes the element to " + article(typeLabel(elementType)) + ", on every view.";
            };
        }
    }

    /**
     * A connection rule: a relationship of one of the relationships, from a source of one of
     * the sourceTypes to a target of one of the targetTypes, the source, target and
     * relationship fitting their conditions. requiredProperties: when not empty, the rule
     * matches only relationships missing one of these properties (absent or empty).
     */
    public record Rule(Info info, Set<String> sourceTypes, Set<String> relationships, Set<String> targetTypes,
            List<Condition> sourceConditions, List<Condition> targetConditions, List<Condition> connectionConditions,
            List<String> requiredProperties, Fix fix) implements ValidationRule {

        boolean matches(IArchimateRelationship relationship) {
            return relationships.contains(relationship.eClass().getName())
                    && relationship.getSource() instanceof IArchimateElement source
                    && relationship.getTarget() instanceof IArchimateElement target
                    && sourceTypes.contains(source.eClass().getName())
                    && targetTypes.contains(target.eClass().getName())
                    && hasAll(source, sourceConditions)
                    && hasAll(target, targetConditions)
                    && hasAll(relationship, connectionConditions)
                    && (requiredProperties.isEmpty() || !missing(relationship, requiredProperties).isEmpty());
        }

        @Override
        public String summary() {
            String text = capital(article(typesText(sourceTypes, false))) + where(sourceConditions) + " with "
                    + (relationships.size() == ALL_RELATIONSHIPS ? "any relationship" : article(relationshipsText(relationships)) + " relationship")
                    + where(connectionConditions) + " to " + article(typesText(targetTypes, false)) + where(targetConditions);
            return requiredProperties.isEmpty() ? text + "."
                    : text + ", when the relationship has no " + String.join(" or no ", requiredProperties) + " property.";
        }

        static boolean hasAll(IProperties element, List<Condition> wanted) {
            for(Condition condition : wanted) {
                if(!condition.matches(element)) {
                    return false;
                }
            }
            return true;
        }

        /** The keys the object lacks: no property with that key, or only empty values. */
        static List<String> missing(IProperties object, List<String> keys) {
            List<String> missing = new ArrayList<>();
            for(String key : keys) {
                boolean found = false;
                for(IProperty actual : object.getProperties()) {
                    if(key.equalsIgnoreCase(actual.getKey()) && actual.getValue() != null && !actual.getValue().isBlank()) {
                        found = true;
                        break;
                    }
                }
                if(!found) {
                    missing.add(key);
                }
            }
            return missing;
        }
    }

    /** A connection an element must have on the view: one of these relationships, to or from an element of these types. */
    public record Link(Set<String> relationships, Set<String> types) {
    }

    /**
     * An element rule: each element of these types (fitting the conditions) drawn on the view
     * must have the required properties, the required link when there is one, and a real name
     * when realName is set (see {@link ConnectionRules#defaultName}). A rule with a Change type
     * fix and none of these checks lists every such element, to change its type.
     */
    public record ElementRule(Info info, Set<String> types, List<Condition> conditions, List<String> requiredProperties,
            Link requiredLink, boolean realName, Fix fix) implements ValidationRule {

        /** Whether the rule checks something, rather than only proposing a Change type fix. */
        boolean checks() {
            return realName || !requiredProperties.isEmpty() || requiredLink != null;
        }

        boolean applies(IArchimateElement element) {
            return types.contains(element.eClass().getName()) && Rule.hasAll(element, conditions);
        }

        @Override
        public String summary() {
            String each = "Each " + typesText(types, false) + where(conditions) + " on the view";
            List<String> needs = new ArrayList<>();
            if(realName) {
                needs.add("a real name (not empty, not Archi's default name)");
            }
            if(!requiredProperties.isEmpty()) {
                needs.add("the " + String.join(", ", requiredProperties) + (requiredProperties.size() == 1 ? " property" : " properties"));
            }
            if(requiredLink != null) {
                needs.add((requiredLink.relationships().size() == ALL_RELATIONSHIPS ? "a relationship"
                        : article(relationshipsText(requiredLink.relationships())) + " relationship")
                        + " drawn to or from " + article(typesText(requiredLink.types(), false)));
            }
            if(needs.isEmpty()) {
                return each + " is listed" + (fix != null && fix.type() == FixType.CHANGE_TYPE
                        ? ": use " + article(typeLabel(fix.elementType())) + " instead." : ".");
            }
            return each + " must have " + String.join(", and ", needs) + ".";
        }

        /** What the element lacks, e.g. "no Owner property", or null when it breaks nothing. */
        String broken(IArchimateElement element, Set<IArchimateRelationship> drawn) {
            List<String> problems = new ArrayList<>();
            if(realName && !(element instanceof IJunction)) {
                String name = element.getName() == null ? "" : element.getName().trim();
                if(name.isEmpty()) {
                    problems.add("no name");
                }
                else if(defaultName(element, name)) {
                    problems.add("default name, rename it");
                }
            }
            List<String> missing = Rule.missing(element, requiredProperties);
            if(!missing.isEmpty()) {
                problems.add("no " + String.join(", ", missing) + (missing.size() == 1 ? " property" : " properties"));
            }
            if(requiredLink != null && drawn.stream().noneMatch(r -> linked(element, r))) {
                problems.add(requiredLink.types().size() <= 3
                        ? "not linked to " + String.join(" or ", requiredLink.types().stream().sorted()
                                .map(t -> typeLabel(t).toLowerCase(Locale.ROOT)).toList()) + " on the view"
                        : "not linked as required on the view");
            }
            if(!checks() && fix != null && fix.type() == FixType.CHANGE_TYPE && !element.eClass().getName().equals(fix.elementType())) {
                problems.add("use " + typeLabel(fix.elementType()).toLowerCase(Locale.ROOT) + " instead");
            }
            return problems.isEmpty() ? null : String.join("; ", problems);
        }

        private boolean linked(IArchimateElement element, IArchimateRelationship relationship) {
            if(!requiredLink.relationships().contains(relationship.eClass().getName())) {
                return false;
            }
            return (relationship.getSource() == element && requiredLink.types().contains(relationship.getTarget().eClass().getName()))
                    || (relationship.getTarget() == element && requiredLink.types().contains(relationship.getSource().eClass().getName()));
        }
    }

    /**
     * A view rule: how many elements of these types (fitting the conditions) a view may hold,
     * each element counted once however often it is drawn. min or max may be null.
     */
    public record ViewRule(Info info, Set<String> types, List<Condition> conditions, Integer min, Integer max) implements ValidationRule {

        boolean counts(IArchimateElement element) {
            return types.contains(element.eClass().getName()) && Rule.hasAll(element, conditions);
        }

        boolean broken(int count) {
            return (min != null && count < min) || (max != null && count > max);
        }

        /** "max 9", "min 1", "between 1 and 9" */
        public String limits() {
            if(min != null && max != null) {
                return min.equals(max) ? "exactly " + min : "between " + min + " and " + max;
            }
            return max != null ? "max " + max : "min " + min;
        }

        @Override
        public String summary() {
            String what = typesText(types, true) + where(conditions);
            if(max != null && max == 0 && min == null) {
                return "A view holds no " + what + ".";
            }
            if(min != null && max != null) {
                return "A view holds " + (min.equals(max) ? "exactly " + min : "between " + min + " and " + max) + " " + what + ".";
            }
            return "A view holds " + (max != null ? "at most " + max : "at least " + min) + " " + what + ".";
        }

        @Override
        public Fix fix() {
            return null;
        }
    }

    /** An element rule broken by an element drawn on a view, and what the element lacks. */
    public record ElementFinding(IArchimateElement element, ElementRule rule, String problem) {
    }

    /** A view rule broken by a view: how many elements it counted. */
    public record ViewFinding(ViewRule rule, int count) {
    }

    /** A rule broken by a relationship drawn on a view. */
    public record Finding(IArchimateRelationship relationship, Rule rule) {
    }

    /** The broken rules on one view, checked as a diagram type (null: only the rules for every type). */
    public record ViewResult(IArchimateDiagramModel view, String diagramType, List<Finding> findings, List<ViewFinding> viewFindings,
            List<ElementFinding> elementFindings) {
    }

    // ---------------------------------------------------------------- default names

    /** " (copy)", appended by Archi to a pasted or duplicated element's name, any number of times. */
    private static final java.util.regex.Pattern COPIES = java.util.regex.Pattern.compile("(\\s*\\(copy\\))+$", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** Element type name -> its lower-case default names: "application component", and Archi's own (translated) name. */
    private static Map<String, Set<String>> defaultNames;

    /**
     * Whether the name is the default name Archi gives a new element ("Application Component",
     * "Node"...), upper and lower case ignored, with or without " (copy)" appended (once or
     * more). The element's own type's default name always counts; another type's only when it
     * has several words ("Application Component", kept when an element's type is changed), so
     * a business object can still be called "Contract" or "Product".
     */
    static boolean defaultName(IArchimateElement element, String name) {
        String stripped = COPIES.matcher(name.trim()).replaceAll("").trim().toLowerCase(Locale.ROOT);
        if(stripped.isEmpty()) {
            return true; // a copy of an element without a name: "(copy)"
        }
        for(Map.Entry<String, Set<String>> type : defaultNames().entrySet()) {
            if(type.getValue().contains(stripped) && (type.getKey().equals(element.eClass().getName()) || stripped.contains(" "))) {
                return true;
            }
        }
        return false;
    }

    private static synchronized Map<String, Set<String>> defaultNames() {
        if(defaultNames == null) {
            Map<String, Set<String>> names = new LinkedHashMap<>();
            for(EClass eClass : elementClasses()) {
                Set<String> ofType = new java.util.HashSet<>();
                ofType.add(eClass.getName().replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT));
                try {
                    String label = com.archimatetool.editor.ui.ArchiLabelProvider.INSTANCE.getDefaultName(eClass);
                    if(label != null && !label.isBlank()) {
                        ofType.add(label.trim().toLowerCase(Locale.ROOT));
                    }
                }
                catch(Throwable notRunningInArchi) {
                    // outside Archi (tests): the English name above
                }
                names.put(eClass.getName(), Set.copyOf(ofType));
            }
            defaultNames = Collections.unmodifiableMap(names);
        }
        return defaultNames;
    }

    private static List<EClass> elementClasses() {
        List<EClass> result = new ArrayList<>();
        for(org.eclipse.emf.ecore.EClassifier classifier : IArchimatePackage.eINSTANCE.getEClassifiers()) {
            if(classifier instanceof EClass eClass && !eClass.isAbstract()
                    && IArchimatePackage.eINSTANCE.getArchimateElement().isSuperTypeOf(eClass)) {
                result.add(eClass);
            }
        }
        return result;
    }

    // ---------------------------------------------------------------- texts

    private static final int ALL_RELATIONSHIPS = 11;

    /** The groups of element types, as the rules name them, for the summaries. */
    private static final Map<String, Set<String>> GROUPS = Map.of(
            "business element", Set.of("BusinessActor", "BusinessRole", "BusinessCollaboration", "BusinessInterface",
                    "BusinessProcess", "BusinessFunction", "BusinessInteraction", "BusinessEvent", "BusinessService",
                    "BusinessObject", "Contract", "Representation", "Product"),
            "application element", Set.of("ApplicationComponent", "ApplicationCollaboration", "ApplicationInterface",
                    "ApplicationFunction", "ApplicationInteraction", "ApplicationProcess", "ApplicationEvent",
                    "ApplicationService", "DataObject"),
            "technology element", Set.of("Node", "Device", "SystemSoftware", "TechnologyCollaboration", "TechnologyInterface",
                    "Path", "CommunicationNetwork", "TechnologyFunction", "TechnologyProcess", "TechnologyInteraction",
                    "TechnologyEvent", "TechnologyService", "Artifact"),
            "physical element", Set.of("Equipment", "Facility", "DistributionNetwork", "Material"));

    private static String key(String text) {
        return text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /** ApplicationComponent -> "Application Component" */
    static String typeLabel(String type) {
        return type == null ? "" : type.replaceFirst("Relationship$", "").replaceAll("([a-z])([A-Z])", "$1 $2");
    }

    /**
     * Element types as words: "any element", "business element", "technology or physical
     * element", "Application Component or Node", "one of 7 element types". plural: for counts.
     */
    static String typesText(Set<String> types, boolean plural) {
        Set<String> left = new LinkedHashSet<>(types);
        left.remove("Grouping");
        left.remove("Junction");
        if(left.size() >= elementClasses().size() - 2) {
            return plural ? "elements" : "element";
        }
        List<String> parts = new ArrayList<>();
        for(var group : List.of("business element", "application element", "technology element", "physical element")) {
            if(left.containsAll(GROUPS.get(group))) {
                parts.add(group.replace(" element", ""));
                left.removeAll(GROUPS.get(group));
            }
        }
        String groups = parts.isEmpty() ? "" : String.join(" or ", parts) + (plural ? " elements" : " element");
        if(left.isEmpty()) {
            return groups;
        }
        if(left.size() > 4) {
            return (groups.isEmpty() ? "" : groups + " or ") + "one of " + left.size() + " element types";
        }
        String named = String.join(" or ", left.stream().sorted().map(t -> typeLabel(t) + (plural ? "s" : "")).toList());
        return groups.isEmpty() ? named : groups + " or " + named;
    }

    static String relationshipsText(Set<String> relationships) {
        if(relationships.size() > 4) {
            Set<String> others = new java.util.TreeSet<>(List.of("AccessRelationship", "AggregationRelationship", "AssignmentRelationship",
                    "AssociationRelationship", "CompositionRelationship", "FlowRelationship", "InfluenceRelationship",
                    "RealizationRelationship", "ServingRelationship", "SpecializationRelationship", "TriggeringRelationship"));
            others.removeAll(relationships);
            return "non-" + String.join(", non-", others.stream().map(r -> typeLabel(r).toLowerCase(Locale.ROOT)).toList());
        }
        return String.join(" or ", relationships.stream().map(r -> typeLabel(r).toLowerCase(Locale.ROOT)).toList());
    }

    private static String where(List<Condition> conditions) {
        return conditions.isEmpty() ? "" : " (" + String.join(", ", conditions.stream().map(Condition::describe).toList()) + ")";
    }

    private static String article(String words) {
        if(words.isEmpty() || words.startsWith("one of") || words.startsWith("any")) {
            return words;
        }
        return ("aeiouAEIOU".indexOf(words.charAt(0)) >= 0 ? "an " : "a ") + words;
    }

    private static String capital(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    // ---------------------------------------------------------------- loading

    private static ConnectionRules instance;

    /** Every rule, in the patterns model's order. */
    private final List<ValidationRule> all;

    ConnectionRules(List<ValidationRule> all) {
        this.all = List.copyOf(all);
    }

    /** Forgets the rules read, so the next use reads them again (after Sync patterns). */
    public static synchronized void reload() {
        instance = null;
    }

    /** The rules built into this bundle, or synced from the release branch (read once). */
    public static synchronized ConnectionRules get() throws Exception {
        if(instance == null) {
            instance = load();
        }
        return instance;
    }

    static ConnectionRules load() throws Exception {
        try(InputStream in = PatternFiles.open("rules.json")) {
            if(in == null) {
                return new ConnectionRules(List.of());
            }
            return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    /** The rules of a rules.json text. */
    static ConnectionRules parse(String json) {
        Map<?, ?> root = (Map<?, ?>)Json.parse(json);
        List<ValidationRule> rules = new ArrayList<>();
        for(Object item : list(root.get("rules"))) {
            Map<?, ?> rule = (Map<?, ?>)item;
            Kind kind = Kind.valueOf(text(rule, "kind").toUpperCase(Locale.ROOT));
            List<WebLink> links = new ArrayList<>();
            for(Object link : list(rule.get("links"))) {
                links.add(new WebLink(text((Map<?, ?>)link, "label"), text((Map<?, ?>)link, "url")));
            }
            Info info = new Info(text(rule, "name"), kind, !Boolean.FALSE.equals(rule.get("active")),
                    Severity.valueOf(text(rule, "severity").toUpperCase(Locale.ROOT)), strings(rule.get("diagramTypes")),
                    text(rule, "documentation"), List.copyOf(links), text(rule, "view"), text(rule, "grouping"));
            Set<String> sourceTypes = Set.copyOf(strings(rule.get("sourceTypes")));
            List<String> required = strings(rule.get("requiredProperties"));
            Fix fix = fix(rule.get("fix"));
            switch(kind) {
                case CONNECTION -> rules.add(new Rule(info, sourceTypes, Set.copyOf(strings(rule.get("connectionTypes"))),
                        Set.copyOf(strings(rule.get("targetTypes"))), conditions(rule, "source"), conditions(rule, "target"),
                        conditions(rule, "relationship"), required, fix));
                case ELEMENT -> {
                    Map<?, ?> link = (Map<?, ?>)rule.get("requiredLink");
                    rules.add(new ElementRule(info, sourceTypes, conditions(rule, "source"), required,
                            link == null ? null : new Link(Set.copyOf(strings(link.get("connectionTypes"))), Set.copyOf(strings(link.get("elementTypes")))),
                            Boolean.TRUE.equals(rule.get("realName")), fix));
                }
                case VIEW -> rules.add(new ViewRule(info, sourceTypes, conditions(rule, "source"), number(rule.get("min")), number(rule.get("max"))));
            }
        }
        return new ConnectionRules(rules);
    }

    private static List<?> list(Object value) {
        return value instanceof List<?> list ? list : List.of();
    }

    private static List<String> strings(Object value) {
        return list(value).stream().map(String::valueOf).toList();
    }

    private static String text(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value == null ? "" : value.toString();
    }

    private static Integer number(Object value) {
        return value instanceof Number n ? n.intValue() : null;
    }

    private static List<Condition> conditions(Map<?, ?> rule, String end) {
        List<Condition> result = new ArrayList<>();
        for(Object item : list(rule.get("conditions"))) {
            Map<?, ?> condition = (Map<?, ?>)item;
            if(end.equals(condition.get("end"))) {
                result.add(new Condition(text(condition, "key"), text(condition, "value"), Set.copyOf(strings(condition.get("realizedBy")))));
            }
        }
        return List.copyOf(result);
    }

    private static Fix fix(Object value) {
        if(!(value instanceof Map<?, ?> fix)) {
            return null;
        }
        return new Fix(FixType.of(text(fix, "type")), attribute(fix, "element"), attribute(fix, "key"), attribute(fix, "value"),
                attribute(fix, "relationship"), attribute(fix, "name"), attribute(fix, "elementType"),
                attribute(fix, "sourceRelationship"), attribute(fix, "targetRelationship"));
    }

    private static String attribute(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value == null ? null : value.toString();
    }

    // ---------------------------------------------------------------- checking

    public boolean isEmpty() {
        return all.isEmpty();
    }

    /** Every rule, active or not, in the patterns model's order. */
    public List<ValidationRule> all() {
        return all;
    }

    /** Whether some active rule applies to views of the diagram type (null: views without one). */
    public boolean hasRulesFor(String diagramType) {
        return all.stream().anyMatch(r -> r.info().active() && r.info().appliesTo(diagramType));
    }

    private <T extends ValidationRule> List<T> active(Class<T> kind, String diagramType) {
        return all.stream().filter(kind::isInstance).map(kind::cast)
                .filter(r -> r.info().active() && r.info().appliesTo(diagramType)).toList();
    }

    /** The active connection rules for a diagram type (null: only those for every type). */
    public List<Rule> rulesFor(String diagramType) {
        return active(Rule.class, diagramType);
    }

    /** The active view rules for a diagram type. */
    public List<ViewRule> viewRulesFor(String diagramType) {
        return active(ViewRule.class, diagramType);
    }

    /** The active element rules for a diagram type. */
    public List<ElementRule> elementRulesFor(String diagramType) {
        return active(ElementRule.class, diagramType);
    }

    /** The rules of the diagram type this relationship breaks, in the model's order. */
    public List<Rule> broken(String diagramType, IArchimateRelationship relationship) {
        return rulesFor(diagramType).stream().filter(rule -> rule.matches(relationship)).toList();
    }

    /** The rules broken by what is drawn on the view, checked as the diagram type (each relationship once). */
    public ViewResult check(IArchimateDiagramModel view, String diagramType) {
        Set<IArchimateRelationship> relationships = new LinkedHashSet<>();
        Set<IArchimateElement> elements = new LinkedHashSet<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            EObject object = it.next();
            if(object instanceof IDiagramModelArchimateConnection connection
                    && connection.getArchimateRelationship() instanceof IArchimateRelationship relationship
                    && relationship.getSource() instanceof IArchimateElement
                    && relationship.getTarget() instanceof IArchimateElement) {
                relationships.add(relationship);
            }
            else if(object instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
                elements.add(figure.getArchimateElement());
            }
        }
        List<Finding> findings = new ArrayList<>();
        for(IArchimateRelationship relationship : relationships) {
            for(Rule rule : broken(diagramType, relationship)) {
                findings.add(new Finding(relationship, rule));
            }
        }
        List<ViewFinding> viewFindings = new ArrayList<>();
        for(ViewRule rule : viewRulesFor(diagramType)) {
            int count = (int)elements.stream().filter(rule::counts).count();
            if(rule.broken(count)) {
                viewFindings.add(new ViewFinding(rule, count));
            }
        }
        List<ElementFinding> elementFindings = new ArrayList<>();
        for(ElementRule rule : elementRulesFor(diagramType)) {
            for(IArchimateElement element : elements) {
                String problem = rule.applies(element) ? rule.broken(element, relationships) : null;
                if(problem != null) {
                    elementFindings.add(new ElementFinding(element, rule, problem));
                }
            }
        }
        return new ViewResult(view, diagramType, List.copyOf(findings), List.copyOf(viewFindings), List.copyOf(elementFindings));
    }
}
