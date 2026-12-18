package com.pixlabs.archi.enterprisetoolkit;

import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.Platform;
import org.osgi.framework.Bundle;

/**
 * What Report a bug sends: the text of a GitHub issue on the toolkit's repository (Markdown),
 * with the versions in use and, when asked, the plugin's last errors in Archi's log.
 */
public final class BugReport {

    static final String REPOSITORY = "https://github.com/Pix-I/archi-enterprise-toolkit";

    /** Windows opens no address longer than about 2080 characters. */
    static final int MAX_URL = 2000;

    private static final String BUNDLE = "com.pixlabs.archi.enterprisetoolkit";
    private static final int MAX_ERRORS = 3;
    private static final int MAX_LINES = 25;

    private BugReport() {
    }

    /** The issue's text. Empty parts are left out; errors is null or blank for none. */
    static String body(String happened, String steps, String errors) {
        StringBuilder body = new StringBuilder("### What happened\n\n").append(happened.strip()).append("\n\n");
        if(!steps.isBlank()) {
            body.append("### Steps to reproduce\n\n").append(steps.strip()).append("\n\n");
        }
        body.append("### Versions\n\n").append(versions()).append('\n');
        if(errors != null && !errors.isBlank()) {
            body.append("\n### Errors from Archi's log\n\n~~~~\n").append(errors.strip()).append("\n~~~~\n");
        }
        return body.toString();
    }

    /** The versions of the plugin, Archi, the operating system and Java, one per line. */
    static String versions() {
        return "- Plugin: " + version(BUNDLE) + "\n- Archi: " + version("com.archimatetool.editor")
                + "\n- System: " + System.getProperty("os.name") + " " + System.getProperty("os.version") + " (" + System.getProperty("os.arch") + ")"
                + "\n- Java: " + System.getProperty("java.version");
    }

    private static String version(String id) {
        Bundle bundle = Platform.getBundle(id);
        return bundle == null ? "?" : bundle.getVersion().toString();
    }

    /** The address of a new issue, filled in. */
    static String url(String title, String body) {
        return REPOSITORY + "/issues/new?title=" + encode(title.strip()) + "&body=" + encode(body);
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** The plugin's last errors in Archi's log, or "" when it has none or can't be read. */
    static String lastErrors() {
        File log = Platform.getLogFileLocation().toFile();
        if(!log.isFile()) {
            return "";
        }
        try {
            return lastErrors(new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8), System.getProperty("user.home"));
        }
        catch(IOException ex) {
            return "";
        }
    }

    /**
     * The last errors of the log's text that name the plugin (its own entries, or its classes in
     * the stack trace), each cut after its first lines. The home folder, which holds the user's
     * name, is written "~".
     */
    static String lastErrors(String log, String home) {
        List<List<String>> errors = new ArrayList<>();
        List<String> entry = null;
        for(String line : log.lines().toList()) {
            if(line.startsWith("!SESSION")) {
                entry = null;
            }
            else if(line.startsWith("!ENTRY ")) {
                // !ENTRY <bundle> <severity> <code> <date>: 4 is an error
                String[] parts = line.split(" ");
                entry = parts.length > 2 && parts[2].equals("4") ? new ArrayList<>() : null;
                if(entry != null) {
                    errors.add(entry);
                }
            }
            if(entry != null) {
                entry.add(line);
            }
        }
        List<String> ours = new ArrayList<>();
        for(List<String> error : errors) {
            if(error.stream().anyMatch(line -> line.contains(BUNDLE))) {
                String text = String.join("\n", error.subList(0, Math.min(MAX_LINES, error.size()))).strip();
                ours.add(error.size() > MAX_LINES ? text + "\n\t..." : text);
            }
        }
        String text = String.join("\n\n", ours.subList(Math.max(0, ours.size() - MAX_ERRORS), ours.size()));
        return home == null || home.isBlank() ? text : text.replace(home, "~");
    }
}
