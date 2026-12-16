package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.net.URI;
import java.util.Locale;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.Platform;
import org.eclipse.equinox.security.storage.EncodingUtils;
import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.SecurePreferencesFactory;

/**
 * Git passwords (or personal access tokens) remembered in Archi's secure storage (Eclipse Secure
 * Storage: the macOS Keychain, Windows' user account, or a master password on Linux), one per
 * host: /com.pixlabs.archi.enterprisetoolkit/git/&lt;host&gt; holds the username and the
 * password (encrypted). Nothing is ever written in plain text: without secure storage, nothing
 * is remembered. Archi's Preferences > General > Security > Secure Storage lists and deletes them.
 */
public final class GitSecrets {

    private static final String ROOT = "/com.pixlabs.archi.enterprisetoolkit/git";
    private static final String USERNAME = "username";
    private static final String PASSWORD = "password";

    /** A remembered sign-in. */
    public record Saved(String username, char[] password) {
    }

    private GitSecrets() {
    }

    /** Whether Archi has secure storage. */
    public static boolean available() {
        try {
            return Platform.getBundle("org.eclipse.equinox.security") != null && SecurePreferencesFactory.getDefault() != null;
        }
        catch(RuntimeException | LinkageError ex) {
            return false;
        }
    }

    /** The host a repository address is filed under (lower case), or null for an address without one. */
    static String host(String url) {
        try {
            String host = URI.create(url == null ? "" : url.strip()).getHost();
            return host == null || host.isBlank() ? null : host.toLowerCase(Locale.ROOT);
        }
        catch(IllegalArgumentException ex) {
            return null;
        }
    }

    /** The sign-in remembered for the repository's host, or null (none, or the user cancelled the master password). */
    public static Saved load(String url) {
        ISecurePreferences node = node(url, false);
        if(node == null) {
            return null;
        }
        try {
            String password = node.get(PASSWORD, null);
            return password == null ? null : new Saved(node.get(USERNAME, ""), password.toCharArray());
        }
        catch(Exception | LinkageError ex) {
            ILog.of(GitSecrets.class).warn("Could not read the remembered git password", ex);
            return null;
        }
    }

    /** Remembers the sign-in for the repository's host; returns null when done, else why not. */
    public static String save(String url, String username, char[] password) {
        if(password == null || password.length == 0) {
            return "There is no password to remember.";
        }
        ISecurePreferences node = node(url, true);
        if(node == null) {
            return available() ? "The repository address has no host." : "Archi has no secure storage.";
        }
        try {
            node.put(USERNAME, username == null ? "" : username.strip(), false);
            node.put(PASSWORD, new String(password), true);
            node.flush();
            return null;
        }
        catch(Exception | LinkageError ex) {
            ILog.of(GitSecrets.class).warn("Could not remember the git password", ex);
            return "Could not remember the password: " + ex.getMessage();
        }
    }

    /** Forgets the sign-in remembered for the repository's host. */
    public static void forget(String url) {
        ISecurePreferences node = node(url, false);
        if(node != null) {
            try {
                node.removeNode();
                SecurePreferencesFactory.getDefault().flush();
            }
            catch(Exception | LinkageError ex) {
                ILog.of(GitSecrets.class).warn("Could not forget the git password", ex);
            }
        }
    }

    /** Whether a sign-in is remembered for the repository's host. */
    public static boolean has(String url) {
        ISecurePreferences node = node(url, false);
        try {
            return node != null && java.util.Arrays.asList(node.keys()).contains(PASSWORD);
        }
        catch(RuntimeException | LinkageError ex) {
            return false;
        }
    }

    private static ISecurePreferences node(String url, boolean create) {
        String host = host(url);
        if(host == null || !available()) {
            return null;
        }
        try {
            ISecurePreferences root = SecurePreferencesFactory.getDefault();
            String path = ROOT + "/" + EncodingUtils.encodeSlashes(host);
            return create || root.nodeExists(path) ? root.node(path) : null;
        }
        catch(RuntimeException | LinkageError ex) {
            return null;
        }
    }
}
