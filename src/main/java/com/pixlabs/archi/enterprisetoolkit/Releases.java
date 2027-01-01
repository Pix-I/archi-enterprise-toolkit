package com.pixlabs.archi.enterprisetoolkit;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.osgi.framework.Version;
import org.w3c.dom.Element;

/**
 * The releases of the plugin of config/connectors/releases.json (built into releases.xml), and the
 * one chosen in Preferences > Release: where Auto-update plugin finds newer builds. None chosen
 * means the folder the plugin was built in. What the check at Archi's start needs to remember (the
 * commit seen last, the version skipped) is kept with the choice, as is the Admin flag of that tab.
 */
public final class Releases {

    private static final String CHOSEN = "release.chosen";
    private static final String SKIPPED_VERSION = "release.skippedVersion";
    private static final String SEEN_COMMIT = "release.seenCommit";
    private static final String SEEN_VERSION = "release.seenVersion";
    private static final String ADMIN = "admin";
    private static final String SIGN_IN_SKIPPED = "release.signInSkipped";

    /** git: path is the repository's address, its branch ("": the default one) and folder ("": the root). Else path is a folder. */
    public record Release(String name, boolean git, String path, String branch, String folder) {

        public String where() {
            return git ? path + (branch.isEmpty() ? "" : ", branch " + branch) + (folder.isEmpty() ? "" : ", folder " + folder) : path;
        }
    }

    private Releases() {
    }

    /** The releases configured (none when the file can't be read: that is logged). */
    public static List<Release> all() {
        List<Release> releases = new ArrayList<>();
        try(InputStream in = Releases.class.getResourceAsStream("/releases.xml")) {
            if(in != null) {
                for(Element e : Xml.children(Xml.parse(in).getDocumentElement(), "release")) {
                    releases.add(new Release(e.getAttribute("name"), "git".equals(e.getAttribute("type")), e.getAttribute("path"),
                            e.getAttribute("branch"), e.getAttribute("folder")));
                }
            }
        }
        catch(Exception ex) {
            ILog.of(Releases.class).error("Could not read the releases", ex);
        }
        return releases;
    }

    /** The release chosen, or null for the build folder (also when the one chosen is no longer configured). */
    public static Release chosen() {
        String name = get(CHOSEN);
        return all().stream().filter(r -> r.name().equals(name)).findFirst().orElse(null);
    }

    /** Chooses a release (null: the build folder); what was remembered of another one is forgotten. */
    public static void choose(Release release) {
        String name = release == null ? "" : release.name();
        if(!name.equals(get(CHOSEN))) {
            set(CHOSEN, name);
            for(String key : List.of(SKIPPED_VERSION, SEEN_COMMIT, SEEN_VERSION, SIGN_IN_SKIPPED)) {
                set(key, "");
            }
        }
    }

    /** Whether the version is the one the user doesn't want to be asked about again. */
    public static boolean isSkipped(Version version) {
        return version.toString().equals(get(SKIPPED_VERSION));
    }

    public static void skip(Version version) {
        set(SKIPPED_VERSION, version.toString());
    }

    /** The newest version at that commit, when it is the one looked at last; else null. */
    public static Version seenAt(Release release, String commit) {
        if(commit.isEmpty() || !(release.where() + " " + commit).equals(get(SEEN_COMMIT))) {
            return null;
        }
        try {
            return Version.parseVersion(get(SEEN_VERSION)); // none: 0.0.0
        }
        catch(IllegalArgumentException ex) {
            return null;
        }
    }

    /** version: null when there is no build there. */
    public static void seen(Release release, String commit, Version version) {
        set(SEEN_COMMIT, release.where() + " " + commit);
        set(SEEN_VERSION, version == null ? "" : version.toString());
    }

    /** Whether the git sign-in was cancelled at Archi's start: it is then not asked again there. */
    public static boolean signInSkipped() {
        return !get(SIGN_IN_SKIPPED).isEmpty();
    }

    public static void setSignInSkipped(boolean skipped) {
        set(SIGN_IN_SKIPPED, skipped ? "true" : "");
    }

    /** Whether Admin is ticked in Preferences > Release (off by default): shows the entries for those who manage the patterns. */
    public static boolean isAdmin() {
        return !get(ADMIN).isEmpty();
    }

    public static void setAdmin(boolean admin) {
        set(ADMIN, admin ? "true" : "");
    }

    private static String get(String key) {
        try {
            return InstanceScope.INSTANCE.getNode(Features.NODE).get(key, "");
        }
        catch(RuntimeException | LinkageError ex) {
            return ""; // no preference service (outside Archi)
        }
    }

    private static void set(String key, String value) {
        try {
            IEclipsePreferences preferences = InstanceScope.INSTANCE.getNode(Features.NODE);
            if(value.isEmpty()) {
                preferences.remove(key);
            }
            else {
                preferences.put(key, value);
            }
            preferences.flush();
        }
        catch(Exception | LinkageError ex) {
            ILog.of(Releases.class).error("Could not save the release settings", ex);
        }
    }
}
