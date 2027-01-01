package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.Platform;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

import com.pixlabs.archi.enterprisetoolkit.Xml;

/**
 * Where the plugin reads its patterns from: patterns.xml, patterns.archimate and rules.json
 * (what the build makes of the patterns model). They are those downloaded from the patterns
 * repository's release branch (Sync patterns), kept in the plugin's folder of Archi's settings
 * (the workspace's .metadata/.plugins/&lt;bundle&gt;/patterns), and else those built into the
 * plugin. The downloaded set is used whole: a file it lacks is missing, not taken from the jar,
 * except applications.xml (Application referential) and html-publication.xml (Publish HTML pages),
 * which releases made before 1.163.0 and 1.172.0 lack: the plugin's own is used then.
 */
public final class PatternFiles {

    /** The files of a release: what the build writes into target/patterns-release. */
    public static final List<String> FILES = List.of("patterns.xml", "patterns.archimate", "rules.json", "release.json", "applications.xml",
            "html-publication.xml");
    /** The applications of Application referential (built from the applications CSV): synced with the patterns. */
    public static final String APPLICATIONS = "applications.xml";
    /** The settings of Publish HTML pages (built from html-publication.json): synced with the patterns. */
    public static final String HTML_PUBLICATION = "html-publication.xml";
    /** The file of the downloaded set saying where it comes from (properties). */
    static final String SOURCE = "source.properties";

    /** Where a downloaded set comes from. */
    public record Source(String repository, String branch, String commit, String synced, String pluginVersion) {

        public String shortCommit() {
            return commit == null ? "" : commit.substring(0, Math.min(8, commit.length()));
        }
    }

    private static Path folderForTests;

    /** Goes up each time the downloaded set changes (install, clear), so what was read from it is read again. */
    private static volatile int generation;

    /** How many times the downloaded set changed in this Archi session. */
    public static int generation() {
        return generation;
    }

    private PatternFiles() {
    }

    /** The folder of the downloaded set (it may not exist), or null outside Archi. */
    public static Path folder() {
        if(folderForTests != null) {
            return folderForTests;
        }
        try {
            Bundle bundle = FrameworkUtil.getBundle(PatternFiles.class);
            return bundle == null ? null : Platform.getStateLocation(bundle).toFile().toPath().resolve("patterns");
        }
        catch(RuntimeException | LinkageError ex) {
            return null;
        }
    }

    /** Uses another folder for the downloaded set (tests). */
    static void useFolder(Path folder) {
        folderForTests = folder;
    }

    /** Where the downloaded set comes from, or null when the plugin uses its own patterns. */
    public static Source source() {
        Path folder = folder();
        if(folder == null || !Files.isRegularFile(folder.resolve(SOURCE)) || !Files.isRegularFile(folder.resolve("patterns.xml"))) {
            return null;
        }
        Properties properties = new Properties();
        try(InputStream in = Files.newInputStream(folder.resolve(SOURCE))) {
            properties.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        }
        catch(IOException ex) {
            return null;
        }
        return new Source(properties.getProperty("repository", ""), properties.getProperty("branch", ""),
                properties.getProperty("commit", ""), properties.getProperty("synced", ""), properties.getProperty("pluginVersion", ""));
    }

    /**
     * The file (one of {@link #FILES}): from the downloaded set when there is one, else from the
     * plugin. Null when missing. The caller closes it.
     */
    public static InputStream open(String name) throws IOException {
        if(source() != null) {
            Path file = folder().resolve(name);
            if(Files.isRegularFile(file)) {
                return Files.newInputStream(file);
            }
            if(!APPLICATIONS.equals(name) && !HTML_PUBLICATION.equals(name)) {
                return null;
            }
        }
        return PatternFiles.class.getResourceAsStream("/" + name);
    }

