package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.gef.EditPart;
import org.w3c.dom.Element;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IProfile;
import com.archimatetool.model.IProfiles;
import com.archimatetool.model.IProperty;
import com.archimatetool.model.util.ArchimateResourceFactory;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.connectors.Json;

/**
 * Pattern requests: a view drawn in any model asking for a new technical pattern, application
 * pattern or technology stack (Archi Toolbox > Request new pattern / technology stack). It has
 * the template's properties (template, status = new, its matching rules), the request's
 * (patternRequest = when, requestedBy), the starting content of such a template and short notes
 * saying what to fill in. Submit pattern request (right-click one or more request views) asks a
 * Markdown description of each one (from the kind's template of
 * config/model/pattern-request-templates/, kept as the view's documentation) and pushes them
 * together to a new branch of the git repository of config/connectors/pattern-requests.json, each
 * in its own folder with its .archimate file, its description (.md) and a request.json; Ongoing
 * requests lists the requests of those branches.
 */
public final class PatternRequests {

    /** The view property marking a request: when it was made. */
    public static final String REQUEST_KEY = "patternRequest";
    public static final String REQUESTED_BY_KEY = "requestedBy";
    /** The folder (in the Views folder) requests are created in. */
    public static final String FOLDER = "Pattern requests";
    static final String CONFIG = "/pattern-requests.xml";

    /** The kinds a request can ask for, with their labels. */
    public static final Map<String, String> KINDS = Map.of(
            TemplateViews.PATTERN, "technical pattern",
            TemplateViews.APPLICATION_PATTERN, "application pattern",
            TemplateViews.STACK, "technology stack");

    /** Where requests go: repository empty means they can't be submitted. */
    public record Config(String repository, String baseBranch, String branchPrefix, String folder,
            String releaseBranch, String releaseFolder, boolean checkAtStartup) {

        /** Whether Archi may push this branch: a new request branch, never the base or release one. */
        public String branchProblem(String branch) {
            if(branch.isEmpty() || branch.matches(".*[\\s~^:?*\\[\\\\].*") || branch.contains("..") || branch.endsWith("/")) {
                return "Give a valid branch name (no spaces, ~ ^ : ? * [ \\ or ..).";
            }
            if(!branch.startsWith(branchPrefix) || branch.length() == branchPrefix.length()) {
                return "The branch must start with \"" + branchPrefix + "\": requests go only to their own branches.";
            }
            if(branch.equals(baseBranch) || branch.equals(releaseBranch)) {
                return "\"" + branch + "\" is a protected branch: give the request its own branch.";
            }
            return null;
        }
    }

    /**
     * A request found on the server: its branch and what its request.json says (empty when unread),
     * its description (the .md file, else request.json's) and the path of its .archimate file.
     */
    public record Request(String branch, String name, String kind, String requestedBy, String requested, String description,
            String path, String problem) {
    }

    /** The folder (in the jar) of the descriptions a request starts with, one per kind. */
    static final String TEMPLATES = "/pattern-request-templates/";
    /** Shown in {description} when the view has no documentation yet. */
    static final String NO_DESCRIPTION = "One or two sentences: what it is for and why it is needed.";

    private PatternRequests() {
    }

    /** The configuration built into the plugin (pattern-requests.xml). */
    public static Config config() {
        try(InputStream in = PatternRequests.class.getResourceAsStream(CONFIG)) {
            if(in != null) {
                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
                String release = root.getAttribute("releaseBranch").strip();
                return new Config(root.getAttribute("repository").strip(), root.getAttribute("baseBranch").strip(),
                        root.getAttribute("branchPrefix").strip(), root.getAttribute("folder").strip(),
                        release.isEmpty() ? "release" : release,
                        root.hasAttribute("releaseFolder") ? root.getAttribute("releaseFolder").strip() : "plugin-patterns",
                        !"false".equals(root.getAttribute("checkAtStartup").strip()));
            }
        }
        catch(Exception ex) {
            org.eclipse.core.runtime.ILog.of(PatternRequests.class).warn("Could not read " + CONFIG, ex);
        }
        return new Config("", "", "pattern-request/", "pattern-requests", "release", "plugin-patterns", true);
    }

    /** The request view selected (in the model tree, or its background), or null. */
    public static IArchimateDiagramModel requestOf(Object item) {
        Object object = item instanceof EditPart part ? part.getModel() : item;
        return object instanceof IArchimateDiagramModel view && value(view, REQUEST_KEY) != null ? view : null;
    }

    public static boolean isRequest(Object item) {
        return requestOf(item) != null;
    }

    static String value(com.archimatetool.model.IProperties owner, String key) {
        for(IProperty property : owner.getProperties()) {
            if(key.equalsIgnoreCase(String.valueOf(property.getKey()).strip())) {
                return property.getValue() == null ? "" : property.getValue().strip();
            }
        }
        return null;
    }

