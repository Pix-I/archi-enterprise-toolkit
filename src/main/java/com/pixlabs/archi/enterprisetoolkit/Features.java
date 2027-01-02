package com.pixlabs.archi.enterprisetoolkit;

import java.util.HashMap;
import java.util.Map;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;

/**
 * The plugin's Java features, and whether each one is switched on (Preferences... > Features in
 * the plugin's top menu). Every feature is on by default, except the few marked otherwise
 * (e.g. the Search repository Debug entry).
 * <p>
 * The choice is kept in Archi's preferences, so it survives restarts. A switched-off
 * feature's menu entries are hidden (the "featureEnabled" test in plugin.xml) and its
 * automatic behaviour, if any, stops.
 */
public final class Features {

    public enum Feature {
        DEFAULT_PROPERTIES("defaultProperties", "Default properties", "Model", "New elements get the properties in defaultProperties.json"),
        SET_VITAL("setVital", "Set vital", "Model", "Right-click > Properties... > Set vital, with its marker on views"),
        SET_STATUS("setStatus", "Set status", "Model", "Right-click > Properties... > Set status, next to Set Concept Type (values from status.json)"),
        SET_ACCESS_CHANNEL("setAccessChannel", "Set access channel", "Model", "Right-click > Properties... > Set access channel (values from access-channel.json)"),
        SET_DIAGRAM_TYPE("setDiagramType", "Set diagram type", "Model", "Right-click views > Set diagram type: sets their diagramType from diagram-types.json"),
        NEW_TYPED_VIEW("newTypedView", "New view of a diagram type", "Model",
                "Right-click in the Views folder > New > (diagram type): a view with its diagramType, framed by its view template"),
        CHECK_RULES("checkRules", "Validate", "Model",
                "Archi Toolbox > Validate > Each view as its own diagram type, or As (diagram type): lists the broken validation rules with pictures, documentation and fixes"),
        VALIDATION_RULES("validationRules", "Validation rules", "Model",
                "Menu bar > Rules & patterns > Validation rules...: every validation rule, active or not, with what it checks, its diagram types, picture, documentation and links"),
        RULE_PROPERTIES("ruleProperties", "Rule properties", "Model",
                "Right-click a view or grouping in the template project (patterns.archimate) > Rule properties...: makes it a validation rule or edits one; Create new template view > Validation rule... starts a new one"),
        CREATE_TEMPLATE_VIEW("createTemplateView", "Create new template view", "Model",
                "Right-click in the template project (patterns.archimate) in the model tree: a new technical pattern, application pattern, technology-stack or view template view"),
        SET_TEMPLATE("setTemplate", "Template kind and status", "Model",
                "Right-click a view, grouping or folder in the template project (patterns.archimate) > Template > (kind) or None, and > Template status (views and groupings); a new view or folder in a folder with a template gets its folders' properties"),
        PATTERN_TOOLBOX("patternToolbox", "Patterns project", "Model",
                "Menu bar > Rules & patterns > Manage patterns... (with Admin ticked in the Release tab: templates by status and kind, picture, properties, problems, documentation as Markdown, Set status), Patterns repository sign-in...; menu bar > Archi Toolbox vX.Y.Z > Open patterns project"),
        PATTERN_REQUESTS("patternRequests", "Pattern requests", "Model",
                "Rules & patterns (menu bar) or Archi Toolbox > Request new pattern / technology stack: a view with notes to fill in; right-click it > Submit pattern request... asks a Markdown description of each request (one per pattern or stack, from a template) and pushes them to a branch of the repository of pattern-requests.json; Rules & patterns > Ongoing requests... lists them with their descriptions"),
        PATTERN_SYNC("patternSync", "Sync patterns", "Model",
                "Sync patterns button in the toolbar (and Rules & patterns > Sync patterns): downloads the patterns of the release branch of the repository of pattern-requests.json, also in the background when Archi starts; the git sign-in is asked once and kept in Archi's secure storage"),
        TEMPLATE_PROPERTIES("templateProperties", "Template properties", "Model",
                "Right-click a grouping in the template project (patterns.archimate) > Template properties...: a wizard making it a pattern or technology stack (template property and matching rules)"),
        GENERATE("generate", "Generate", "Model", "Archi Toolbox > Generate > (diagram type): creates a view of that type, built from the selected view by config/model/views/generate/, or empty"),
        COMBINE_VIEWS("combineViews", "Combine diagrams of the same type", "Model",
                "Quick actions or Search actions > Combine diagrams of the same type...: one new view with what is on the views of a diagram type, each element drawn once; the views combined stay as they are"),
        FRAMEWORKS("frameworks", "Apply frameworks", "Model", "Menu bar > In progress, or right-click > Archi Toolbox > Apply frameworks (zones from frameworks.json)"),
        PATTERNS("patterns", "Apply pattern", "Model", "Archi Toolbox > Apply pattern > (technical pattern): draws the selected relationships' technical pattern on the technological view; menu bar > Rules & patterns > Search patterns...: finds them by kind and text, with the application patterns; Apply template pastes one on the open view, Import template (stacks) creates an element fitting it"),
        SUGGEST_PATTERNS("suggestPatterns", "Suggest application patterns", "Model",
                "Menu bar > In progress, or right-click > Archi Toolbox > Suggest application patterns...: the three application patterns closest in meaning to each application service, with scores and matched terms; Accept links them in the model"),
        PROPOSE_SERVICES("proposeServices", "Propose services", "Model",
                "Menu bar > In progress, or right-click > Archi Toolbox > Propose services...: adds the steps of a business process and, for each, the application services you tick among the application patterns matching its name"),
        FIND_APPLICATION("findApplication", "Application referential", "Model",
                "Menu bar > Advanced search > Application referential...: the applications of the CSV built into the plugin found by name (or a part of it), short name or id, or by what they should do, with scores and matched terms; Look up in Backstage shows what Backstage says about one"),
        LINKED_PATTERNS("linkedPatterns", "Linked patterns", "Model",
                "Right-click an application component > Linked patterns...: the patterns and technology stacks whose source is named {<its name>} (e.g. {appl-oppo}); Apply pattern draws one on the active view, asking the targets"),
        MIGRATE("migrate", "Migrate", "Model",
                "Right-click an application component > Migrate...: moves it to another technology stack, for everything attached to it, or only for the ones you tick (a new component next to the old one)"),
        INIT_FOLDER("initFolder", "Init folder structure", "Model", "New > Init folder structure in the Views folder: creates the folders of init-folder.json"),
        NUMBER_FOLDERS("numberFolders", "Number folders", "Model",
                "Init folder structure names each folder with its position in init-folder.json: 1. Context, 2. Business support..."),
        PROPAGATE_PROPERTIES("propagateProperties", "Propagate properties", "Model", "Menu bar > In progress, or right-click > Archi Toolbox > Propagate properties: passes properties down the chain of connected elements (property-propagation.json)"),
        DUPLICATE_NAMES("duplicateNames", "Duplicate names", "Model", "Merge offer after a rename, and Archi Toolbox > Find duplicates"),
        IMPORT_INTO_MODEL("importIntoModel", "Import into other model", "Model", "Archi Toolbox > Import into other model (views, merging duplicates)"),
        QUICK_IMPORT("quickImport", "Quick import from git", "Connectors",
                "Menu bar > Archi Toolbox > Quick import from git...: reads the views of a model published with coArchi (or an .archimate file) from a git link, with the git sign-in Archi keeps, and imports the ticked ones into the open model you choose"),
        FIND_PROPERTIES("findProperties", "Find my properties", "Model", "Menu bar > Advanced search > Find my properties... on elements and relationships (questions in find-my-properties.json)"),
        TECHNOLOGY_STACK_MENU("technologyStackMenu", "Technology stack (right-click)", "Model", "Right-click an element > Properties... > Technology stack > (value): the technology-stack values of the technology stack templates that fit it (type and access-channel), set on the element"),
        MARKDOWN_EDITOR("markdownEditor", "Markdown editor", "Model", "Menu bar > Archi Toolbox > Edit as Markdown... (documentation, export to .md)"),
        STATUS_NOTES("statusNotes", "Status notes", "Visuals", "Archi Toolbox > Status notes"),
        RATIONALIZE_ZONES("rationalizeZones", "Prettify diagram", "Visuals",
                "Archi Toolbox > Prettify diagram: lays the view out (linked figures close by, few crossing connections, all on one screen), after merging an element holding others drawn more than once into one figure"),
        EXPORT_HTML("exportHtml", "Export to HTML", "Visuals", "File > Export or menu bar > Archi Toolbox > Export to HTML, and right-click on views in the model tree"),
        COPY_FOR_WORD("copyForWord", "Copy to clipboard", "Visuals",
                "Menu bar > Archi Toolbox, right-click a view > Archi Toolbox, or right-click views in the model tree > Copy to clipboard: puts the views' text, image and tables on the clipboard, to paste into a Word document, after listing the rules they break, with their fixes"),
        PUBLISH_HTML("publishHtml", "Publish HTML pages", "Connectors",
                "Menu bar > Archi Toolbox, or right-click > Archi Toolbox > Publish HTML pages: promotes the HTML pages of views to a central git repository, validates them with the diagram rules, then promotes them to an archived one (html-publication.json); the state is kept next to each page and on its view"),
        SYNC("sync", "Sync", "Connectors", "Menu bar > In progress, or right-click > Archi Toolbox > Sync with the repository"),
        SEARCH_REPOSITORY("searchRepository", "Search repository", "Connectors", "Menu bar > Advanced search > Search repository..."),
        SEARCH_REPOSITORY_DEBUG("searchRepositoryDebug", "Search repository: Debug", "Connectors",
                "A Debug entry in Search repository: any text after the source, and the raw answer (off by default)", false),
        SEARCH_REPOSITORY_CURL("searchRepositoryCurl", "Search repository: Curl", "Connectors",
                "A Curl entry in Search repository: a simple HTTP client (any method, URL, headers and body; off by default)", false),
        GIT_FILE("gitFile", "Load file from git", "Connectors",
                "Menu bar > In progress > Load file from git...: asks for a git repository's URL, the file, a username and a password, and shows the file"),
        SWAGGER_IMPORT("swaggerImport", "Import Swagger", "Connectors", "Menu bar > In progress, or right-click > Archi Toolbox > Import Swagger on application interfaces"),
        BACKSTAGE("backstage", "Backstage", "Connectors",
                "Menu bar > Advanced search > Backstage catalog..., and right-click > Backstage > Load from Backstage / Open in Backstage (read only)"),
        QUICK_ACTIONS("quickActions", "Quick actions", "Plugin",
                "Right-click (views and model tree) > Quick actions, or Ctrl+Shift+A: the actions that fit what is selected"),
        SEARCH_ACTIONS("searchActions", "Search actions", "Plugin",
                "Alt+Enter, Quick actions or menu bar > Advanced search > Search actions...: type what you want to do and run the matching entry of Archi's (native) or the plugin's (toolbox) menus"),
        LEARN_ACTIONS("learnActions", "Learnt suggestions", "Plugin",
                "Quick actions starts with the actions you use most on what is selected, Archi's and the plugin's, learnt from what you run; kept on this computer, without any name (forget it in the Quick actions tab)"),
        AUTO_UPDATE("autoUpdate", "Auto-update plugin", "Plugin",
                "Menu bar > Archi Toolbox vX.Y.Z > Auto-update plugin: installs the newest build from the folder the plugin was built in, or from the release chosen in the Release tab, and restarts Archi; a git release is also checked when Archi starts"),
        REPORT_BUG("reportBug", "Report a bug", "Plugin",
                "Menu bar > Archi Toolbox vX.Y.Z > Report a bug...: opens a filled-in GitHub issue in the browser (what happened, versions, and the plugin's last errors when ticked)"),
        REPAIR_MODEL("repairModel", "Help! My project won't load", "Model",
                "Menu bar > Archi Toolbox vX.Y.Z > Help! My project won't load: repairs a model Archi can't open (unresolved references, duplicate ids) into a fixed copy and opens it"),
        REMOVE_UNUSED("removeUnused", "Remove unused elements", "Model",
                "Archi Toolbox > Remove unused elements...: lists the model's elements drawn on no view and deletes them (with their relationships) after asking"),
        REMOVE_IMAGES("removeImages", "Remove images from project", "Model",
                "Archi Toolbox > Remove images from project...: deletes the model's Image figures and clears the images of figures and specializations after asking"),
        CLEAN_TECHNICAL_PROPERTIES("cleanTechnicalProperties", "Clean technical properties", "Model",
                "Archi Toolbox > Clean technical properties...: removes the properties the technical setup left (clean-technical-properties.json) from the selected elements, relationships, views, folders or model after asking"),
        REPLACE_WITH_COPY("replaceWithCopy", "Replace with a copy", "Model",
                "Right-click elements on a view > Archi Toolbox > Replace with a copy: the view shows identical new elements (no \"(copy)\") with copies of their drawn relationships"),
        COLOUR_APPLIED_ENDS("colourAppliedEnds", "Colour applied ends", "Model",
                "When a pattern or technology stack is applied (Apply pattern, Apply template, Generate), the source's figures turn dark green and the target's red (for testing)");

