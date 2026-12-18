package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.w3c.dom.Element;

import com.pixlabs.archi.enterprisetoolkit.Xml;
import com.pixlabs.archi.enterprisetoolkit.connectors.GitFile.GitFileException;
import com.pixlabs.archi.enterprisetoolkit.model.PatternFiles;
import com.pixlabs.archi.enterprisetoolkit.model.PatternRequests;

/**
 * Publish HTML pages: each view's HTML page goes through three steps, set up in
 * config/connectors/html-publication.json (published with the patterns, so Sync patterns brings
 * the project's own).
 * <ol>
 * <li>Promote to the central repository: the page is committed there, its state "promoted".</li>
 * <li>Validate: views with no broken rule of severity Error have their page committed again as it
 * is now, its state "validated".</li>
 * <li>Promote to the archived repository: the validated page is copied there from the central
 * repository, unchanged, its state "archived" in both.</li>
 * </ol>
 * The state of a page is in the .json file next to it in the repository, which decides whether a
 * step may run. The view has it too, in its publicationState property.
 */
public final class HtmlPublication {

    public static final String CONFIG = PatternFiles.HTML_PUBLICATION;
    /** The view properties: its state, and its page (below the folder of the configuration). */
    public static final String STATE_KEY = "publicationState";
    public static final String PAGE_KEY = "publicationPage";

    public enum State {
        PROMOTED, VALIDATED, ARCHIVED;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Where pages are committed. */
    public record Target(String repository, String branch, String folder) {

        String path(String file) {
            return folder.isEmpty() ? file : folder + "/" + file;
        }

        @Override
        public String toString() {
            return repository + " (branch " + branch + (folder.isEmpty() ? "" : ", folder " + folder) + ")";
        }
    }

    /** The steps' texts and places. */
    public record Config(String centralLabel, Target central, String validateLabel, String archiveLabel, Target archive) {

        /** Why the target can't be pushed to (null when it can); patterns: the patterns repository's configuration. */
        public String problem(Target target, PatternRequests.Config patterns) {
            if(target.repository().isEmpty()) {
                return "No repository is set for the HTML pages. Set \"repository\" in config/connectors/html-publication.json, or in "
                        + "pattern-requests.json to use the patterns repository, then rebuild the plugin or publish it with the patterns.";
            }
            if(same(target.repository(), patterns.repository()) && (target.branch().equals(patterns.baseBranch())
                    || target.branch().equals(patterns.releaseBranch()) || target.branch().startsWith(patterns.branchPrefix()))) {
                return "The branch \"" + target.branch() + "\" of " + target.repository() + " is used by the patterns. Give the HTML pages "
                        + "their own branch in config/connectors/html-publication.json.";
            }
            if(same(central.repository(), archive.repository()) && central.branch().equals(archive.branch())
                    && central.folder().equals(archive.folder())) {
                return "The central and archived repositories are the same place. Give one of them another repository, branch or folder "
                        + "in config/connectors/html-publication.json.";
            }
            return null;
        }
    }

    /** A view's page: file is its path below the folder; html is null when it is only read (archive). */
    public record Page(String viewId, String viewName, String modelName, String file, byte[] html) {

        String stateFile() {
            return file.substring(0, file.length() - ".html".length()) + ".json";
        }
    }

    private HtmlPublication() {
    }

    /** The configuration synced with the patterns, else the one built into the plugin. */
    public static Config config() throws Exception {
        try(InputStream in = PatternFiles.open(CONFIG)) {
            if(in == null) {
                throw new java.io.IOException(CONFIG + " is missing from the plugin.");
            }
            return read(Xml.parse(in).getDocumentElement(), PatternRequests.config().repository());
        }
    }

    static Config read(Element root, String patternsRepository) {
        Element central = Xml.children(root, "central").get(0);
        Element validate = Xml.children(root, "validate").get(0);
        Element archive = Xml.children(root, "archive").get(0);
        return new Config(central.getAttribute("label"), target(central, patternsRepository), validate.getAttribute("label"),
                archive.getAttribute("label"), target(archive, patternsRepository));
    }

