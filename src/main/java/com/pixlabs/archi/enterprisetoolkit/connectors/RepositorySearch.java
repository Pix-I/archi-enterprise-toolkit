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

    /** e.g. "application-component: kind=component,metadata.name=%element.name%" */
    public static String entryLabel(RepositoryConnector.Rule rule) {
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