        private final String id;
        private final String label;
        private final String area;
        private final String description;
        private final boolean onByDefault;

        Feature(String id, String label, String area, String description) {
            this(id, label, area, description, true);
        }

        Feature(String id, String label, String area, String description, boolean onByDefault) {
            this.id = id;
            this.label = label;
            this.area = area;
            this.description = description;
            this.onByDefault = onByDefault;
        }

        /** Whether the feature is on until the user changes it in Preferences... > Features. */
        public boolean onByDefault() {
            return onByDefault;
        }

        /** Used in plugin.xml: test property="com.pixlabs.archi.enterprisetoolkit.featureEnabled" args="&lt;id&gt;" */
        public String id() {
            return id;
        }

        public String label() {
            return label;
        }

        public String area() {
            return area;
        }

        public String description() {
            return description;
        }

        public static Feature byId(String id) {
            for(Feature feature : values()) {
                if(feature.id.equals(id)) {
                    return feature;
                }
            }
            return null;
        }
    }

    static final String NODE = "com.pixlabs.archi.enterprisetoolkit";
    private static final String PREFIX = "feature.";

    /** Used when Archi's preferences are not available (e.g. outside Archi). */
    private static final Map<Feature, Boolean> FALLBACK = new HashMap<>();

    private Features() {
    }

    public static boolean isEnabled(Feature feature) {
        IEclipsePreferences preferences = preferences();
        if(preferences == null) {
            return FALLBACK.getOrDefault(feature, feature.onByDefault());
        }
        return preferences.getBoolean(PREFIX + feature.id(), feature.onByDefault());
    }

    /** Switches features on or off and saves the choice. */
    public static void setEnabled(Map<Feature, Boolean> choices) {
        IEclipsePreferences preferences = preferences();
        if(preferences == null) {
            FALLBACK.putAll(choices);
            return;
        }
        choices.forEach((feature, on) -> {
            if(on == feature.onByDefault()) {
                preferences.remove(PREFIX + feature.id()); // the default needs no setting
            }
            else {
                preferences.putBoolean(PREFIX + feature.id(), on);
            }
        });
        try {
            preferences.flush();
        }
        catch(Exception ex) {
            ILog.of(Features.class).error("Could not save the feature settings", ex);
        }
    }

    private static IEclipsePreferences preferences() {
        try {
            return InstanceScope.INSTANCE.getNode(NODE);
        }
        catch(RuntimeException | LinkageError ex) {
            return null; // no preference service (outside Archi)
        }
    }
}
