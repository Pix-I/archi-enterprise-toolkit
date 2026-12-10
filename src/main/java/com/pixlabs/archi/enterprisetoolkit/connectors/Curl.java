package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Search repository's "Curl" entry: a simple HTTP client. Any method, URL, headers and body;
 * the answer is shown whole, with its headers. Kept apart from the window so it can be
 * tested without Archi.
 */
public final class Curl {

    /** The name of the Curl entry. */
    public static final String ENTRY = "Curl";

    /** The methods offered (any other can be typed). */
    public static final List<String> METHODS = List.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS");

    /** One header line, "Name: value". */
    public record Header(String name, String value) {
    }

    /** What came back: status, headers and body, or an error. note: shown before the headers (e.g. why a sign-in was refused). */
    public record Response(String method, URI uri, int status, HttpHeaders headers, String body, String error, long millis, String note) {

        public Response(String method, URI uri, int status, HttpHeaders headers, String body, String error, long millis) {
            this(method, uri, status, headers, body, error, millis, null);
        }
    }

    /** A request that can't be sent as typed. */
    public static final class BadRequestException extends Exception {

        private static final long serialVersionUID = 1L;

        public BadRequestException(String message) {
            super(message);
        }
    }

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private Curl() {
    }

    /** The connector's headers as text, one "Name: value" per line, to start from. */
    public static String headerText(Map<String, String> headers) {
        StringBuilder out = new StringBuilder();
        headers.forEach((name, value) -> out.append(name).append(": ").append(value).append('\n'));
        return out.toString();
    }

    /** The header lines: "Name: value" each, blank lines ignored. */
    public static List<Header> headers(String text) throws BadRequestException {
        List<Header> headers = new ArrayList<>();
        int n = 0;
        for(String line : (text == null ? "" : text).split("\\R")) {
            n++;
            if(line.isBlank()) {
                continue;
            }
            int colon = line.indexOf(':');
            if(colon <= 0 || line.substring(0, colon).isBlank()) {
                throw new BadRequestException("header line " + n + " must be \"Name: value\": " + line.strip());
            }
            headers.add(new Header(line.substring(0, colon).strip(), line.substring(colon + 1).strip()));
        }
        return headers;
    }

    /** The URL as typed (spaces become %20); it must be http or https. */
    public static URI uri(String url) throws BadRequestException {
        String text = url == null ? "" : url.strip().replace(" ", "%20");
        try {
            URI uri = URI.create(text);
            if(uri.getScheme() == null || !(uri.getScheme().equalsIgnoreCase("http") || uri.getScheme().equalsIgnoreCase("https"))
                    || uri.getHost() == null) {
                throw new BadRequestException("the URL must start with http:// or https:// and name a host: " + text);
            }
            return uri;
        }
        catch(IllegalArgumentException ex) {
            throw new BadRequestException("not a valid URL: " + text);
        }
    }

    /** The method as typed, in capitals; letters only. */
    public static String method(String method) throws BadRequestException {
        String text = method == null ? "" : method.strip().toUpperCase(Locale.ROOT);
        if(!text.matches("[A-Z]+")) {
            throw new BadRequestException("the method must be a word such as GET or POST");
        }
        return text;
    }

    /** Builds the request: the body is sent when there is one (whatever the method). */
    public static HttpRequest request(String method, String url, String headerText, String body) throws BadRequestException {
        String verb = method(method);
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(url)).timeout(Duration.ofSeconds(30));
        boolean hasBody = body != null && !body.isEmpty();
        builder.method(verb, hasBody ? HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8) : HttpRequest.BodyPublishers.noBody());
        for(Header header : headers(headerText)) {
            try {
                builder.header(header.name(), header.value());
            }
            catch(IllegalArgumentException ex) {
                // e.g. Host, Connection, Content-Length: set by Java itself
                throw new BadRequestException("the header \"" + header.name() + "\" can't be set here (" + ex.getMessage() + ")");
            }
        }
        return builder.build();
    }

    /**
     * Sends the request and waits for the answer; with windowsSignIn, through {@link WindowsSignIn}
     * (the body is passed again, as an HttpRequest's body can't be read back).
     */
    public static Response send(HttpRequest request, String body, boolean windowsSignIn) {
        if(!windowsSignIn) {
            return send(request);
        }
        long start = System.nanoTime();
        WindowsSignIn.Answer answer = WindowsSignIn.send(request.method(), request.uri(), request.headers().map(), body);
        if(answer.error() != null) {
            return new Response(request.method(), request.uri(), -1, null, null, answer.error(), elapsed(start));
        }
        return new Response(request.method(), request.uri(), answer.status(), HttpHeaders.of(answer.headers(), (name, value) -> true),
                answer.body(), null, elapsed(start), WindowsSignIn.whyRefused(answer));
    }

    /** Sends the request and waits for the answer. */
    public static Response send(HttpRequest request) {
        long start = System.nanoTime();
        try {
            HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Response(request.method(), request.uri(), response.statusCode(), response.headers(), response.body(), null, elapsed(start));
        }
        catch(java.net.ConnectException | java.net.http.HttpConnectTimeoutException ex) {
            return new Response(request.method(), request.uri(), -1, null, null,
                    "could not connect to " + request.uri().getScheme() + "://" + request.uri().getAuthority(), elapsed(start));
        }
        catch(InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new Response(request.method(), request.uri(), -1, null, null, "cancelled", elapsed(start));
        }
        catch(Exception ex) {
            String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            return new Response(request.method(), request.uri(), -1, null, null, message, elapsed(start));
        }
    }

    private static long elapsed(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }

    /** The status line: "HTTP 200  ·  GET http://...  ·  35 ms". */
    public static String status(Response response) {
        String call = response.method() + " " + response.uri();
        if(response.error() != null) {
            return "Error: " + response.error() + "  ·  " + call;
        }
        return "HTTP " + response.status() + "  ·  " + call + "  ·  " + response.millis() + " ms";
    }

    /** The response headers, then a blank line, then the body (JSON indented). */
    public static String text(Response response) {
        if(response.error() != null) {
            return "Error: " + response.error();
        }
        StringBuilder out = new StringBuilder();
        if(response.note() != null) {
            out.append(response.note()).append("\n\n");
        }
        if(response.headers() != null) {
            response.headers().map().forEach((name, values) -> {
                if(!name.startsWith(":")) {
                    values.forEach(value -> out.append(name).append(": ").append(value).append('\n'));
                }
            });
        }
        out.append('\n');
        String body = response.body() == null ? "" : response.body();
        out.append(body.isBlank() ? "(empty body)" : RepositorySearch.prettyOrRaw(body));
        return out.toString();
    }
}