    /** The short notes put on a new request view, for the kind. */
    static List<String> notes(String kind) {
        List<String> notes = new ArrayList<>();
        notes.add("1. Rename this view: it is the name of the " + KINDS.getOrDefault(kind, "template") + ".");
        switch(kind) {
            case TemplateViews.PATTERN -> {
                notes.add("2. {source} and {target}: the two linked elements it is applied between. Keep one of each.");
                notes.add("3. Draw what goes between them. A name with {source} or {target} becomes one per pair.");
                notes.add("4. Matching rules: view properties, e.g. source.technology-stack = java, connectionType = flow.");
            }
            case TemplateViews.APPLICATION_PATTERN -> {
                notes.add("2. Describe it in the view's documentation, in the words used for such services.");
                notes.add("3. {source} is the application service: draw the components that build it.");
            }
            default -> {
                notes.add("2. Matching rules: view properties, elementType and key = value (e.g. technology-stack = java).");
                notes.add("3. {source} is the element it fits; its properties are copied onto it.");
                notes.add("4. Rename the zone and the node, and add what the stack is made of.");
            }
        }
        notes.add("Done? Right-click the view > Submit pattern request: you then describe it, from a template.");
        return notes;
    }

    /**
     * The edits turning a new template view into a request: its properties (patternRequest,
     * requestedBy) and the notes, to the right of what it draws.
     */
    static List<EditsCommand.Edit> requestEdits(IArchimateDiagramModel view, String kind, String description) {
        IArchimateFactory f = IArchimateFactory.eINSTANCE;
        List<EditsCommand.Edit> edits = new ArrayList<>();
        String when = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        IProperty request = f.createProperty(REQUEST_KEY, when);
        IProperty by = f.createProperty(REQUESTED_BY_KEY, System.getProperty("user.name", ""));
        edits.add(new EditsCommand.Edit(() -> view.getProperties().addAll(List.of(request, by)),
                () -> view.getProperties().removeAll(List.of(request, by))));
        if(description != null && !description.isBlank()) {
            String old = view.getDocumentation();
            String text = description.strip() + (old == null || old.isBlank() ? "" : "\n\n" + old);
            edits.add(new EditsCommand.Edit(() -> view.setDocumentation(text), () -> view.setDocumentation(old)));
        }
        int right = 0;
        for(var child : view.getChildren()) {
            right = Math.max(right, child.getBounds().getX() + Math.max(child.getBounds().getWidth(), 120));
        }
        int y = 20;
        for(String text : notes(kind)) {
            IDiagramModelNote note = f.createDiagramModelNote();
            note.setContent(text);
            int height = 30 + 15 * (text.length() / 38);
            note.setBounds(right + 40, y, 260, height);
            note.setFillColor("#fff7b3");
            y += height + 12;
            edits.add(new EditsCommand.Edit(() -> view.getChildren().add(note), () -> view.getChildren().remove(note)));
        }
        return edits;
    }

    /** The request's branch name: prefix + the view's name as a slug + when. */
    static String branchName(Config config, IArchimateDiagramModel view) {
        return branchName(config, List.of(view));
    }

