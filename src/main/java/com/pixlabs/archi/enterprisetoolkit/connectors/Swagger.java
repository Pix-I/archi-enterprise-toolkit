package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the Swagger import needs from a Swagger 2.0 or OpenAPI 3.x (3.0, 3.1, 3.2) document,
 * in JSON or YAML: the title, the base URL and the endpoints. notes lists what was left
 * out (e.g. webhooks), for the import's report.
 */
public record Swagger(String title, String baseUrl, List<Endpoint> endpoints, List<String> notes) {

    public Swagger {
        endpoints = List.copyOf(endpoints);
        notes = notes == null ? List.of() : List.copyOf(notes);
    }

    public Swagger(String title, String baseUrl, List<Endpoint> endpoints) {
        this(title, baseUrl, endpoints, List.of());
    }

    /** One operation: HTTP method (upper case), path as written in the Swagger, and its name. */
    public record Endpoint(String method, String path, String name) {

        /** Identifies the endpoint across imports. */
        public String key() {
            return method + " " + path;
        }
    }

    /** The fixed methods of a path item; "query" is new in OpenAPI 3.2. */
    private static final List<String> METHODS = List.of("get", "put", "post", "delete", "options", "head", "patch", "trace", "query");
    private static final Pattern VARIABLE = Pattern.compile("\\{([^}]+)\\}");

    /** Reads a Swagger 2.0 or OpenAPI 3.x document, written in JSON or YAML. */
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
        String swaggerVersion = root.get("swagger") instanceof String v ? v.strip() : null;
        String openApiVersion = root.get("openapi") instanceof String v ? v.strip() : null;
        if(swaggerVersion == null && openApiVersion == null) {
            throw new IllegalArgumentException("Not a Swagger 2.0 or OpenAPI 3 file: \"swagger\" or \"openapi\" is missing.");
        }
        boolean swagger2 = openApiVersion == null;
        if(swagger2 ? !swaggerVersion.startsWith("2.") : !openApiVersion.startsWith("3.")) {
            throw new IllegalArgumentException((swagger2 ? "Swagger " + swaggerVersion : "OpenAPI " + openApiVersion)
                    + " is not supported: Swagger 2.0 and OpenAPI 3.x are.");
        }
        List<String> notes = new ArrayList<>();
        Map<?, ?> paths;
        if(root.get("paths") instanceof Map<?, ?> p) {
            paths = p;
        }
        else if(!swagger2 && root.containsKey("webhooks")) {
            paths = Map.of(); // OpenAPI 3.1+: an API may only describe webhooks
        }
        else {
            throw new IllegalArgumentException("The Swagger file has no \"paths\".");
        }
        if(root.get("webhooks") instanceof Map<?, ?> webhooks && !webhooks.isEmpty()) {
            notes.add(webhooks.size() + (webhooks.size() == 1 ? " webhook" : " webhooks")
                    + " (requests the API sends, not endpoints it offers) not imported: " + String.join(", ", keys(webhooks)) + ".");
        }

        String title = root.get("info") instanceof Map<?, ?> info && info.get("title") instanceof String t ? t : null;
        String baseUrl = swagger2 ? swagger2BaseUrl(root) : openApiBaseUrl(root);

        List<Endpoint> endpoints = new ArrayList<>();
        for(Map.Entry<?, ?> path : paths.entrySet()) {
            if(!(path.getKey() instanceof String pathName) || !(path.getValue() instanceof Map<?, ?> item)) {
                continue;
            }
            Map<?, ?> operations = resolvePathItem(root, pathName, item, notes);
            for(Map.Entry<?, ?> operation : operations.entrySet()) {
                String method = String.valueOf(operation.getKey()).toLowerCase(Locale.ROOT);
                if(!METHODS.contains(method) || !(operation.getValue() instanceof Map<?, ?> details)) {
                    continue; // e.g. "parameters" shared by the path's operations
                }
                String upper = method.toUpperCase(Locale.ROOT);
                endpoints.add(new Endpoint(upper, pathName, nameOf(details, upper, pathName)));
            }
            // OpenAPI 3.2: other HTTP methods, named as they are sent (e.g. LINK, COPY)
            if(operations.get("additionalOperations") instanceof Map<?, ?> additional) {
                for(Map.Entry<?, ?> operation : additional.entrySet()) {
                    if(operation.getValue() instanceof Map<?, ?> details) {
                        String method = String.valueOf(operation.getKey()).strip();
                        endpoints.add(new Endpoint(method, pathName, nameOf(details, method, pathName)));
                    }
                }
            }
        }
        return new Swagger(title, baseUrl, endpoints, notes);
    }

    /**
     * A path item, following its "$ref" when it points inside the document
     * (e.g. #/components/pathItems/pets); fields next to the $ref win (OpenAPI 3.1).
     */
    private static Map<?, ?> resolvePathItem(Map<?, ?> root, String pathName, Map<?, ?> item, List<String> notes) {
        Map<Object, Object> resolved = new LinkedHashMap<>();
        Map<?, ?> current = item;
        java.util.Set<String> seen = new java.util.HashSet<>();
        while(current.get("$ref") instanceof String ref) {
            if(!ref.startsWith("#/") || !seen.add(ref)) {
                notes.add("Path " + pathName + " refers to " + ref + (ref.startsWith("#/") ? " in a loop" : ", in another file") + ": not imported.");
                break;
            }
            Object target = pointer(root, ref);
            if(!(target instanceof Map<?, ?> next)) {
                notes.add("Path " + pathName + " refers to " + ref + ", which is not in the file: not imported.");
                break;
            }
            current.forEach((k, v) -> {
                if(!"$ref".equals(k)) {
                    resolved.putIfAbsent(k, v);
                }
            });
            current = next;
        }
        if(!(current.get("$ref") instanceof String)) {
            current.forEach(resolved::putIfAbsent);
        }
        return resolved;
    }

    /** A JSON pointer inside the document: #/components/pathItems/pets (~1 is /, ~0 is ~). */
    private static Object pointer(Map<?, ?> root, String ref) {
        Object current = root;
        for(String part : ref.substring(2).split("/", -1)) {
            String name = java.net.URLDecoder.decode(part.replace("+", "%2B"), java.nio.charset.StandardCharsets.UTF_8)
                    .replace("~1", "/").replace("~0", "~");
            if(!(current instanceof Map<?, ?> map) || !map.containsKey(name)) {
                return null;
            }
            current = map.get(name);
        }
        return current;
    }

    private static List<String> keys(Map<?, ?> map) {
        List<String> keys = new ArrayList<>();
        map.keySet().forEach(k -> keys.add(String.valueOf(k)));
        return keys;
    }

    /**
     * The same Swagger with its base URL made absolute against where the document was
     * read from (an http(s) URL): a relative server URL such as /api/v1, or none at all
     * (the API is then served from the document's host, under "/").
     */
    public Swagger resolvedAgainst(String location) {
        if(location == null || !location.toLowerCase(Locale.ROOT).matches("https?://.*")) {
            return this;
        }
        if(baseUrl != null && baseUrl.matches("(?i)[a-z][a-z0-9+.-]*://.*")) {
            return this;
        }
        try {
            String resolved = java.net.URI.create(location).resolve(baseUrl == null || baseUrl.isBlank() ? "/" : baseUrl).toString();
            return new Swagger(title, resolved, endpoints, notes);
        }
        catch(IllegalArgumentException ex) {
            return this;
        }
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

    /** The first server's URL with its variables filled in from their defaults (OpenAPI 3); may be relative, e.g. /api. */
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
