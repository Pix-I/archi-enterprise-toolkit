package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.LinkedHashMap;
import java.util.Map;
import com.pixlabs.archi.enterprisetoolkit.Features;
import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IDiagramModel;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.eclipse.core.expressions.PropertyTester;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.gef.EditPart;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateModelObject;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelComponent;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IGrouping;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Create new template view, in the template project (a model whose file is named
 * patterns.archimate, i.e. the patterns model): a new pattern, technology-stack or view
 * template view, with the "template" property and a starting content, built off-model and
 * added as one undo step. As a property tester,
 * {@code <test property="com.pixlabs.archi.enterprisetoolkit.inTemplateProject"/>} is true
 * for what belongs to such a model in the model tree, and {@code templateGrouping} for a
 * grouping of it (on a view or in the model tree), for Template properties....
 */
public class TemplateViews extends PropertyTester {

    /** The template project's file name. */
    public static final String FILE_NAME = "patterns.archimate";
    /** A technical pattern: how one kind of application link is built in the technology layer (Apply pattern). */
    public static final String PATTERN = "technical-pattern";
    /** The value technical patterns had before 1.144.0: still read as one (the build migrates it). */
    public static final String LEGACY_PATTERN = "pattern";
    /** An application pattern: a standard way of building an application service, suggested by Suggest application patterns. */
    public static final String APPLICATION_PATTERN = "application-pattern";
    public static final String STACK = "technology-stack";
    public static final String VIEW = "view";
    public static final String RULE = "rule";

    private static final IArchimateFactory F = IArchimateFactory.eINSTANCE;

    /** A property {source} must have for a technology stack to fit an element. */
    public record Match(String key, String value) {
    }

    /** The new view and the edits adding it with its elements and relationships. */
    public record Created(IArchimateDiagramModel view, List<EditsCommand.Edit> edits) {
    }

