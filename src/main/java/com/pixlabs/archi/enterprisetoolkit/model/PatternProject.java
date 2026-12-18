package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;

import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IGrouping;
import com.archimatetool.model.INameable;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;

/**
 * The templates of the patterns project (patterns.archimate) for the Rules & patterns menu: each
 * view and template grouping with its kind, status and the mistakes the build would skip it
 * for (as patterns.xsl checks them, in short).
 */
public final class PatternProject {

    /**
     * A template: owner has the properties (the view or the Grouping element), root holds what
     * it draws (the view, or the grouping's figure).
     */
    public record Template(IProperties owner, IDiagramModelContainer root, IArchimateDiagramModel view, String name, String kind,
            String status, String folder, List<String> problems) {

        /** Whether the build puts it into the plugin: a built status and no problem. */
        public boolean built() {
            return problems.isEmpty() && TemplateStatus.isBuilt(TemplateStatus.of(owner));
        }
    }

    private PatternProject() {
    }

    /** The patterns project open in Archi, or null. */
    public static IArchimateModel open() {
        for(IArchimateModel model : IEditorModelManager.INSTANCE.getModels()) {
            if(TemplateViews.isTemplateProject(model)) {
                return model;
            }
        }
        return null;
    }

    /** The patterns project of the build's config folder (config-folder.txt), when it is on this computer, or null. */
    public static File configFile() {
        try(InputStream in = PatternProject.class.getResourceAsStream("/config-folder.txt")) {
            if(in == null) {
                return null;
            }
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
            if(text.isEmpty() || text.contains("${")) {
                return null;
            }
            Path file = Path.of(text, "model", "patterns", TemplateViews.FILE_NAME);
            return Files.isRegularFile(file) ? file.toFile() : null;
        }
        catch(Exception ex) {
            return null;
        }
    }