    private static Target target(Element step, String patternsRepository) {
        String repository = step.getAttribute("repository").strip();
        return new Target(repository.isEmpty() ? patternsRepository : repository, step.getAttribute("branch").strip(),
                step.getAttribute("folder").strip());
    }

    private static boolean same(String one, String other) {
        return normal(one).equals(normal(other));
    }

    private static String normal(String url) {
        return url.strip().toLowerCase(Locale.ROOT).replaceAll("/+$", "").replaceAll("\\.git$", "");
    }

    /**
     * The page's path below the folder: the one the view already has (known), so renaming a view
     * keeps its page's address, else model/view-id.html. A known path that doesn't end with the
     * view's own id is ignored: the view is a copy, with the original's properties.
     */
    public static String fileOf(String modelName, String viewName, String viewId, String known) {
        String id = viewId.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        String end = "-" + id.substring(Math.max(0, id.length() - 12)) + ".html";
        if(known != null && known.endsWith(end) && known.matches("[a-z0-9-]+/[a-z0-9-]+\\.html")) {
            return known;
        }
        return slug(modelName, "model") + "/" + slug(viewName, "view") + end;
    }

    private static String slug(String name, String otherwise) {
        return name == null || !name.matches("(?s).*[A-Za-z0-9].*") ? otherwise : PatternRequests.slug(name);
    }

    /** Commits the pages to the central repository, with the state "promoted". */
    static void promote(Config config, List<Page> pages, String by, String username, char[] password, Consumer<String> progress,
            BooleanSupplier cancelled, boolean checkAddress) throws GitFileException {
        Target central = config.central();
        GitFile.update(new GitFile.Update(central.repository(), central.branch(), message("Promote", pages), by, username, password), current -> {
            Map<String, byte[]> files = new LinkedHashMap<>();
            for(Page page : pages) {
                files.put(central.path(page.file()), page.html());
                files.put(central.path(page.stateFile()), json(page, State.PROMOTED, Map.of(), by));
            }
            return files;
        }, progress, cancelled, checkAddress);
    }

    /** Commits the pages as they are now, with the state "validated"; each must have been promoted. */
    static void validate(Config config, List<Page> pages, String by, String username, char[] password, Consumer<String> progress,
            BooleanSupplier cancelled, boolean checkAddress) throws GitFileException {
        Target central = config.central();
        GitFile.update(new GitFile.Update(central.repository(), central.branch(), message("Validate", pages), by, username, password), current -> {
            Map<String, byte[]> files = new LinkedHashMap<>();
            List<String> missing = new ArrayList<>();
            for(Page page : pages) {
                Map<?, ?> state = state(page, current.read(central.path(page.stateFile())));
                if(state == null) {
                    missing.add(page.viewName());
                    continue;
                }
                files.put(central.path(page.file()), page.html());
                files.put(central.path(page.stateFile()), json(page, State.VALIDATED, state, by));
            }
            refuse(missing, "not in the central repository yet", config.centralLabel());
            return files;
        }, progress, cancelled, checkAddress);
    }

    /** The validated pages of the central repository: page files to their bytes, and their states. */
    record Validated(Map<String, byte[]> html, Map<String, Map<?, ?>> states) {
    }

    /** Reads the pages from the central repository; each must be validated (or already archived). */
    static Validated validated(Config config, List<Page> pages, String username, char[] password, Consumer<String> progress,
            BooleanSupplier cancelled, boolean checkAddress) throws GitFileException {
        Target central = config.central();
        Map<String, byte[]> files = GitFile.loadFolder(central.repository(), central.branch(), central.folder(), username, password, progress,
                cancelled, checkAddress).files();
        Validated result = new Validated(new LinkedHashMap<>(), new LinkedHashMap<>());
        List<String> refused = new ArrayList<>();
        for(Page page : pages) {
            Map<?, ?> state = state(page, files.get(page.stateFile()));
            byte[] html = files.get(page.file());
            if(html == null || !isArchivable(state)) {
                refused.add(page.viewName());
                continue;
            }
            result.html().put(page.file(), html);
            result.states().put(page.file(), state);
        }
        refuse(refused, "not validated in the central repository", config.validateLabel());
        return result;
    }

