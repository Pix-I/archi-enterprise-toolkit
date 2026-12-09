package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the Swagger import needs from a Swagger 2.0 or OpenAPI 3 document (JSON):
 * the title, the base URL and the endpoints.
 */
public record Swagger(String title, String baseUrl, List<Endpoint> endpoints) {

    /** One operation: HTTP method (upper case), path as written in the Swagger, and its name. */
    public record Endpoint(String method, String path, String name) {

        /** Identifies the endpoint across imports. */
        public String key() {
            return method + " " + path;
        }
    }

    private static final List<String> METHODS = List.of("get", "put", "post", "delete", "options", "head", "patch", "trace");
    private static final Pattern VARIABLE = Pattern.compile("\\{([^}]+)\\}");

    /** Reads a Swagger 2.0 or OpenAPI 3 document, written in JSON or YAML. */
    public static Swagger parse(String text) {
        return from(isJson(text) ? Json.parse(text) : Yaml.parse(text));
    }

    /** JSON starts with { or [; anything else is read as YAML. */
    static boolean isJson(String text) {
        String start = text.stripLeading();
        if(start.startsWith("\uFEFF")) {
            start = start.substring(1).stripLeading();
        }
        return start.startsWith("{") || start.startsWith("[");
    }

    /** Reads a Swagger already parsed by {@link Json#parse} (e.g. found inside a repository answer). */
    public static Swagger from(Object json) {
        if(!(json instanceof Map<?, ?> root)) {
            throw new IllegalArgumentException("A Swagger must be an object (in JSON or YAML).");
        }
        boolean swagger2 = root.get("swagger") instanceof String;
        if(!swagger2 && !(root.get("openapi") instanceof String)) {
            throw new IllegalArgumentException("Not a Swagger 2.0 or OpenAPI 3 file: \"swagger\" or \"openapi\" is missing.");
        }
        if(!(root.get("paths") instanceof Map<?, ?> paths)) {
            throw new IllegalArgumentException("The Swagger file has no \"paths\".");
        }

        String title = root.get("info") instanceof Map<?, ?> info && info.get("title") instanceof String t ? t : null;
        String baseUrl = swagger2 ? swagger2BaseUrl(root) : openApiBaseUrl(root);

        List<Endpoint> endpoints = new ArrayList<>();
        for(Map.Entry<?, ?> path : paths.entrySet()) {
            if(!(path.getKey() instanceof String pathName) || !(path.getValue() instanceof Map<?, ?> operations)) {
                continue;
            }
            for(Map.Entry<?, ?> operation : operations.entrySet()) {
                String method = String.valueOf(operation.getKey()).toLowerCase(Locale.ROOT);
                if(!METHODS.contains(method) || !(operation.getValue() instanceof Map<?, ?> details)) {
                    continue; // e.g. "parameters" shared by the path's operations
                }
                String upper = method.toUpperCase(Locale.ROOT);
                endpoints.add(new Endpoint(upper, pathName, nameOf(details, upper, pathName)));
            }
        }
        return new Swagger(title, baseUrl, List.copyOf(endpoints));
    }

    /** The operation id, else the summary, else "GET /ducks". */
    private static String nameOf(Map<?, ?> operation, String method, String path) {
        for(String field : List.of("operationId", "summary")) {
            if(operation.get(field) instanceof String value && !value.isBlank()) {
                return value.strip();
            }
        }
        return method + " " + path;
    }

    /** scheme://host + basePath (Swagger 2.0); null when there is no host or base path. */
    private static String swagger2BaseUrl(Map<?, ?> root) {
        String host = root.get("host") instanceof String h && !h.isBlank() ? h.strip() : null;
        String basePath = root.get("basePath") instanceof String b ? b.strip() : "";
        if(host == null) {
            return basePath.isEmpty() ? null : basePath;
        }
        String scheme = "https";
        if(root.get("schemes") instanceof List<?> schemes && !schemes.isEmpty() && !schemes.contains("https")
                && schemes.get(0) instanceof String first) {
            scheme = first;
        }
        return scheme + "://" + host + basePath;
    }

    /** The first server's URL with its variables filled in from their defaults (OpenAPI 3). */
    private static String openApiBaseUrl(Map<?, ?> root) {
        if(!(root.get("servers") instanceof List<?> servers) || servers.isEmpty()
                || !(servers.get(0) instanceof Map<?, ?> server) || !(server.get("url") instanceof String url)) {
            return null;
        }
        Map<?, ?> variables = server.get("variables") instanceof Map<?, ?> v ? v : Map.of();
        Matcher matcher = VARIABLE.matcher(url);
        StringBuilder out = new StringBuilder();
        while(matcher.find()) {
            Object variable = variables.get(matcher.group(1));
            String value = variable instanceof Map<?, ?> m && m.get("default") instanceof String d ? d : matcher.group();
            matcher.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
