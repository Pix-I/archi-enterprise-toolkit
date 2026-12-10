package com.pixlabs.archi.enterprisetoolkit;

import java.util.HashMap;
import java.util.Map;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;

/**
 * The plugin's Java features, and whether each one is switched on ("Features..." in
 * the plugin's top menu). Every feature is on by default.
 * <p>
 * The choice is kept in Archi's preferences, so it survives restarts. A switched-off
 * feature's menu entries are hidden (the "featureEnabled" test in plugin.xml) and its
 * automatic behaviour, if any, stops.
 */
public final class Features {

    public enum Feature {
        DEFAULT_PROPERTIES("defaultProperties", "Default properties", "Model", "New elements get the properties in defaultProperties.json"),
        SET_VITAL("setVital", "Set vital", "Model", "Archi Toolbox > Set vital, with its marker on views"),
        SET_STATUS("setStatus", "Set status", "Model", "Set status menu next to Set Concept Type (values from status.json)"),
        CHECK_RULES("checkRules", "Check rules", "Model", "Archi Toolbox > Check rules (connection rules per viewpoint)"),
        CHECK_PROPERTIES("checkProperties", "Check properties", "Model", "Archi Toolbox > Check properties (incompatible properties)"),
        FRAMEWORKS("frameworks", "Apply frameworks", "Model", "Archi Toolbox > Apply frameworks (zones from frameworks.json)"),
        DUPLICATE_NAMES("duplicateNames", "Duplicate names", "Model", "Merge offer after a rename, and Archi Toolbox > Find duplicates"),
        IMPORT_INTO_MODEL("importIntoModel", "Import into other model", "Model", "Archi Toolbox > Import into other model (views, merging duplicates)"),
        MARKDOWN_EDITOR("markdownEditor", "Markdown editor", "Model", "Archi Toolbox > Edit as Markdown... (documentation, export to .md)"),
        STATUS_NOTES("statusNotes", "Status notes", "Visuals", "Archi Toolbox > Status notes"),
        EXPORT_HTML("exportHtml", "Export to HTML", "Visuals", "File > Export and Archi Toolbox > Export to HTML"),
        SYNC("sync", "Sync", "Connectors", "Archi Toolbox > Sync with the repository"),
        SEARCH_REPOSITORY("searchRepository", "Search repository", "Connectors", "Search repository... in the plugin's top menu"),
        SWAGGER_IMPORT("swaggerImport", "Import Swagger", "Connectors", "Archi Toolbox > Import Swagger on application interfaces");

        private final String id;
        private final String label;
        private final String area;
        private final String description;

        Feature(String id, String label, String area, String description) {
            this.id = id;
            this.label = label;
            this.area = area;
            this.description = description;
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
            return FALLBACK.getOrDefault(feature, true);
        }
        return preferences.getBoolean(PREFIX + feature.id(), true);
    }

    /** Switches features on or off and saves the choice. */
    public static void setEnabled(Map<Feature, Boolean> choices) {
        IEclipsePreferences preferences = preferences();
        if(preferences == null) {
            FALLBACK.putAll(choices);
            return;
        }
        choices.forEach((feature, on) -> {
            if(on) {
                preferences.remove(PREFIX + feature.id()); // on is the default
            }
            else {
                preferences.putBoolean(PREFIX + feature.id(), false);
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