    private static boolean isArchivable(Map<?, ?> state) {
        return state != null && (State.VALIDATED.id().equals(state.get("state")) || State.ARCHIVED.id().equals(state.get("state")));
    }

    /** Commits the validated pages to the archived repository, with the state "archived". */
    static void archive(Config config, List<Page> pages, Validated validated, String by, String username, char[] password,
            Consumer<String> progress, BooleanSupplier cancelled, boolean checkAddress) throws GitFileException {
        Target archive = config.archive();
        GitFile.update(new GitFile.Update(archive.repository(), archive.branch(), message("Archive", pages), by, username, password), current -> {
            Map<String, byte[]> files = new LinkedHashMap<>();
            for(Page page : pages) {
                files.put(archive.path(page.file()), validated.html().get(page.file()));
                files.put(archive.path(page.stateFile()), json(page, State.ARCHIVED, validated.states().get(page.file()), by));
            }
            return files;
        }, progress, cancelled, checkAddress);
    }

    /**
     * Sets the state "archived" in the central repository, once the pages are archived. A page
     * promoted or validated again there since it was read keeps its newer state.
     */
    static void markArchived(Config config, List<Page> pages, Validated validated, String by, String username, char[] password,
            Consumer<String> progress, BooleanSupplier cancelled, boolean checkAddress) throws GitFileException {
        Target central = config.central();
        GitFile.update(new GitFile.Update(central.repository(), central.branch(), message("Mark as archived", pages), by, username, password), current -> {
            Map<String, byte[]> files = new LinkedHashMap<>();
            for(Page page : pages) {
                Map<?, ?> state = validated.states().get(page.file());
                if(state.equals(state(page, current.read(central.path(page.stateFile()))))) {
                    files.put(central.path(page.stateFile()), json(page, State.ARCHIVED, state, by));
                }
            }
            return files;
        }, progress, cancelled, checkAddress);
    }

    private static void refuse(List<String> views, String why, String step) throws GitFileException {
        if(!views.isEmpty()) {
            throw new GitFileException((views.size() == 1 ? "This view is " : "These views are ") + why + ": "
                    + String.join(", ", views) + ".\n\nRun \"" + step + "\" first.");
        }
    }

    private static String message(String verb, List<Page> pages) {
        return verb + (pages.size() == 1 ? " HTML page: " + pages.get(0).viewName()
                : " " + pages.size() + " HTML pages\n\n" + String.join("\n", pages.stream().map(p -> "- " + p.viewName()).toList()));
    }

    /** What the .json file of the page says, or null when there is none for this view. */
    private static Map<?, ?> state(Page page, byte[] json) {
        if(json == null) {
            return null;
        }
        try {
            return Json.parse(new String(json, StandardCharsets.UTF_8)) instanceof Map<?, ?> map && page.viewId().equals(map.get("viewId")) ? map : null;
        }
        catch(RuntimeException ex) {
            return null; // not readable: as if never promoted
        }
    }

    /** The page's .json file: its view, its state, and who did each step so far (from before) and when. */
    private static byte[] json(Page page, State state, Map<?, ?> before, String by) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("view", page.viewName());
        fields.put("viewId", page.viewId());
        fields.put("model", page.modelName());
        fields.put("page", page.file().substring(page.file().lastIndexOf('/') + 1));
        fields.put("state", state.id());
        for(State step : State.values()) {
            if(step == state) {
                fields.put(step.id(), LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
                fields.put(step.id() + "By", by);
                break;
            }
            for(String key : List.of(step.id(), step.id() + "By")) {
                if(before.get(key) != null) {
                    fields.put(key, String.valueOf(before.get(key)));
                }
            }
        }
        List<String> lines = fields.entrySet().stream()
                .map(f -> "  \"" + f.getKey() + "\": \"" + PatternRequests.escape(String.valueOf(f.getValue())) + "\"").toList();
        return ("{\n" + String.join(",\n", lines) + "\n}\n").getBytes(StandardCharsets.UTF_8);
    }
}
