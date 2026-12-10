package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Text helpers for "Search repository..." (kept apart from the window so they can be
 * tested without Archi): how entries and parameters are named, and how a result is shown.
 */
public final class RepositorySearch {

    private RepositorySearch() {
    }

    /** The name of the Debug entry (any text after the source, raw answer). */
    public static final String DEBUG = "Debug";

    /** What a search shows: a status line, then the items to click, or a text (single result, error, debug). */
    public record Shown(String status, String listPath, List<RepositoryConnector.Item> items, String text) {

        /** True when there are items to click rather than a text. */
        public boolean isList() {
            return items != null;
        }
    }

    /** The entry's displayName, or e.g. "application-component: kind=component,metadata.name=%element.name%" */
    public static String entryLabel(RepositoryConnector.Rule rule) {
        if(rule.displayName() != null) {
            return rule.displayName();
        }
        String type = rule.elementType().replaceAll("([a-z])([A-Z])", "$1-$2").toLowerCase(java.util.Locale.ROOT);
        return type + ": " + rule.sourceType() + rule.sourceFilter();
    }

    /** The name asked for: %element.name% -> name, %element.properties.Owner% -> Owner. */
    public static String parameterLabel(String placeholder) {
        if(placeholder.startsWith("element.properties.")) {
            return placeholder.substring("element.properties.".length());
        }
        return placeholder.startsWith("element.") ? placeholder.substring("element.".length()) : placeholder;
    }

    /** The URL with the values filled in so far, for the preview under the fields. */
    public static String preview(RepositoryConnector connector, RepositoryConnector.Rule rule, Map<String, String> values) {
        String filter = rule.sourceFilter();
        for(String name : RepositoryConnector.placeholders(rule)) {
            String value = values.get(name);
            filter = filter.replace("%" + name + "%", value == null || value.isBlank() ? "%" + name + "%" : RepositoryConnector.encode(value.strip()));
        }
        return connector.source() + rule.sourceType() + filter;
    }

    /** Debug: the source followed by the text as typed (spaces become %20). */
    public static String debugUrl(RepositoryConnector connector, String text) {
        return connector.source() + (text == null ? "" : text.strip().replace(" ", "%20"));
    }

    /** The status line of an answer: "HTTP 200 OK  ·  http://..." */
    public static String status(RepositoryConnector.Result result) {
        if(result.error() != null) {
            return "Error: " + result.error() + (result.uri() != null ? "  \u00B7  " + result.uri() : "");
        }
        return "HTTP " + result.status() + (result.ok() ? " OK" : "") + "  \u00B7  " + result.uri();
    }

    /**
     * What a search shows (not Debug): the items of the list in the answer, each named by the
     * entry's itemName, or the single result when the answer holds no list of objects. An
     * error, a failed call or an answer that is not JSON is shown as text.
     */
    public static Shown shown(RepositoryConnector.Result result, RepositoryConnector.Rule rule) {
        String status = status(result);
        if(result.error() != null) {
            return new Shown(status, null, null, "The search failed: " + result.error() + ".");
        }
        String body = result.body() == null ? "" : result.body();
        if(!result.ok()) {
            return new Shown(status, null, null, body.isBlank() ? "(empty response)" : prettyOrRaw(body));
        }
        if(body.isBlank()) {
            return new Shown(status, null, null, "(empty response)");
        }
        Object json;
        try {
            json = Json.parse(body);
        }
        catch(RuntimeException ex) {
            return new Shown(status, null, null, body);
        }
        Map.Entry<String, List<?>> list = listIn(json);
        if(list == null) {
            StringBuilder out = new StringBuilder();
            pretty(json, 0, out);
            return new Shown(status + "  \u00B7  1 result", null, null, out.toString());
        }
        List<RepositoryConnector.Item> items = name(list.getValue(), list.getKey(), rule.itemName());
        return new Shown(status + "  \u00B7  " + items.size() + (items.size() == 1 ? " result" : " results"), list.getKey(), items, null);
    }

    /**
     * The list of results in an answer, with its path ("" for the answer itself): the first list
     * of objects found level by level, else the first empty list; null when there is neither.
     */
    static Map.Entry<String, List<?>> listIn(Object json) {
        List<Map.Entry<String, Object>> level = new java.util.ArrayList<>();
        level.add(Map.entry("", json == null ? "" : json));
        Map.Entry<String, List<?>> empty = null;
        while(!level.isEmpty()) {
            List<Map.Entry<String, Object>> next = new java.util.ArrayList<>();
            for(Map.Entry<String, Object> entry : level) {
                if(entry.getValue() instanceof List<?> list) {
                    if(list.stream().anyMatch(item -> item instanceof Map<?, ?>)) {
                        return Map.entry(entry.getKey(), list);
                    }
                    if(list.isEmpty() && empty == null) {
                        empty = Map.entry(entry.getKey(), list);
                    }
                }
                else if(entry.getValue() instanceof Map<?, ?> map) {
                    for(Map.Entry<?, ?> child : map.entrySet()) {
                        if(child.getValue() != null) {
                            String path = entry.getKey().isEmpty() ? String.valueOf(child.getKey()) : entry.getKey() + "." + child.getKey();
                            next.add(Map.entry(path, child.getValue()));
                        }
                    }
                }
            }
            if(empty != null) {
                return empty;
            }
            level = next;
        }
        return null;
    }