    /** The branch name of requests sent together: prefix + the first one's name (+ "-and-N-more") + when. */
    static String branchName(Config config, List<IArchimateDiagramModel> views) {
        String name = slug(views.get(0).getName()) + (views.size() > 1 ? "-and-" + (views.size() - 1) + "-more" : "");
        return config.branchPrefix() + name + "-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"));
    }

    /** "Document archiving (v2)" -> "document-archiving-v2", at most 40 characters. */
    static String slug(String name) {
        String slug = String.valueOf(name).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if(slug.length() > 40) {
            slug = slug.substring(0, 40).replaceAll("-+$", "");
        }
        return slug.isEmpty() ? "request" : slug;
    }

    /** The folder of a request in the repository, from its branch: folder/branch-without-prefix. */
    static String pathOf(Config config, String branch) {
        String name = branch.startsWith(config.branchPrefix()) ? branch.substring(config.branchPrefix().length()) : branch;
        name = name.replace('/', '-');
        return (config.folder().isEmpty() ? "" : config.folder() + "/") + name;
    }

    /** The files of a request alone (see {@link #files(Config, String, List)}). */
    static Map<String, byte[]> files(Config config, String branch, IArchimateDiagramModel view) throws Exception {
        return files(config, branch, List.of(view));
    }

    /**
     * The files of requests sent together, by path in the repository: each request in its own
     * folder (folder/branch/slug) with its .archimate (the view alone), its description (slug.md,
     * the view's documentation) and request.json.
     */
    static Map<String, byte[]> files(Config config, String branch, List<IArchimateDiagramModel> views) throws Exception {
        String folder = pathOf(config, branch);
        Map<String, byte[]> files = new LinkedHashMap<>();
        Set<String> used = new java.util.HashSet<>();
        for(IArchimateDiagramModel view : views) {
            String slug = slug(view.getName());
            String unique = slug;
            for(int n = 2; !used.add(unique); n++) {
                unique = slug + "-" + n;
            }
            String base = folder + "/" + unique + "/";
            files.put(base + unique + ".archimate", archimate(view));
            files.put(base + unique + ".md", documentation(view).getBytes(StandardCharsets.UTF_8));
            files.put(base + "request.json", requestJson(view, unique + ".archimate", unique + ".md").getBytes(StandardCharsets.UTF_8));
        }
        return files;
    }

    private static String documentation(IArchimateDiagramModel view) {
        String text = view.getDocumentation() == null ? "" : view.getDocumentation().strip();
        return text.isEmpty() ? "" : text + "\n";
    }

    /** request.json: what Ongoing requests shows. */
    static String requestJson(IArchimateDiagramModel view, String file) {
        return requestJson(view, file, null);
    }

    /** request.json: what Ongoing requests shows; descriptionFile is the request's .md (or null). */
    static String requestJson(IArchimateDiagramModel view, String file, String descriptionFile) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("name", String.valueOf(view.getName()).strip());
        fields.put("kind", String.valueOf(TemplateViews.ownTemplate(view)));
        fields.put("requestedBy", String.valueOf(value(view, REQUESTED_BY_KEY)));
        fields.put("requested", String.valueOf(value(view, REQUEST_KEY)));
        fields.put("description", view.getDocumentation() == null ? "" : view.getDocumentation().strip());
        fields.put("file", file);
        if(descriptionFile != null) {
            fields.put("descriptionFile", descriptionFile);
        }
        StringBuilder json = new StringBuilder("{\n");
        int i = 0;
        for(Map.Entry<String, String> field : fields.entrySet()) {
            json.append("  \"").append(field.getKey()).append("\": \"").append(escape(field.getValue())).append('"')
                    .append(++i < fields.size() ? ",\n" : "\n");
        }
        return json.append("}\n").toString();
    }

    /**
     * The description a request starts with in the Markdown editor: the view's documentation when
     * it already is one (it starts with a # heading), else the kind's template
     * (pattern-request-templates/&lt;kind&gt;.md) filled with the view's name, who asked, when and
     * its documentation.
     */
    static String startingDescription(IArchimateDiagramModel view) {
        String documentation = view.getDocumentation() == null ? "" : view.getDocumentation().strip();
        if(documentation.startsWith("# ")) {
            return documentation;
        }
        String kind = String.valueOf(TemplateViews.ownTemplate(view));
        return fill(template(kind), view, documentation.isEmpty() ? NO_DESCRIPTION : documentation);
    }

    /** Fills {name}, {kind}, {requestedBy}, {requested} and {description} of a template. */
    static String fill(String template, IArchimateDiagramModel view, String description) {
        String kind = String.valueOf(TemplateViews.ownTemplate(view));
        String by = value(view, REQUESTED_BY_KEY);
        String when = value(view, REQUEST_KEY);
        return template.replace("{name}", String.valueOf(view.getName()).strip())
                .replace("{kind}", KINDS.getOrDefault(kind, "template"))
                .replace("{requestedBy}", by == null || by.isEmpty() ? System.getProperty("user.name", "") : by)
                .replace("{requested}", when == null || when.isEmpty() ? LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) : when)
                .replace("{description}", description);
    }

    /** The kind's template (config/model/pattern-request-templates/&lt;kind&gt;.md, built into the plugin), or a plain one. */
    static String template(String kind) {
        try(InputStream in = PatternRequests.class.getResourceAsStream(TEMPLATES + kind + ".md")) {
            if(in != null) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        catch(java.io.IOException ex) {
            org.eclipse.core.runtime.ILog.of(PatternRequests.class).warn("Could not read the template of " + kind, ex);
        }
        return """
                # {name}

                *{kind} requested by {requestedBy} on {requested}.*

                ## Summary

                {description}

                ## When to use it

                ## How it works

                ## References
                """;
    }

    /** Whether a description is still the template as it started (nothing written in it). */
    static boolean unchanged(String description, String start) {
        return description == null || description.strip().isEmpty() || start != null && description.strip().equals(start.strip())
                || description.contains(NO_DESCRIPTION);
    }

    private static String escape(String text) {
        StringBuilder out = new StringBuilder();
        for(char c : text.toCharArray()) {
            switch(c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if(c < 0x20) {
                        out.append(String.format("\\u%04x", (int)c));
                    }
                    else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    /** Reads a request.json found on a branch (path: its folder). */
    static Request read(String branch, String path, String text) {
        return read(branch, path, text, Map.of());
    }

    /**
     * Reads a request.json found in the folder path of a branch; files are the folder's other
     * files by name, for its description (.md).
     */
    static Request read(String branch, String path, String text, Map<String, byte[]> files) {
        try {
            if(Json.parse(text) instanceof Map<?, ?> map) {
                String description = field(map, "description");
                byte[] md = files.get(field(map, "descriptionFile"));
                if(md != null) {
                    description = new String(md, StandardCharsets.UTF_8).strip();
                }
                return new Request(branch, field(map, "name"), field(map, "kind"), field(map, "requestedBy"), field(map, "requested"),
                        description, path + "/" + field(map, "file"), null);
            }
        }
        catch(RuntimeException ex) {
            return unread(branch, path, "request.json is not valid JSON: " + ex.getMessage());
        }
        return unread(branch, path, "request.json is not a JSON object.");
    }

    /**
     * The requests of a branch, from the files of its folder (by path relative to it): one per
     * request.json, in its own folder or (requests sent before 1.155.0) at the top.
     */
    static List<Request> readAll(Config config, String branch, Map<String, byte[]> files) {
        String path = pathOf(config, branch);
        List<Request> found = new ArrayList<>();
        for(Map.Entry<String, byte[]> file : files.entrySet()) {
            String name = file.getKey();
            if(!name.equals("request.json") && !name.endsWith("/request.json")) {
                continue;
            }
            String folder = name.contains("/") ? name.substring(0, name.lastIndexOf('/')) : "";
            Map<String, byte[]> beside = new LinkedHashMap<>();
            for(Map.Entry<String, byte[]> other : files.entrySet()) {
                String key = other.getKey();
                String prefix = folder.isEmpty() ? "" : folder + "/";
                if(key.startsWith(prefix) && !key.substring(prefix.length()).contains("/")) {
                    beside.put(key.substring(prefix.length()), other.getValue());
                }
            }
            found.add(read(branch, folder.isEmpty() ? path : path + "/" + folder, new String(file.getValue(), StandardCharsets.UTF_8), beside));
        }
        if(found.isEmpty()) {
            found.add(unread(branch, path, "No request.json in " + path + " on this branch."));
        }
        found.sort(java.util.Comparator.comparing(Request::name, String.CASE_INSENSITIVE_ORDER));
        return found;
    }

    static Request unread(String branch, String path, String problem) {
        return new Request(branch, "", "", "", "", "", path, problem);
    }

    private static String field(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value == null ? "" : String.valueOf(value);
    }

    /**
     * The view alone as an .archimate file: a new model holding a copy of the view, the elements
     * and relationships it draws (with their specializations) and its notes.
     */
    static byte[] archimate(IArchimateDiagramModel view) throws Exception {
        IArchimateModel model = IArchimateFactory.eINSTANCE.createArchimateModel();
        model.setDefaults();
        model.setName("Pattern request: " + view.getName());
        Set<IArchimateConcept> concepts = new LinkedHashSet<>();
        Set<IProfile> profiles = new LinkedHashSet<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            EObject object = it.next();
            if(object instanceof IDiagramModelArchimateComponent component && component.getArchimateConcept() != null) {
                concepts.add(component.getArchimateConcept());
            }
        }
        for(IArchimateConcept concept : concepts) {
            if(concept instanceof IProfiles withProfiles) {
                profiles.addAll(withProfiles.getProfiles());
            }
        }
        EcoreUtil.Copier copier = new EcoreUtil.Copier();
        IArchimateDiagramModel viewCopy = (IArchimateDiagramModel)copier.copy(view);
        List<IArchimateConcept> conceptCopies = new ArrayList<>();
        for(IArchimateConcept concept : concepts) {
            conceptCopies.add((IArchimateConcept)copier.copy(concept));
        }
        List<IProfile> profileCopies = new ArrayList<>();
        for(IProfile profile : profiles) {
            profileCopies.add((IProfile)copier.copy(profile));
        }
        copier.copyReferences();
        model.getProfiles().addAll(profileCopies);
        for(IArchimateConcept copy : conceptCopies) {
            model.getDefaultFolderForObject(copy).getElements().add(copy);
        }
        IFolder views = model.getFolder(com.archimatetool.model.FolderType.DIAGRAMS);
        views.getElements().add(viewCopy);
        Path file = Files.createTempFile("pattern-request-", ".archimate");
        try {
            Resource resource = ArchimateResourceFactory.createNewResource(URI.createFileURI(file.toString()));
            resource.getContents().add(model);
            resource.save(null);
            return Files.readAllBytes(file);
        }
        finally {
            Files.deleteIfExists(file);
        }
    }
}