    @Override
    public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
        return switch(property) {
            case "inTemplateProject" -> isTemplateProject(modelOf(receiver));
            case "templateGrouping" -> TemplateProperties.isTemplateGrouping(receiver);
            case "ruleCandidate" -> RuleProperties.isRuleCandidate(receiver);
            case "templateTarget" -> TemplateKind.targetOf(receiver) != null;
            case "templateStatusTarget" -> TemplateKind.targetOf(receiver) != null && !(TemplateKind.targetOf(receiver) instanceof com.archimatetool.model.IFolder);
            case "patternRequest" -> PatternRequests.isRequest(receiver);
            default -> false;
        };
    }

    /** The model a selected item (in the model tree, or a figure) belongs to, or null. */
    public static IArchimateModel modelOf(Object item) {
        Object object = item instanceof EditPart part ? part.getModel() : item;
        return object instanceof IArchimateModelObject modelObject ? modelObject.getArchimateModel() : null;
    }

    /** Whether the model is the template project: its file is named patterns.archimate. */
    public static boolean isTemplateProject(IArchimateModel model) {
        File file = model == null ? null : model.getFile();
        return file != null && file.getName().equalsIgnoreCase(FILE_NAME);
    }

    /** Where a new view goes: the selected views folder, the selected view's folder, else the Views folder. */
    public static IFolder folderFor(Object item, IArchimateModel model) {
        Object object = item instanceof EditPart part ? part.getModel() : item;
        EObject at = object instanceof IFolder folder ? folder
                : object instanceof IArchimateDiagramModel view ? view.eContainer() : null;
        if(at instanceof IFolder folder && isUnderViews(folder)) {
            return folder;
        }
        return model.getFolder(FolderType.DIAGRAMS);
    }

    private static boolean isUnderViews(IFolder folder) {
        EObject at = folder;
        while(at instanceof IFolder f) {
            if(f.getType() == FolderType.DIAGRAMS) {
                return true;
            }
            at = f.eContainer();
        }
        return false;
    }

    /** The names of the model's templates (views and groupings with a "template" property), lower case. */
    public static Set<String> templateNames(IArchimateModel model) {
        Set<String> names = new LinkedHashSet<>();
        for(var it = model.eAllContents(); it.hasNext();) {
            EObject object = it.next();
            if((object instanceof IArchimateDiagramModel || object instanceof IGrouping) && template((IProperties)object) != null) {
                names.add(normalize(((com.archimatetool.model.INameable)object).getName()));
            }
        }
        return names;
    }

    /** The view template of the diagram type already in the model, or null. */
    public static IArchimateDiagramModel viewTemplateOf(IArchimateModel model, String diagramType) {
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateDiagramModel view && VIEW.equalsIgnoreCase(String.valueOf(template(view)).strip())
                    && diagramType.equalsIgnoreCase(String.valueOf(DiagramTypes.typeOf(view)).strip())) {
                return view;
            }
        }
        return null;
    }

    /** Whether a "template" value is a technical pattern ("technical-pattern", or the older "pattern"). */
    public static boolean isTechnicalPattern(String kind) {
        String k = kind == null ? "" : kind.strip().toLowerCase(Locale.ROOT);
        return PATTERN.equals(k) || LEGACY_PATTERN.equals(k);
    }

    /**
     * The value of the "template" property, or null. A view without one takes the one of the
     * nearest folder holding it that has one, unless it holds template groupings (then only they
     * count), as the build reads the patterns model.
     */
    static String template(IProperties object) {
        String own = ownTemplate(object);
        if(own != null || !(object instanceof IArchimateDiagramModel view)) {
            return own;
        }
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof com.archimatetool.model.IDiagramModelArchimateObject figure && figure.getArchimateElement() instanceof IGrouping grouping
                    && ownTemplate(grouping) != null) {
                return null;
            }
        }
        for(EObject at = view.eContainer(); at instanceof com.archimatetool.model.IFolder folder; at = folder.eContainer()) {
            String inherited = ownTemplate(folder);
            if(inherited != null) {
                return inherited;
            }
        }
        return null;
    }

    /** The value of the object's own "template" property, or null. */
    static String ownTemplate(IProperties object) {
        for(IProperty property : object.getProperties()) {
            if("template".equalsIgnoreCase(String.valueOf(property.getKey()).strip())) {
                return property.getValue();
            }
        }
        return null;
    }

    static String normalize(String name) {
        return name == null ? "" : name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /** The element types a {source} or {target} can have (no junction). */
    public static List<EClass> elementTypes() {
        List<EClass> types = new ArrayList<>();
        for(EClass type : com.archimatetool.model.util.ArchimateModelUtils.getAllArchimateClasses()) {
            if(type != IArchimatePackage.Literals.JUNCTION) {
                types.add(type);
            }
        }
        return types;
    }

    /** The relationships allowed from source to target, Serving and Flow first. */
    public static List<EClass> relationships(EClass source, EClass target) {
        List<EClass> allowed = new ArrayList<>();
        for(EClass type : com.archimatetool.model.util.ArchimateModelUtils.getRelationsClasses()) {
            if(com.archimatetool.model.util.ArchimateModelUtils.isValidRelationship(source, target, type)) {
                allowed.add(type);
            }
        }
        for(EClass first : List.of(IArchimatePackage.Literals.FLOW_RELATIONSHIP, IArchimatePackage.Literals.SERVING_RELATIONSHIP)) {
            if(allowed.remove(first)) {
                allowed.add(0, first);
            }
        }
        return allowed;
    }

    /** The colours marking the ends on a template: {source} dark green, {target} red, both with white text. */
    public static final String SOURCE_FILL = "#1B5E20";
    public static final String TARGET_FILL = "#C62828";
    public static final String END_FONT = "#FFFFFF";

    /** A pattern's target: {target}, or {target1}, {target2}... for a pattern with several targets. */
    private static final java.util.regex.Pattern TARGET_NAME = java.util.regex.Pattern.compile("\\{target(\\d*)\\}");

    /**
     * The end a template element's name stands for: "source" for {source} (or {<application>}), "target" for
     * {target}, "target1", "target2"... for {target1}, {target2}...; null for any other name.
     */
    public static String endKey(String name) {
        String n = name == null ? "" : name.strip();
        if(SOURCE_NAME.matcher(n).matches()) {
            return "source";
        }
        java.util.regex.Matcher m = TARGET_NAME.matcher(n);
        if(m.matches()) {
            return m.group(1).startsWith("0") ? null : "target" + m.group(1);
        }
        return applicationInBraces(n) != null ? "source" : null;
    }

    /**
     * {source}, or {CRM} where CRM is an application of the applications CSV (its appName or
     * shortAppName, case and extra spaces ignored): the source of a pattern or technology stack
     * linked to the application component CRM (right-click it > Linked patterns...). The older
     * {source="CRM"} (also {source='CRM'} and {source=CRM}) is still read.
     */
    private static final java.util.regex.Pattern SOURCE_NAME = java.util.regex.Pattern.compile(
            "\\{source(?:\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\"'}]*)))?\\}");

    /** {<application>}: a name in braces, to check against the applications. */
    private static final java.util.regex.Pattern APPLICATION_NAME = java.util.regex.Pattern.compile("\\{([^{}]+)\\}");

    /** The application {<application>} names, when it is one of the applications CSV, else null. */
    private static String applicationInBraces(String name) {
        java.util.regex.Matcher m = APPLICATION_NAME.matcher(name);
        if(!m.matches() || m.group(1).isBlank()) {
            return null;
        }
        String application = m.group(1).strip().replaceAll("\\s+", " ");
        return FindMyApplication.names().contains(DuplicateNames.normalise(application)) ? application : null;
    }

    /** Whether the name is {source}, or {<application>} (or {source="<application>"}). */
    public static boolean isSourceName(String name) {
        return "source".equals(endKey(name));
    }

    /** The application {<application>} (or {source="<application>"}) names (spaces collapsed), or null for any other name. */
    public static String linkedApplication(String name) {
        String n = name == null ? "" : name.strip();
        java.util.regex.Matcher m = SOURCE_NAME.matcher(n);
        if(!m.matches()) {
            return TARGET_NAME.matcher(n).matches() ? null : applicationInBraces(n);
        }
        String application = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3);
        return application == null || application.isBlank() ? null : application.strip().replaceAll("\\s+", " ");
    }

    /** Whether the name is {target}, {target1}, {target2}... */
    public static boolean isTargetName(String name) {
        String key = endKey(name);
        return key != null && key.startsWith("target");
    }

    /**
     * What is wrong with a technical pattern's targets, given the names of its target elements
     * (one per element): null when it has one {target}, or {target1} to {targetN} (N at least 2)
     * each once and no plain {target}.
     */
    public static String targetProblem(java.util.Collection<String> names) {
        List<String> keys = names.stream().map(TemplateViews::endKey).toList();
        long plain = keys.stream().filter("target"::equals).count();
        List<String> numbered = keys.stream().filter(k -> k != null && !k.equals("target")).toList();
        if(numbered.isEmpty()) {
            return plain == 1 ? null : "needs one {target} (or {target1}, {target2}... for several targets); has " + plain;
        }
        if(plain > 0) {
            return "has {target} and numbered targets: use {target1}, {target2}... only";
        }
        if(numbered.size() < 2) {
            return "has only " + numbered.get(0).replace("target", "{target") + "}: name it {target}, or add {target2}";
        }
        for(int i = 1; i <= numbered.size(); i++) {
            if(!numbered.contains("target" + i)) {
                return "the numbered targets must be {target1} to {target" + numbered.size() + "}, each once";
            }
        }
        return null;
    }

    /** Whether the figure is a template's {source} or one of its targets ({target}, {target1}...). */
    public static boolean isEnd(Object object) {
        return object instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null
                && endKey(figure.getArchimateElement().getName()) != null;
    }

    /**
     * When the "Colour applied ends" feature is on: the figures of the source (dark green) and
     * the target (red, may be null) on the view, white text. As an edit that finds the figures
     * when it runs, so figures drawn by the edits before it are coloured too; undo puts the old
     * colours back. Null when the feature is off.
     */
    public static EditsCommand.Edit colourApplied(IDiagramModel view, IArchimateConcept source, IArchimateConcept target) {
        return colourApplied(view, source, target == null ? List.of() : List.of(target));
    }

    /** As {@link #colourApplied(IDiagramModel, IArchimateConcept, IArchimateConcept)}, for several targets. */
    public static EditsCommand.Edit colourApplied(IDiagramModel view, IArchimateConcept source, java.util.Collection<? extends IArchimateConcept> targets) {
        if(!Features.isEnabled(Features.Feature.COLOUR_APPLIED_ENDS)) {
            return null;
        }
        Map<IDiagramModelArchimateObject, String[]> old = new LinkedHashMap<>();
        return new EditsCommand.Edit(() -> {
            old.clear();
            for(var it = view.eAllContents(); it.hasNext();) {
                if(it.next() instanceof IDiagramModelArchimateObject f && f.getArchimateElement() != null
                        && (f.getArchimateElement() == source || targets.contains(f.getArchimateElement()))) {
                    old.put(f, new String[] {f.getFillColor(), f.getFontColor()});
                    f.setFillColor(f.getArchimateElement() == source ? SOURCE_FILL : TARGET_FILL);
                    f.setFontColor(END_FONT);
                }
            }
        }, () -> old.forEach((f, colours) -> {
            f.setFillColor(colours[0]);
            f.setFontColor(colours[1]);
        }));
    }

    /** Gives a {source} figure its dark green, a {target} its red (others are left as they are). */
    public static void colourEnd(IDiagramModelArchimateObject figure) {
        if(isEnd(figure)) {
            figure.setFillColor(isSourceName(figure.getArchimateElement().getName()) ? SOURCE_FILL : TARGET_FILL);
            figure.setFontColor(END_FONT);
        }
    }

    /**
     * A pattern: {source} and {target} side by side, linked by the relationship, to draw
     * what goes between them.
     */
    public static Created pattern(IArchimateModel model, IFolder folder, String name, EClass source, EClass target, EClass relationship) {
        Builder b = new Builder(model, folder, name, PATTERN);
        b.view.setDocumentation("Technical pattern: Apply pattern adds what is drawn here between two linked elements, the {source} ("
                + label(source) + ") and the {target} (" + label(target) + "). Draw what goes between them, "
                + "keeping one {source} and one {target}; elements with fixed names are shared, a name holding {source} or "
                + "{target} becomes one per pair (e.g. \"{source} gateway\"). Several targets: rename {target} to {target1} and add "
                + "{target2}...; {source} can be drawn more than once, each figure with its own label.");
        IArchimateElement s = b.element(source, "{source}");
        IArchimateElement t = b.element(target, "{target}");
        IDiagramModelArchimateObject fs = b.figure(b.view, s, 40, 40, 120, 55);
        IDiagramModelArchimateObject ft = b.figure(b.view, t, 440, 40, 120, 55);
        if(relationship != null) {
            b.connect(b.relationship(relationship, s, t), fs, ft);
        }
        return b.done();
    }

    /**
     * An application pattern: a {source} application service (the service the pattern is
     * suggested for) and the view's documentation, to replace with what the pattern is.
     * Suggest application patterns matches services against the pattern's name and
     * documentation.
     */
    public static Created applicationPattern(IArchimateModel model, IFolder folder, String name) {
        Builder b = new Builder(model, folder, name, APPLICATION_PATTERN);
        b.view.setDocumentation("Application pattern: describe here, in plain words, what this pattern is for and how it works. "
                + "Suggest application patterns compares each application service's name and documentation with this pattern's "
                + "name and this documentation, so use the words architects use for such services. {source} is the service the "
                + "pattern is suggested for: draw how the pattern builds it.");
        b.figure(b.view, b.element(IArchimatePackage.Literals.APPLICATION_SERVICE, "{source}"), 40, 40, 120, 55);
        return b.done();
    }

    /**
     * A technology stack fitting elements of the types with the properties (its matching
     * rules, on the view: elementType and each key = value): {source} (of the first type)
     * inside a "{source} server" node inside a networking zone.
     */
    public static Created stack(IArchimateModel model, IFolder folder, String name, List<EClass> types, List<Match> match) {
        return stack(model, folder, name, types, match, nodeRealizes(types.get(0)));
    }

    /** Whether a node may realize an element of the type (Archi's relationship rules). */
    public static boolean nodeRealizes(EClass source) {
        return com.archimatetool.model.util.ArchimateModelUtils.isValidRelationship(IArchimatePackage.Literals.NODE, source,
                IArchimatePackage.Literals.REALIZATION_RELATIONSHIP);
    }

    /** As config files write a type: ApplicationComponent -> application-component. */
    public static String configName(EClass type) {
        return type.getName().replaceAll("([a-z0-9])([A-Z])", "$1-$2").toLowerCase(Locale.ROOT);
    }

    static Created stack(IArchimateModel model, IFolder folder, String name, List<EClass> types, List<Match> match, boolean realize) {
        Builder b = new Builder(model, folder, name, STACK);
        List<String> typeNames = new ArrayList<>();
        StringBuilder labels = new StringBuilder();
        for(EClass type : types) {
            typeNames.add(configName(type));
            labels.append(labels.length() == 0 ? "" : " or ").append(label(type));
        }
        b.view.getProperties().add(F.createProperty("elementType", String.join(", ", typeNames)));
        StringBuilder fits = new StringBuilder();
        for(Match m : match) {
            b.view.getProperties().add(F.createProperty(m.key(), m.value()));
            fits.append(fits.length() == 0 ? "" : ", ").append(m.key()).append(" = ").append(m.value());
        }
        b.view.setDocumentation("Technology stack: when Generate builds a view (with applyTechnologyStacks), each "
                + labels + (fits.length() == 0 ? "" : " with " + fits) + " (the view's properties besides template: its matching rules) "
                + "is drawn inside what is around {source} here. Rename the networking zone (e.g. DMZ: it is shared) and the "
                + "node (a name holding {source} is one per element), and add what the stack is made of.");
        IArchimateElement zone = b.element(IArchimatePackage.Literals.COMMUNICATION_NETWORK, "Networking zone");
        IArchimateElement node = b.element(IArchimatePackage.Literals.NODE, "{source} server");
        IArchimateElement s = b.element(types.get(0), "{source}");
        IDiagramModelArchimateObject fz = b.figure(b.view, zone, 40, 40, 400, 280);
        IDiagramModelArchimateObject fn = b.figure(fz, node, 30, 50, 320, 190);
        IDiagramModelArchimateObject fs = b.figure(fn, s, 100, 70, 120, 55);
        if(realize) {
            b.connect(b.relationship(IArchimatePackage.Literals.REALIZATION_RELATIONSHIP, node, s), fn, fs);
        }
        return b.done();
    }

    /** A view template of the diagram type: empty, to draw the frame of its generated views. */
    public static Created view(IArchimateModel model, IFolder folder, String name, String diagramType) {
        Builder b = new Builder(model, folder, name, VIEW);
        b.view.getProperties().add(F.createProperty(DiagramTypes.PROPERTY, diagramType));
        b.view.setDocumentation("View template of \"" + diagramType + "\": what is drawn here is the frame of every view "
                + "Generate builds for this diagram type (e.g. networking zones, layer groups, a legend); the generated "
                + "content goes below it. No {source} or {target} here.");
        return b.done();
    }

    static String label(EClass type) {
        return type == null ? "" : RuleFixes.type(type);
    }

    /** The colour and width of the connection that breaks a rule, on a rule view. */
    static final String BROKEN_LINE = "#C62828";

    /**
     * A validation rule (template = rule, with the properties given): {source} of the source
     * type and, for a connection rule (relationship and target given), {target} linked by the
     * relationship, drawn in red: what breaks the rule. The documentation explains it.
     */
    public static Created rule(IArchimateModel model, IFolder folder, String name, List<String[]> properties, String documentation,
            EClass source, EClass relationship, EClass target) {
        Builder b = new Builder(model, folder, name, RuleProperties.RULE);
        for(String[] p : properties) {
            b.view.getProperties().add(F.createProperty(p[0], p[1]));
        }
        String help = relationship != null
                ? "Validation rule: the " + label(relationship) + " drawn here from {source} (" + label(source) + ") to {target} ("
                        + label(target) + ") is what breaks the rule. Properties on {source}, {target} and the relationship are conditions "
                        + "(e.g. Status = Existing, default)."
                : "Validation rule about each " + label(source) + " ({source}). Properties on {source} are conditions (e.g. Status = New).";
        b.view.setDocumentation(documentation == null || documentation.isBlank()
                ? help + " Right-click the view > Rule properties... to change the rule; write here what the rule is for (shown in Archi)."
                : documentation.strip());
        IArchimateElement s = b.element(source, "{source}");
        IDiagramModelArchimateObject fs = b.figure(b.view, s, 48, 48, 160, 60);
        if(relationship != null && target != null) {
            IArchimateElement t = b.element(target, "{target}");
            IDiagramModelArchimateObject ft = b.figure(b.view, t, 408, 48, 160, 60);
            IDiagramModelArchimateConnection line = b.connect(b.relationship(relationship, s, t), fs, ft);
            line.setLineColor(BROKEN_LINE);
            line.setLineWidth(2);
        }
        return b.done();
    }

    /** Builds the view and its content off-model, recording the edits adding them. */
    private static final class Builder {
        final IArchimateModel model;
        final IFolder folder;
        final IArchimateDiagramModel view = F.createArchimateDiagramModel();
        final List<IArchimateElement> elements = new ArrayList<>();
        final List<IArchimateRelationship> relationships = new ArrayList<>();

        Builder(IArchimateModel model, IFolder folder, String name, String template) {
            this.model = model;
            this.folder = folder;
            view.setName(name.strip());
            view.getProperties().add(F.createProperty("template", template));
            view.getProperties().add(F.createProperty(TemplateStatus.KEY, TemplateStatus.NEW));
        }

        IArchimateElement element(EClass type, String name) {
            IArchimateElement element = (IArchimateElement)F.create(type);
            element.setName(name);
            elements.add(element);
            return element;
        }

        IArchimateRelationship relationship(EClass type, IArchimateElement source, IArchimateElement target) {
            IArchimateRelationship relationship = (IArchimateRelationship)F.create(type);
            relationship.connect(source, target);
            relationships.add(relationship);
            return relationship;
        }

        IDiagramModelArchimateObject figure(IDiagramModelContainer in, IArchimateElement element, int x, int y, int width, int height) {
            IDiagramModelArchimateObject figure = F.createDiagramModelArchimateObject();
            figure.setArchimateElement(element);
            figure.setBounds(x, y, width, height);
            colourEnd(figure);
            in.getChildren().add(figure);
            return figure;
        }

        IDiagramModelArchimateConnection connect(IArchimateRelationship relationship, IDiagramModelComponent from, IDiagramModelComponent to) {
            IDiagramModelArchimateConnection connection = F.createDiagramModelArchimateConnection();
            connection.setArchimateRelationship(relationship);
            connection.connect((com.archimatetool.model.IConnectable)from, (com.archimatetool.model.IConnectable)to);
            return connection;
        }

        Created done() {
            List<EditsCommand.Edit> edits = new ArrayList<>();
            for(IArchimateElement element : elements) {
                IFolder in = model.getDefaultFolderForObject(element);
                edits.add(new EditsCommand.Edit(() -> in.getElements().add(element), () -> in.getElements().remove(element)));
            }
            for(IArchimateRelationship relationship : relationships) {
                IFolder in = model.getDefaultFolderForObject(relationship);
                edits.add(new EditsCommand.Edit(() -> {
                    in.getElements().add(relationship);
                    relationship.reconnect();
                }, () -> {
                    relationship.disconnect();
                    in.getElements().remove(relationship);
                }));
            }
            edits.add(new EditsCommand.Edit(() -> folder.getElements().add(view), () -> folder.getElements().remove(view)));
            return new Created(view, edits);
        }
    }
}