    /** The objects of the list, each named by the value at itemName inside it; "(item n)" when it has none, " (2)" for repeats. */
    static List<RepositoryConnector.Item> name(List<?> list, String listPath, String itemName) {
        List<RepositoryConnector.Item> items = new java.util.ArrayList<>();
        Map<String, Integer> seen = new java.util.HashMap<>();
        for(int i = 0; i < list.size(); i++) {
            Object value = list.get(i);
            if(!(value instanceof Map<?, ?>)) {
                continue;
            }
            List<Object> found = RepositoryConnector.inItemValues(value, listPath, itemName);
            Object first = found.isEmpty() ? null : found.get(0);
            String label = first == null || first instanceof Map || first instanceof List ? "" : String.valueOf(first).strip();
            if(label.isEmpty()) {
                label = "(item " + (i + 1) + ")";
            }
            int count = seen.merge(label, 1, Integer::sum);
            items.add(new RepositoryConnector.Item(count == 1 ? label : label + " (" + count + ")", value));
        }
        return items;
    }

    /** One item, indented, for the details under the list. */
    public static String details(RepositoryConnector.Item item) {
        StringBuilder out = new StringBuilder();
        pretty(item.value(), 0, out);
        return out.toString();
    }

    private static String prettyOrRaw(String body) {
        try {
            StringBuilder out = new StringBuilder();
            pretty(Json.parse(body), 0, out);
            return out.toString();
        }
        catch(RuntimeException ex) {
            return body;
        }
    }

    /** A status line, then the body: JSON is indented, anything else is shown as it came. */
    public static String format(RepositoryConnector.Result result) {
        StringBuilder out = new StringBuilder();
        if(result.error() != null) {
            return "Error: " + result.error() + (result.uri() != null ? "\nURL: " + result.uri() : "");
        }
        out.append("HTTP ").append(result.status()).append(result.ok() ? " OK" : "").append("\n").append("URL: ").append(result.uri()).append("\n\n");
        String body = result.body() == null ? "" : result.body();
        if(body.isBlank()) {
            return out.append("(empty response)").toString();
        }
        try {
            Object json = Json.parse(body);
            if(json instanceof List<?> list) {
                out.append(list.size()).append(list.size() == 1 ? " result" : " results").append("\n\n");
            }
            pretty(json, 0, out);
        }
        catch(RuntimeException ex) {
            out.append(body);
        }
        return out.toString();
    }

    /** The answer split into items by the entry's differentiator, or null (not JSON, no list, or no differentiator). */
    public static RepositoryConnector.Items items(RepositoryConnector.Result result, RepositoryConnector.Rule rule) {
        if(!result.ok() || rule.differentiator() == null || result.body() == null || result.body().isBlank()) {
            return null;
        }
        try {
            return RepositoryConnector.split(Json.parse(result.body()), rule.differentiator());
        }
        catch(RuntimeException ex) {
            return null;
        }
    }

    /** The status line, then only the chosen item, indented. */
    public static String format(RepositoryConnector.Result result, RepositoryConnector.Items items, RepositoryConnector.Item item) {
        StringBuilder out = new StringBuilder();
        out.append("HTTP ").append(result.status()).append(result.ok() ? " OK" : "").append("\n").append("URL: ").append(result.uri()).append("\n\n")
           .append(items.items().size()).append(" results; showing ").append(item.label())
           .append(" (").append(items.items().indexOf(item) + 1).append(" of ").append(items.items().size()).append(")\n\n");
        pretty(item.value(), 0, out);
        return out.toString();
    }

    static void pretty(Object value, int depth, StringBuilder out) {
        String indent = "  ".repeat(depth + 1);
        String closing = "  ".repeat(depth);
        if(value instanceof Map<?, ?> map) {
            if(map.isEmpty()) {
                out.append("{}");
                return;
            }
            out.append("{\n");
            int i = 0;
            for(Map.Entry<?, ?> entry : map.entrySet()) {
                out.append(indent);
                quote(String.valueOf(entry.getKey()), out);
                out.append(": ");
                pretty(entry.getValue(), depth + 1, out);
                out.append(++i < map.size() ? ",\n" : "\n");
            }
            out.append(closing).append("}");
        }
        else if(value instanceof List<?> list) {
            if(list.isEmpty()) {
                out.append("[]");
                return;
            }
            out.append("[\n");
            for(int i = 0; i < list.size(); i++) {
                out.append(indent);
                pretty(list.get(i), depth + 1, out);
                out.append(i + 1 < list.size() ? ",\n" : "\n");
            }
            out.append(closing).append("]");
        }
        else if(value instanceof String text) {
            quote(text, out);
        }
        else if(value instanceof BigDecimal number) {
            out.append(number.toPlainString());
        }
        else {
            out.append(value); // true, false, null
        }
    }

    private static void quote(String text, StringBuilder out) {
        out.append('"');
        for(char c : text.toCharArray()) {
            switch(c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if(c < 0x20) {
                        out.append(String.format("\\u%04x", (int)c));
                    }
                    else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }
}
