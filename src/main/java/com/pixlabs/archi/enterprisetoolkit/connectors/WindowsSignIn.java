package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.ProtocolException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Calls made with Windows sign-in ("authentication": "windows" in repository-connector.json):
 * when the server answers "WWW-Authenticate: Negotiate" (or NTLM), Java's own HTTP client
 * (HttpURLConnection) signs in as the Windows user, without asking for a password:
 * <ul>
 * <li>Kerberos, through Windows' own security (SSPI), with the user's logon tickets;</li>
 * <li>NTLM, for hosts Windows trusts (the Local intranet zone, as Edge and Chrome do).</li>
 * </ul>
 * The java.net.http client used otherwise doesn't do either, hence this second way of calling.
 */
public final class WindowsSignIn {

    /** What came back: status, headers (names in lower case) and body; or an error. */
    public record Answer(int status, Map<String, List<String>> headers, String body, String error, boolean unreachable) {

        /** The server still asks for a sign-in after ours (or ours couldn't be made). */
        public boolean refused() {
            return status == 401;
        }
    }

    private static volatile boolean prepared;
    /** Set once a connector with Windows sign-in is loaded: Swagger URLs are then read with it too. */
    private static volatile boolean inUse;

    private WindowsSignIn() {
    }

    static void inUse() {
        inUse = true;
    }

    /** Whether a connector with Windows sign-in was loaded (for calls made without a connector at hand). */
    public static boolean isInUse() {
        return inUse;
    }

    /**
     * Lets Java sign in with the Windows user. These are settings of the whole Java process,
     * so they are only set when not set already (e.g. in Archi.ini), and only for this way of calling.
     */
    static synchronized void prepare() {
        if(prepared) {
            return;
        }
        if(System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            // Kerberos through SSPI, with the tickets Windows got at logon
            setIfAbsent("sun.security.jgss.native", "true");
            // NTLM with the logged-on user, only for hosts in the Local intranet zone
            setIfAbsent("jdk.http.ntlm.transparentAuth", "trustedHosts");
        }
        // let Kerberos use the logon credentials rather than only those of a JAAS login
        setIfAbsent("javax.security.auth.useSubjectCredsOnly", "false");
        prepared = true;
    }

    private static void setIfAbsent(String name, String value) {
        if(System.getProperty(name) == null) {
            System.setProperty(name, value);
        }
    }

    /**
     * Makes one call. Headers named Authorization are not sent: the sign-in sets it.
     * Redirects are followed; the body (may be null) is sent when not empty.
     */
    public static Answer send(String method, URI uri, Map<String, List<String>> headers, String body) {
        prepare();
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection)uri.toURL().openConnection();
            try {
                connection.setRequestMethod(method);
            }
            catch(ProtocolException ex) {
                return new Answer(-1, Map.of(), null, method + " can't be sent with Windows sign-in (Java's client only knows GET, POST, PUT, DELETE, HEAD, OPTIONS and TRACE)", false);
            }
            connection.setConnectTimeout(5_000);
            connection.setReadTimeout(30_000);
            connection.setInstanceFollowRedirects(true);
            connection.setUseCaches(false);
            for(Map.Entry<String, List<String>> header : headers.entrySet()) {
                if(header.getKey().equalsIgnoreCase("Authorization")) {
                    continue;
                }
                for(String value : header.getValue()) {
                    connection.addRequestProperty(header.getKey(), value);
                }
            }
            if(body != null && !body.isEmpty()) {
                connection.setDoOutput(true);
                try(OutputStream out = connection.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            Map<String, List<String>> answerHeaders = new LinkedHashMap<>();
            connection.getHeaderFields().forEach((name, values) -> {
                if(name != null) {
                    answerHeaders.put(name.toLowerCase(Locale.ROOT), values);
                }
            });
            InputStream in = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String text = in == null ? "" : read(in);
            return new Answer(status, answerHeaders, text, null, false);
        }
        catch(java.net.ConnectException | java.net.SocketTimeoutException | java.net.UnknownHostException ex) {
            return new Answer(-1, Map.of(), null, "could not connect to " + uri.getScheme() + "://" + uri.getAuthority(), true);
        }
        catch(IOException | RuntimeException ex) {
            String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            return new Answer(-1, Map.of(), null, message, false);
        }
        finally {
            if(connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String read(InputStream in) throws IOException {
        try(in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            in.transferTo(out);
            return out.toString(StandardCharsets.UTF_8);
        }
    }

    /**
     * Why a 401 came back with Windows sign-in on, for messages; null when the answer is not a 401.
     */
    public static String whyRefused(Answer answer) {
        if(!answer.refused()) {
            return null;
        }
        List<String> asked = answer.headers().getOrDefault("www-authenticate", List.of());
        String schemes = asked.isEmpty() ? "nothing" : String.join(", ", asked.stream().map(s -> s.split(" ", 2)[0]).distinct().toList());
        return "The server refused the Windows sign-in (it asks for: " + schemes + "). Check that:\n"
                + "- you are signed in to the company domain;\n"
                + "- the URL uses the server's real name, not an alias or IP address (Kerberos needs it);\n"
                + "- for NTLM, the host is in Windows' Local intranet zone.";
    }
}