    /**
     * Replaces the downloaded set with these files (by name) and where they come from, at once:
     * written next to it first, then swapped in.
     */
    public static synchronized void install(Map<String, byte[]> files, Source source) throws IOException {
        Path folder = folder();
        if(folder == null) {
            throw new IOException("Archi has no settings folder for the plugin.");
        }
        Files.createDirectories(folder.getParent());
        Path next = Files.createTempDirectory(folder.getParent(), "patterns-new-");
        try {
            for(Map.Entry<String, byte[]> file : files.entrySet()) {
                if(FILES.contains(file.getKey())) {
                    Files.write(next.resolve(file.getKey()), file.getValue());
                }
            }
            Properties properties = new Properties();
            properties.setProperty("repository", source.repository());
            properties.setProperty("branch", source.branch());
            properties.setProperty("commit", source.commit());
            properties.setProperty("synced", source.synced());
            properties.setProperty("pluginVersion", source.pluginVersion() == null ? "" : source.pluginVersion());
            try(var out = Files.newBufferedWriter(next.resolve(SOURCE), StandardCharsets.UTF_8)) {
                properties.store(out, "Patterns downloaded by Sync patterns");
            }
            Path old = folder.resolveSibling("patterns-old");
            delete(old);
            if(Files.exists(folder)) {
                Files.move(folder, old, StandardCopyOption.ATOMIC_MOVE);
            }
            Files.move(next, folder, StandardCopyOption.ATOMIC_MOVE);
            delete(old);
            generation++;
        }
        catch(IOException ex) {
            delete(next);
            throw ex;
        }
    }

    /**
     * Why a downloaded set can't be used (null when it can): patterns.xml is needed, and each
     * file must read as what it is.
     */
    public static String problemWith(Map<String, byte[]> files) {
        byte[] xml = files.get("patterns.xml");
        if(xml == null) {
            return "it has no patterns.xml";
        }
        try {
            String root = Xml.parse(xml).getDocumentElement().getTagName();
            if(!"patterns".equals(root)) {
                return "patterns.xml is not a list of patterns";
            }
        }
        catch(Exception ex) {
            return "patterns.xml can't be read: " + ex.getMessage();
        }
        byte[] applications = files.get(APPLICATIONS);
        if(applications != null) {
            try {
                String root = Xml.parse(applications).getDocumentElement().getTagName();
                if(!"applications".equals(root)) {
                    return APPLICATIONS + " is not a list of applications";
                }
            }
            catch(Exception ex) {
                return APPLICATIONS + " can't be read: " + ex.getMessage();
            }
        }
        byte[] publication = files.get(HTML_PUBLICATION);
        if(publication != null) {
            try {
                var root = Xml.parse(publication).getDocumentElement();
                if(!"htmlPublication".equals(root.getTagName()) || Xml.children(root, "central").isEmpty()
                        || Xml.children(root, "validate").isEmpty() || Xml.children(root, "archive").isEmpty()) {
                    return HTML_PUBLICATION + " does not hold the steps of Publish HTML pages";
                }
            }
            catch(Exception ex) {
                return HTML_PUBLICATION + " can't be read: " + ex.getMessage();
            }
        }
        byte[] rules = files.get("rules.json");
        if(rules != null) {
            try {
                ConnectionRules.parse(new String(rules, StandardCharsets.UTF_8));
            }
            catch(RuntimeException ex) {
                return "rules.json can't be read: " + ex.getMessage();
            }
        }
        byte[] model = files.get("patterns.archimate");
        if(model != null) {
            try {
                Patterns.load(new java.io.ByteArrayInputStream(model));
            }
            catch(Exception ex) {
                return "patterns.archimate can't be read: " + ex.getMessage();
            }
        }
        return null;
    }

    /** Forgets the downloaded set: the plugin uses its own patterns again. */
    public static synchronized void clear() {
        Path folder = folder();
        if(folder != null) {
            delete(folder);
        }
        generation++;
    }

    private static void delete(Path folder) {
        if(folder == null || !Files.exists(folder)) {
            return;
        }
        try(Stream<Path> paths = Files.walk(folder)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        }
        catch(IOException ex) {
            ILog.of(PatternFiles.class).warn("Could not delete " + folder, ex);
        }
    }
}
