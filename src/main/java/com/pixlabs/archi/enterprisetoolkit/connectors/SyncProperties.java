package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * What Sync writes onto an element: for each property of the entry marked "sync": true,
 * the value at its path in the repository's answer, as a property named after the
 * attribute. Kept apart from the handler so it can be tested without Archi.
 * <p>
 * When the answer holds a list of items, the values are read from one item: the only
 * one, the one named like the element, or the one the user picks.
 */
public final class SyncProperties {

    /** The answer of one call, read: its JSON and, when it holds a list, its items. */
    public record Answer(RepositoryConnector.Result result, Object json, RepositoryConnector.Items items) {

        /** True when the values can't be read without the user choosing an item. */
        public boolean needsChoice(String elementName) {
            return items != null && items.items().size() > 1 && byName(items, elementName) == null;
        }
    }

    /** One property to write (or already up to date) on an element. */
    public record Change(IArchimateElement element, String property, String before, String after) {

        public boolean changes() {
            return !Objects.equals(before, after);
        }
    }

    private SyncProperties() {
    }

    /** Whether the entry writes anything onto elements. */
    public static boolean syncs(RepositoryConnector.Rule rule) {
        return rule != null && !rule.synced().isEmpty();
    }

    /** The answer read as JSON and split into items (by the differentiator, else named by itemName); null when it is not usable. */
    public static Answer read(RepositoryConnector.Result result, RepositoryConnector.Rule rule) {
        if(!result.ok() || result.body() == null || result.body().isBlank()) {
            return null;
        }
        Object json;
        try {
            json = Json.parse(result.body());
        }
        catch(RuntimeException ex) {
            return null;
        }
        RepositoryConnector.Items items = rule != null && rule.differentiator() != null ? RepositoryConnector.split(json, rule.differentiator()) : null;
        if(items == null) {
            Map.Entry<String, List<?>> list = RepositorySearch.listIn(json);
            if(list != null) {
                items = new RepositoryConnector.Items(list.getKey(),
                        RepositorySearch.name(list.getValue(), list.getKey(), rule == null ? RepositoryConnector.Rule.DEFAULT_ITEM_NAME : rule.itemName()));
            }
        }
        return new Answer(result, json, items);
    }

    /** The item named like the element (ignoring case and spaces at the ends), when exactly one is; else null (none, or several with that name). */
    public static RepositoryConnector.Item byName(RepositoryConnector.Items items, String name) {
        if(name == null) {
            return null;
        }
        String key = name.strip().toLowerCase(Locale.ROOT);
        RepositoryConnector.Item found = null;
        for(RepositoryConnector.Item item : items.items()) {
            // repeated names are labelled "crm (2)": they count as the same name
            String label = item.label().strip().toLowerCase(Locale.ROOT);
            if(label.equals(key) || (label.startsWith(key + " (") && label.substring(key.length()).matches(" \\(\\d+\\)"))) {
                if(found != null) {
                    return null;
                }
                found = item;
            }
        }
        return found;
    }

    /**
     * The item to read the values from: the only one, the one named like the element, or
     * chosen (null when the user chose none, or the list is empty). Null items: no list, the
     * whole answer is used.
     */
    public static RepositoryConnector.Item itemFor(Answer answer, IArchimateElement element, RepositoryConnector.Item chosen) {
        if(answer.items() == null || answer.items().items().isEmpty()) {
            return null;
        }
        if(answer.items().items().size() == 1) {
            return answer.items().items().get(0);
        }
        RepositoryConnector.Item named = byName(answer.items(), element.getName());
        return named != null ? named : chosen;
    }

    /**
     * The synced values found in the answer (read from the item when there is one), by
     * property name, in the entry's order. A property whose path finds nothing is listed in
     * missing instead.
     */
    public static Map<String, String> values(RepositoryConnector.Rule rule, Answer answer, RepositoryConnector.Item item, List<String> missing) {
        Map<String, String> values = new LinkedHashMap<>();
        for(String attribute : rule.synced()) {
            String path = rule.paths().get(attribute);
            if(path == null) {
                continue;
            }
            // no list: the path as written, or without its first name (items.spec.owner -> spec.owner)
            List<Object> found = item != null ? answer.items().values(answer.json(), item, path)
                    : RepositoryConnector.inItemValues(answer.json(), "", path);
            List<Object> kept = rule.kept(attribute, found);
            if(found.isEmpty()) {
                missing.add(attribute + " (" + path + ")");
            }
            else if(kept.isEmpty()) {
                missing.add(attribute + " (" + path + ": found " + text(found) + ", but \"" + rule.matches().get(attribute) + "\" matches none of it)");
            }
            else {
                values.put(attribute, text(kept));
            }
        }
        return values;
    }

    /** Several values are joined with ", "; objects and lists are written as JSON on one line. */
    static String text(List<Object> found) {
        List<String> parts = new ArrayList<>();
        for(Object value : found) {
            parts.add(value instanceof String s ? s : value instanceof BigDecimal n ? n.toPlainString() : compact(value));
        }
        return String.join(", ", parts);
    }

    private static String compact(Object value) {
        StringBuilder out = new StringBuilder();
        RepositorySearch.pretty(value, 0, out);
        return out.toString().replaceAll("\\n\\s*", " ").replace("[ ", "[").replace("{ ", "{").replace(" ]", "]").replace(" }", "}");
    }

    /** What writing the values would do on the element, property by property. */
    public static List<Change> changes(IArchimateElement element, Map<String, String> values) {
        List<Change> changes = new ArrayList<>();
        values.forEach((name, value) -> {
            String before = null;
            for(IProperty property : element.getProperties()) {
                if(name.equals(property.getKey())) {
                    before = property.getValue();
                    break;
                }
            }
            changes.add(new Change(element, name, before, value));
        });
        return changes;
    }

    /** The edits that write the changes: the first property with the name gets the value, or a new one is added. */
    public static List<EditsCommand.Edit> edits(List<Change> changes) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        for(Change change : changes) {
            if(!change.changes()) {
                continue;
            }
            IArchimateElement element = change.element();
            IProperty existing = element.getProperties().stream().filter(p -> change.property().equals(p.getKey())).findFirst().orElse(null);
            if(existing != null) {
                String old = existing.getValue();
                edits.add(new EditsCommand.Edit(() -> existing.setValue(change.after()), () -> existing.setValue(old)));
            }
            else {
                IProperty property = IArchimateFactory.eINSTANCE.createProperty(change.property(), change.after());
                edits.add(new EditsCommand.Edit(() -> element.getProperties().add(property), () -> element.getProperties().remove(property)));
            }
        }
        return edits;
    }
}