    /** The model's templates: views with a template (own or from their folder) and template groupings, by folder then name. */
    public static List<Template> templates(IArchimateModel model) {
        List<Template> result = new ArrayList<>();
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateDiagramModel view) {
                List<IDiagramModelArchimateObject> groupings = new ArrayList<>();
                for(var inside = view.eAllContents(); inside.hasNext();) {
                    if(inside.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() instanceof IGrouping grouping
                            && TemplateViews.ownTemplate(grouping) != null && !insideTemplateGrouping(figure)) {
                        groupings.add(figure);
                    }
                }
                if(!groupings.isEmpty()) {
                    for(IDiagramModelArchimateObject figure : groupings) {
                        IGrouping grouping = (IGrouping)figure.getArchimateElement();
                        result.add(template(grouping, figure, view, TemplateKind.normalize(TemplateViews.ownTemplate(grouping))));
                    }
                }
                else {
                    String kind = TemplateViews.template(view);
                    if(kind != null) {
                        result.add(template(view, view, view, TemplateKind.normalize(kind)));
                    }
                }
            }
        }
        result.sort((a, b) -> (a.folder() + "/" + a.name()).compareToIgnoreCase(b.folder() + "/" + b.name()));
        return result;
    }

    private static boolean insideTemplateGrouping(IDiagramModelArchimateObject figure) {
        for(EObject at = figure.eContainer(); at instanceof IDiagramModelArchimateObject outer; at = outer.eContainer()) {
            if(outer.getArchimateElement() instanceof IGrouping grouping && TemplateViews.ownTemplate(grouping) != null) {
                return true;
            }
        }
        return false;
    }

    private static Template template(IProperties owner, IDiagramModelContainer root, IArchimateDiagramModel view, String kind) {
        String name = String.valueOf(((INameable)owner).getName()).strip();
        return new Template(owner, root, view, name, TemplateViews.LEGACY_PATTERN.equals(kind) ? TemplateViews.PATTERN : kind,
                TemplateStatus.shown(owner), folderOf(view), problems(owner, root, kind));
    }

    /** "Application patterns / Archived": the folders holding the view, below the Views folder. */
    static String folderOf(IArchimateDiagramModel view) {
        List<String> names = new ArrayList<>();
        for(EObject at = view.eContainer(); at instanceof IFolder folder && folder.getType() != com.archimatetool.model.FolderType.DIAGRAMS; at = folder.eContainer()) {
            names.add(0, String.valueOf(folder.getName()));
        }
        return String.join(" / ", names);
    }

    /** The elements drawn in the template (each once). */
    static Set<IArchimateElement> drawn(IDiagramModelContainer root) {
        Set<IArchimateElement> elements = new LinkedHashSet<>();
        for(var it = root.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
                elements.add(figure.getArchimateElement());
            }
        }
        return elements;
    }

    /** The elements named {source} (or {target}) drawn in the template. */
    static List<IArchimateElement> named(IDiagramModelContainer root, String name) {
        // {source} also finds {CRM} (a template linked to the application CRM)
        return drawn(root).stream().filter(e -> "{source}".equals(name) ? TemplateViews.isSourceName(e.getName())
                : name.equals(String.valueOf(e.getName()).strip())).toList();
    }

    /** How many figures of the element the template draws. */
    static int figures(IDiagramModelContainer root, IArchimateElement element) {
        int count = 0;
        for(var it = root.eAllContents(); it.hasNext();) {
            if(it.next() instanceof com.archimatetool.model.IDiagramModelArchimateObject figure && figure.getArchimateElement() == element) {
                count++;
            }
        }
        return count;
    }

    /** The mistakes the build would skip the template for (empty: none found). */
    static List<String> problems(IProperties owner, IDiagramModelContainer root, String kind) {
        List<String> problems = new ArrayList<>();
        long templates = owner.getProperties().stream().filter(p -> "template".equalsIgnoreCase(String.valueOf(p.getKey()).strip())).count();
        boolean grouping = owner instanceof IGrouping;
        boolean known = kind != null && (TemplateKind.KINDS.containsKey(kind) || TemplateViews.LEGACY_PATTERN.equals(kind))
                && !(grouping && TemplateViews.VIEW.equals(kind));
        if(templates > 1) {
            problems.add("\"template\" is given " + templates + " times");
        }
        else if(!known) {
            problems.add("\"" + kind + "\" is not a kind of template");
        }
        long statuses = owner.getProperties().stream().filter(p -> TemplateStatus.isKey(p.getKey())).count();
        String status = TemplateStatus.of(owner);
        if(statuses > 1) {
            problems.add("\"status\" is given " + statuses + " times");
        }
        else if(status != null && !TemplateStatus.VALUES.contains(status)) {
            problems.add("\"" + status + "\" is not a status");
        }
        if(!known || templates > 1) {
            return problems;
        }
        int sources = named(root, "{source}").size();
        List<IArchimateElement> targetElements = drawn(root).stream().filter(e -> TemplateViews.isTargetName(e.getName())).toList();
        int targets = targetElements.size();
        switch(TemplateKind.normalize(kind)) {
            case TemplateViews.PATTERN, TemplateViews.LEGACY_PATTERN -> {
                if(sources != 1) {
                    problems.add("needs one {source} (has " + sources + ")");
                }
                String targetProblem = TemplateViews.targetProblem(targetElements.stream().map(IArchimateElement::getName).toList());
                if(targetProblem != null) {
                    problems.add(targetProblem);
                }
                for(IArchimateElement target : targetElements) {
                    if(figures(root, target) > 1) {
                        problems.add(String.valueOf(target.getName()).strip() + " is drawn more than once (only {source} can be)");
                    }
                }
            }
            case TemplateViews.APPLICATION_PATTERN -> {
                if(sources != 1) {
                    problems.add("needs one {source}, the application service (has " + sources + ")");
                }
            }
            case TemplateViews.STACK -> {
                if(sources != 1 || targets != 0) {
                    problems.add("needs one {source} and no {target} (has " + sources + " and " + targets + ")");
                }
                if(rules(owner).isEmpty()) {
                    problems.add("has no matching rules (elementType, key = value)");
                }
                else if(rules(owner).stream().anyMatch(p -> p.getValue() == null || p.getValue().isBlank())) {
                    problems.add("a matching rule has no value");
                }
            }
            case TemplateViews.VIEW -> {
                if(sources > 0 || targets > 0) {
                    problems.add("a view template can't have {source} or {target}");
                }
                if(PatternRequests.value(owner, "diagramType") == null || PatternRequests.value(owner, "diagramType").isEmpty()) {
                    problems.add("needs a diagramType");
                }
            }
            case TemplateViews.RULE -> {
                if(sources != 1 || targets > 1) {
                    problems.add("needs one {source} (and at most one {target}) (has " + sources + " and " + targets + ")");
                }
                String severity = PatternRequests.value(owner, "severity");
                if(severity == null || !List.of("error", "warning", "info").contains(severity.toLowerCase(Locale.ROOT))) {
                    problems.add("severity must be error, warning or info");
                }
            }
            default -> {
            }
        }
        return problems;
    }

    /** The matching rules: the owner's properties besides template and status (with those it takes from its folders, for a view). */
    static List<IProperty> rules(IProperties owner) {
        List<IProperty> rules = new ArrayList<>();
        Set<String> keys = new java.util.HashSet<>();
        for(IProperty property : owner.getProperties()) {
            String key = TemplateKind.normalize(property.getKey());
            if(!key.isEmpty() && !"template".equals(key) && !TemplateStatus.isKey(key)) {
                rules.add(property);
                keys.add(key);
            }
        }
        if(owner instanceof IArchimateDiagramModel view) {
            for(var entry : TemplateKind.inherited(view).entrySet()) {
                if(!"template".equals(entry.getKey()) && keys.add(entry.getKey())) {
                    rules.add(entry.getValue());
                }
            }
        }
        return rules;
    }
}
