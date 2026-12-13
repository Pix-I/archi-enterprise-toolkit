package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IProperty;

/**
 * API connector to the element repository, built from
 * config/connectors/repository-connector.json (turned into
 * /repository-connector.xml inside this bundle at build time).
 * <ul>
 * <li>{@code sourceConfig.source} is the base URL; every other {@code sourceConfig}
 * entry (Authorization, Accept, Content-Type, ...) is sent as a header.</li>
 * <li>Each {@code sync} entry says how to look up one element type: the request URL is
 * {@code source + sourceType + sourceFilter}, always in that order, where each
 * {@code %...%} in sourceFilter is replaced by a value of the element
 * (see {@link #fill(String, IArchimateElement)}).</li>
 * </ul>
 */
public final class RepositoryConnector {

    static final String CONFIG = "/repository-connector.xml";

    /**
     * How to look up one element type. paths: where each attribute ("properties" in the
     * JSON) is in the response, e.g. swagger -> items.metadata.spec.definition (see
     * {@link #values(Object, String)}). synced: the attributes Sync writes onto the element.
     * displayName: the entry's name in Search repository (null: built from type and filter).
     * itemName: where each result's name is in it, for Search repository ("metadata.name" by default).
     * matches: for some attributes, the regular expression that keeps only part of each value
     * (see {@link RepositoryConnector#keep}).
     */
    public record Rule(String elementType, String sourceType, String sourceFilter, Map<String, String> paths, String differentiator,
            String displayName, String itemName, Set<String> synced, Map<String, String> matches) {

        /** The default {@link #itemName()}. */
        public static final String DEFAULT_ITEM_NAME = "metadata.name";

        public Rule {
            paths = paths == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(paths));
            differentiator = differentiator == null || differentiator.isBlank() ? null : differentiator.strip();
            displayName = displayName == null || displayName.isBlank() ? null : displayName.strip();
            itemName = itemName == null || itemName.isBlank() ? DEFAULT_ITEM_NAME : itemName.strip();
            synced = synced == null ? Set.of() : java.util.Collections.unmodifiableSet(new LinkedHashSet<>(synced));
            matches = matches == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(matches));
        }

        public Rule(String elementType, String sourceType, String sourceFilter, Map<String, String> paths, String differentiator,
                String displayName, String itemName, Set<String> synced) {
            this(elementType, sourceType, sourceFilter, paths, differentiator, displayName, itemName, synced, null);
        }

        /** The values found for an attribute, with its "match" applied when it has one. */
        public List<Object> kept(String attribute, List<Object> found) {
            String match = matches.get(attribute);
            return match == null ? found : keep(found, match);
        }

        public Rule(String elementType, String sourceType, String sourceFilter, Map<String, String> paths, String differentiator,
                String displayName, String itemName) {
            this(elementType, sourceType, sourceFilter, paths, differentiator, displayName, itemName, null);
        }

        public Rule(String elementType, String sourceType, String sourceFilter, Map<String, String> paths, String differentiator) {
            this(elementType, sourceType, sourceFilter, paths, differentiator, null, null, null);
        }

        public Rule(String elementType, String sourceType, String sourceFilter, Map<String, String> paths) {
            this(elementType, sourceType, sourceFilter, paths, null);
        }

        public Rule(String elementType, String sourceType, String sourceFilter) {
            this(elementType, sourceType, sourceFilter, Map.of(), null);
        }
    }

    /** One item of a list answer: its label (the differentiator's value) and the item itself. */
    public record Item(String label, Object value) {
    }

    /**
     * A list answer split into its items. listPath is where the list is in the answer
     * ("" when the answer itself is the list), e.g. "items".
     */
    public record Items(String listPath, List<Item> items) {

        /**
         * Where a path is inside one item, read from within the item: items.metadata.spec.definition
         * -> metadata.spec.definition. See {@link RepositoryConnector#itemPath}.
         */
        public String inItem(Object item, String path) {
            return itemPath(item, listPath, path);
        }

        /**
         * The values at a path, read from within the given item: the path may be written from the
         * item (metadata.spec.definition) or from the answer (items.metadata.spec.definition).
         * A path that is outside the list is read from the whole answer.
         */
        public List<Object> values(Object answer, Item item, String path) {
            List<Object> found = inItemValues(item.value(), listPath, path);
            if(!found.isEmpty()) {
                return found;
            }
            // only a path that starts outside the list (e.g. "total" next to "items") reads the
            // whole answer: never another item's value
            String first = path.split("\\.", 2)[0];
            boolean outside = !listPath.isEmpty() && !first.equals(listPath.split("\\.", 2)[0])
                    && answer instanceof Map<?, ?> map && map.get(first) != null;
            return outside ? RepositoryConnector.values(answer, path) : List.of();
        }
    }

    /** One call to make for an element. */
    public record Request(IArchimateElement element, Rule rule, URI uri) {
    }

    /** What came back: an HTTP status and body, or an error (status -1). */
    public record Result(IArchimateElement element, URI uri, int status, String body, String error, boolean unreachable) {

        Result(IArchimateElement element, URI uri, int status, String body, String error) {
            this(element, uri, status, body, error, false);
        }

        public boolean ok() {
            return error == null && status >= 200 && status < 300;
        }
    }

    /** An element is missing a value that its sourceFilter needs. */
    public static class MissingValueException extends Exception {
        private static final long serialVersionUID = 1L;

        MissingValueException(String message) {
            super(message);
        }
    }


    private final String source;
    private final Map<String, String> headers;
    /** All the headers in sourceConfig, Authorization included even with Windows sign-in (for Curl). */
    private final Map<String, String> configuredHeaders;
    private final Map<String, List<Rule>> rules = new LinkedHashMap<>();
    private final HttpClient client;
    /** "authentication": "windows": calls sign in as the Windows user (see {@link WindowsSignIn}). */
    private final boolean windowsSignIn;

    /**
     * Builds a connector.
     *
     * @param source  the base URL, e.g. http://127.0.0.1:8000/
     * @param headers headers sent with every call, e.g. Authorization, Accept, Content-Type
     * @param rules   how to look up each element type
     */
    public RepositoryConnector(String source, Map<String, String> headers, List<Rule> rules) {
        this(source, headers, rules, false);
    }

    /**
     * Builds a connector; with windowsSignIn, calls sign in as the Windows user when the
     * server asks for it, and a configured Authorization header is not sent.
     */
    public RepositoryConnector(String source, Map<String, String> headers, List<Rule> rules, boolean windowsSignIn) {
        this.source = source;
        this.windowsSignIn = windowsSignIn;
        this.configuredHeaders = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(headers));
        Map<String, String> sent = new LinkedHashMap<>(headers);
        if(windowsSignIn) {
            sent.keySet().removeIf(name -> name.equalsIgnoreCase("Authorization"));
            WindowsSignIn.inUse();
        }
        this.headers = java.util.Collections.unmodifiableMap(sent);
        for(Rule rule : rules) {
            this.rules.computeIfAbsent(rule.elementType(), type -> new ArrayList<>()).add(rule);
        }
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /** Builds the connector from the configuration inside this bundle, or returns null if there is none. */
    public static RepositoryConnector load() throws Exception {
        try(InputStream in = RepositoryConnector.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                return null;
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();

            Map<String, String> headers = new LinkedHashMap<>();
            NodeList headerNodes = root.getElementsByTagName("header");
            for(int i = 0; i < headerNodes.getLength(); i++) {
                Element header = (Element)headerNodes.item(i);
                headers.put(header.getAttribute("name"), header.getAttribute("value"));
            }
            List<Rule> rules = new ArrayList<>();
            NodeList syncNodes = root.getElementsByTagName("sync");
            for(int i = 0; i < syncNodes.getLength(); i++) {
                Element sync = (Element)syncNodes.item(i);
                Map<String, String> paths = new LinkedHashMap<>();
                Set<String> synced = new LinkedHashSet<>();
                Map<String, String> matches = new LinkedHashMap<>();
                NodeList pathNodes = sync.getElementsByTagName("property");
                for(int j = 0; j < pathNodes.getLength(); j++) {
                    Element path = (Element)pathNodes.item(j);
                    paths.put(path.getAttribute("attribute"), path.getAttribute("path"));
                    if(Boolean.parseBoolean(path.getAttribute("sync"))) {
                        synced.add(path.getAttribute("attribute"));
                    }
                    if(path.hasAttribute("match")) {
                        matches.put(path.getAttribute("attribute"), path.getAttribute("match"));
                    }
                }
                rules.add(new Rule(sync.getAttribute("elementType"), sync.getAttribute("sourceType"), sync.getAttribute("sourceFilter"), paths,
                        sync.getAttribute("differentiator"), sync.getAttribute("displayName"), sync.getAttribute("itemName"), synced, matches));
            }
            return new RepositoryConnector(root.getAttribute("source"), headers, rules, "windows".equals(root.getAttribute("authentication")));
        }
    }

    public String source() {
        return source;
    }

    /** Whether calls sign in as the Windows user ("authentication": "windows"). */
    public boolean windowsSignIn() {
        return windowsSignIn;
    }

    /** All the headers in sourceConfig, in the order written, Authorization included even with Windows sign-in. */
    public Map<String, String> configuredHeaders() {
        return configuredHeaders;
    }

    /** The headers sent with every call (sourceConfig), in the order written. */
    public Map<String, String> headers() {
        return headers;
    }

    /** The element types this connector can look up, e.g. ApplicationComponent. */
    public List<String> elementTypes() {
        return List.copyOf(rules.keySet());
    }

    /** Every sync entry, in the order of the configuration. */
    public List<Rule> rules() {
        List<Rule> all = new ArrayList<>();
        rules.values().forEach(all::addAll);
        return all;
    }

    /** The {@code %...%} placeholders in an entry's sourceFilter, in order, each once (e.g. element.name). */
    public static List<String> placeholders(Rule rule) {
        List<String> names = new ArrayList<>();
        // the keys only: %element.name:/regex/% asks for element.name
        com.pixlabs.archi.enterprisetoolkit.Placeholders.fill(rule.sourceFilter(), '%', '%', name -> null, names, null);
        return new ArrayList<>(new java.util.LinkedHashSet<>(names));
    }

    /**
     * The call for an entry with typed-in values (Search repository): each {@code %name%} is
     * replaced by {@code values.get(name)}, URL-encoded.
     *
     * @throws MissingValueException if a value is missing or empty, or the URL is not valid
     */
    public Request requestFor(Rule rule, Map<String, String> values) throws MissingValueException {
        List<String> missing = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        String filter = com.pixlabs.archi.enterprisetoolkit.Placeholders.fill(rule.sourceFilter(), '%', '%',
                name -> values.get(name) == null || values.get(name).isBlank() ? null : values.get(name),
                value -> encode(value.strip()), missing, errors);
        if(!missing.isEmpty()) {
            throw new MissingValueException("no value for %" + missing.get(0) + "%");
        }
        if(!errors.isEmpty()) {
            throw new MissingValueException("%" + errors.get(0) + "%");
        }
        String url = source + rule.sourceType() + filter;
        try {
            return new Request(null, rule, URI.create(url));
        }
        catch(IllegalArgumentException ex) {
            throw new MissingValueException("not a valid URL: " + url);
        }
    }

    /** A call to any URL (Search repository's Debug entry), with the configured headers. */
    public Request requestFor(String url) throws MissingValueException {
        try {
            URI uri = URI.create(url);
            if(uri.getScheme() == null || uri.getHost() == null) {
                throw new IllegalArgumentException();
            }
            return new Request(null, null, uri);
        }
        catch(IllegalArgumentException ex) {
            throw new MissingValueException("not a valid URL: " + url);
        }
    }

    /** The first entry for the element's type that has a path for the attribute, or null. */
    public Rule ruleWith(IArchimateElement element, String attribute) {
        for(Rule rule : rules.getOrDefault(element.eClass().getName(), List.of())) {
            if(rule.paths().containsKey(attribute)) {
                return rule;
            }
        }
        return null;
    }

    /** The call for one entry and an element (its %...% filled from the element). */
    public Request requestFor(Rule rule, IArchimateElement element) throws MissingValueException {
        String url = source + rule.sourceType() + fill(rule.sourceFilter(), element);
        try {
            return new Request(element, rule, URI.create(url));
        }
        catch(IllegalArgumentException ex) {
            throw new MissingValueException("not a valid URL: " + url);
        }
    }

    /**
     * The values at a path in parsed JSON ({@link Json#parse}): names separated by dots.
     * Where a list is met, the rest of the path is looked up in every item, so
     * items.metadata.spec.definition gives one value per item. A name like type_apiProvided
     * keeps only the objects whose "type" is "apiProvided" (see {@link #filter}), so
     * metadata.relations.type_apiProvided.target reads the target of those relations only.
     * Missing names and null values give nothing.
     */
    public static List<Object> values(Object json, String path) {
        List<Object> current = new ArrayList<>();
        current.add(json);
        for(String name : path.split("\\.")) {
            List<Object> next = new ArrayList<>();
            for(Object value : current) {
                collect(value, name, next);
            }
            current = next;
        }
        List<Object> result = new ArrayList<>();
        for(Object value : current) {
            if(value instanceof List<?> list) {
                list.stream().filter(java.util.Objects::nonNull).forEach(result::add);
            }
            else {
                result.add(value);
            }
        }
        return result;
    }

    /**
     * Splits an answer into items: the first list of objects (the answer itself, or a list
     * inside it, looked for level by level) in which an object has the differentiator.
     * Each item is labelled with the differentiator's value; repeated labels get " (2)",
     * " (3)"..., and items without it are labelled "(item n)". Null when there is no such list.
     */
    public static Items split(Object answer, String differentiator) {
        if(differentiator == null || differentiator.isBlank()) {
            return null;
        }
        List<Map.Entry<String, Object>> level = new ArrayList<>();
        level.add(Map.entry("", answer == null ? "" : answer));
        while(!level.isEmpty()) {
            List<Map.Entry<String, Object>> next = new ArrayList<>();
            for(Map.Entry<String, Object> entry : level) {
                if(entry.getValue() instanceof List<?> list) {
                    if(list.stream().anyMatch(item -> item instanceof Map<?, ?> && !values(item, differentiator).isEmpty())) {
                        return new Items(entry.getKey(), label(list, differentiator));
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
            level = next;
        }
        return null;
    }

    private static List<Item> label(List<?> list, String differentiator) {
        List<Item> items = new ArrayList<>();
        Map<String, Integer> seen = new java.util.HashMap<>();
        int n = 0;
        for(Object value : list) {
            n++;
            List<Object> found = values(value, differentiator);
            String label = found.isEmpty() || found.get(0) instanceof Map || found.get(0) instanceof List
                    ? "(item " + n + ")" : String.valueOf(found.get(0)).strip();
            if(label.isEmpty()) {
                label = "(item " + n + ")";
            }
            int count = seen.merge(label, 1, Integer::sum);
            items.add(new Item(count == 1 ? label : label + " (" + count + ")", value));
        }
        return items;
    }

    /**
     * The ways a path can be read from within one item of the list at listPath ("" when the
     * answer itself is the list), most likely first: with the list's path or name taken off
     * (items.metadata.spec.definition -> metadata.spec.definition), then as written, then, for an
     * answer that is a list, without its first name (which then names the list).
     */
    static List<String> itemPaths(String listPath, String path) {
        java.util.LinkedHashSet<String> paths = new java.util.LinkedHashSet<>();
        if(!listPath.isEmpty() && path.startsWith(listPath + ".")) {
            paths.add(path.substring(listPath.length() + 1));
        }
        String listName = listPath.substring(listPath.lastIndexOf('.') + 1);
        if(!listName.isEmpty() && path.startsWith(listName + ".")) {
            paths.add(path.substring(listName.length() + 1));
        }
        paths.add(path);
        if(listPath.isEmpty() && path.contains(".")) {
            paths.add(path.substring(path.indexOf('.') + 1));
        }
        return List.copyOf(paths);
    }

    /** The values at a path read from within one item (see {@link #itemPaths}): the first way that finds something. */
    public static List<Object> inItemValues(Object item, String listPath, String path) {
        for(String inside : itemPaths(listPath, path)) {
            List<Object> found = values(item, inside);
            if(!found.isEmpty()) {
                return found;
            }
        }
        return List.of();
    }

    /**
     * The path as read from within the item, for messages: the first way whose first name the
     * item has, else the first way.
     */
    public static String itemPath(Object item, String listPath, String path) {
        List<String> paths = itemPaths(listPath, path);
        for(String inside : paths) {
            if(item instanceof Map<?, ?> map && map.get(inside.split("\\.", 2)[0]) != null) {
                return inside;
            }
        }
        return paths.get(0);
    }

    /**
     * The first list of objects in the answer (the answer itself, or the nearest one inside it),
     * as items labelled "(item n)"; null when there is none. Used when no differentiator is set.
     */
    public static Items firstList(Object answer) {
        List<Map.Entry<String, Object>> level = new ArrayList<>();
        level.add(Map.entry("", answer == null ? "" : answer));
        while(!level.isEmpty()) {
            List<Map.Entry<String, Object>> next = new ArrayList<>();
            for(Map.Entry<String, Object> entry : level) {
                if(entry.getValue() instanceof List<?> list) {
                    if(list.stream().anyMatch(item -> item instanceof Map<?, ?>)) {
                        List<Item> items = new ArrayList<>();
                        for(int i = 0; i < list.size(); i++) {
                            if(list.get(i) instanceof Map<?, ?>) {
                                items.add(new Item("(item " + (i + 1) + ")", list.get(i)));
                            }
                        }
                        return new Items(entry.getKey(), items);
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
            level = next;
        }
        return null;
    }

    /**
     * Why a path finds nothing, for error messages: the first name that is missing, and
     * what is there instead, e.g. "items[0].metadata has no "spec". It has: name, title".
     * Null when the path does find something.
     */
    public static String whereMissing(Object json, String path) {
        List<Map.Entry<String, Object>> current = new ArrayList<>();
        current.add(Map.entry("the answer", json == null ? "null" : json));
        String[] names = path.split("\\.");
        for(String name : names) {
            List<Map.Entry<String, Object>> next = new ArrayList<>();
            List<String> why = new ArrayList<>();
            for(Map.Entry<String, Object> entry : current) {
                step(entry.getKey(), entry.getValue(), name, next, why);
            }
            if(next.isEmpty()) {
                List<String> shown = why.size() > 3 ? why.subList(0, 3) : why;
                return String.join("; ", shown) + (why.size() > 3 ? "; and " + (why.size() - 3) + " more like these" : "") + ".";
            }
            current = next;
        }
        return null;
    }

    private static void step(String label, Object value, String name, List<Map.Entry<String, Object>> next, List<String> why) {
        if(value instanceof List<?> list) {
            if(list.isEmpty()) {
                why.add(label + " is an empty list");
            }
            for(int i = 0; i < list.size(); i++) {
                step(label.equals("the answer") ? "[" + i + "]" : label + "[" + i + "]", list.get(i), name, next, why);
            }
        }
        else if(value instanceof Map<?, ?> map) {
            String child = label.equals("the answer") ? name : label + "." + name;
            String[] filter = filter(map, name);
            if(map.get(name) != null) {
                next.add(Map.entry(child, map.get(name)));
            }
            else if(filter != null) {
                if(kept(map, filter)) {
                    next.add(Map.entry(label, map));
                }
                else {
                    Object actual = map.get(filter[0]);
                    why.add(label + "." + filter[0] + " is " + (plain(actual) != null ? "\"" + plain(actual) + "\"" : actual instanceof List ? "a list without it" : "not text")
                            + ", not \"" + filter[1] + "\"");
                }
            }
            else {
                List<String> keys = new ArrayList<>();
                map.keySet().forEach(k -> keys.add(String.valueOf(k)));
                why.add(label + " has no \"" + name + "\"" + (map.containsKey(name) ? " (it is null)" : "")
                        + (keys.isEmpty() ? " (it is empty)" : ". It has: " + String.join(", ", keys.size() > 15 ? keys.subList(0, 15) : keys)
                                + (keys.size() > 15 ? ", ..." : "")));
            }
        }
        else {
            why.add(label + " is " + (value instanceof String ? "text" : value instanceof Boolean ? "true/false" : "a number")
                    + ", not an object, so it has no \"" + name + "\"");
        }
    }

    private static void collect(Object value, String name, List<Object> into) {
        if(value instanceof List<?> list) {
            for(Object item : list) {
                collect(item, name, into);
            }
        }
        else if(value instanceof Map<?, ?> map) {
            if(map.get(name) != null) {
                into.add(map.get(name));
            }
            else {
                String[] filter = filter(map, name);
                if(filter != null && kept(map, filter)) {
                    into.add(map);
                }
            }
        }
    }

    /**
     * Keeps only part of each value: what the regular expression finds in it (the first place
     * it matches), or the part in its first brackets when it has some. Values it finds nothing
     * in are left out; objects and lists are left as they are.
     * E.g. "[^/]+$" turns "group:something/default/value" into "value".
     */
    public static List<Object> keep(List<Object> values, String regex) {
        Pattern pattern = Pattern.compile(regex);
        List<Object> kept = new ArrayList<>();
        for(Object value : values) {
            String text = plain(value);
            if(text == null) {
                kept.add(value);
                continue;
            }
            Matcher matcher = pattern.matcher(text);
            if(matcher.find()) {
                String part = matcher.groupCount() > 0 && matcher.group(1) != null ? matcher.group(1) : matcher.group();
                kept.add(part);
            }
        }
        return kept;
    }

    /**
     * A name like type_apiProvided, on an object that has no such name, is a filter: the object
     * is kept only when its "type" is "apiProvided". Returns the key and the value, or null when
     * the name is not a filter there. When the name has several "_", the first key the object
     * has is used (relation_type_x: "relation" if it has one, else "relation_type").
     */
    static String[] filter(Map<?, ?> map, String name) {
        if(map.get(name) != null) {
            return null;
        }
        for(int i = name.indexOf('_'); i >= 0; i = name.indexOf('_', i + 1)) {
            if(i > 0 && map.get(name.substring(0, i)) != null) {
                return new String[] { name.substring(0, i), name.substring(i + 1) };
            }
        }
        return null;
    }

    /** Whether the object passes the filter: its value is the one asked for (or, for a list, one of its values is). */
    static boolean kept(Map<?, ?> map, String[] filter) {
        Object value = map.get(filter[0]);
        if(value instanceof List<?> list) {
            return list.stream().anyMatch(each -> filter[1].equals(plain(each)));
        }
        return filter[1].equals(plain(value));
    }

    /** Text, a number or true/false as text; null for objects, lists and null. */
    private static String plain(Object value) {
        return value instanceof java.math.BigDecimal n ? n.toPlainString()
                : value instanceof String || value instanceof Boolean || value instanceof Number ? String.valueOf(value) : null;
    }

    public boolean supports(IArchimateElement element) {
        return rules.containsKey(element.eClass().getName());
    }

    /** The calls to make for an element: one per sync entry for its type. */
    public List<Request> requestsFor(IArchimateElement element) throws MissingValueException {
        List<Request> requests = new ArrayList<>();
        for(Rule rule : rules.getOrDefault(element.eClass().getName(), List.of())) {
            String url = source + rule.sourceType() + fill(rule.sourceFilter(), element);
            try {
                requests.add(new Request(element, rule, URI.create(url)));
            }
            catch(IllegalArgumentException ex) {
                throw new MissingValueException("not a valid URL: " + url);
            }
        }
        return requests;
    }

    /** Calls the back end for one element: one result per sync entry for its type. */
    public List<Result> fetch(IArchimateElement element) {
        List<Request> requests;
        try {
            requests = requestsFor(element);
        }
        catch(MissingValueException ex) {
            return List.of(new Result(element, null, -1, null, ex.getMessage()));
        }
        List<Result> results = new ArrayList<>();
        for(Request request : requests) {
            results.add(call(request));
        }
        return results;
    }

    /** Makes one GET call with the configured headers (signing in as the Windows user when set). */
    public Result call(Request request) {
        if(windowsSignIn) {
            Map<String, List<String>> sent = new LinkedHashMap<>();
            headers.forEach((name, value) -> sent.put(name, List.of(value)));
            WindowsSignIn.Answer answer = WindowsSignIn.send("GET", request.uri(), sent, null);
            if(answer.error() != null) {
                return new Result(request.element(), request.uri(), -1, null, answer.error(), answer.unreachable());
            }
            String why = WindowsSignIn.whyRefused(answer);
            return new Result(request.element(), request.uri(), answer.status(),
                    why == null ? answer.body() : why + (answer.body() == null || answer.body().isBlank() ? "" : "\n\n" + answer.body()), null);
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(request.uri()).timeout(Duration.ofSeconds(30)).GET();
        headers.forEach(builder::header);
        try {
            HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Result(request.element(), request.uri(), response.statusCode(), response.body(), null);
        }
        catch(java.net.ConnectException | java.net.http.HttpConnectTimeoutException ex) {
            return new Result(request.element(), request.uri(), -1, null,
                    "could not connect to " + request.uri().getScheme() + "://" + request.uri().getAuthority(), true);
        }
        catch(InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new Result(request.element(), request.uri(), -1, null, "cancelled");
        }
        catch(Exception ex) {
            String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            return new Result(request.element(), request.uri(), -1, null, message);
        }
    }

    /**
     * Replaces each {@code %name%} in a sourceFilter with the element's value,
     * URL-encoded:
     * <ul>
     * <li>{@code %element.name%}, {@code %element.id%}, {@code %element.documentation%},
     * {@code %element.type%}: the element's name, id, documentation or type (e.g. ApplicationComponent)</li>
     * <li>{@code %element.properties.Owner%}, {@code %element.Owner%} or {@code %Owner%}: the element's
     * property "Owner"</li>
     * </ul>
     *
     * @throws MissingValueException if the element has no (or an empty) value for a placeholder
     */
    public static String fill(String filter, IArchimateElement element) throws MissingValueException {
        java.util.List<String> unknown = new java.util.ArrayList<>();
        java.util.List<String> errors = new java.util.ArrayList<>();
        java.util.List<String> empty = new java.util.ArrayList<>();
        String filled = com.pixlabs.archi.enterprisetoolkit.Placeholders.fill(filter, '%', '%', name -> valueOf(name, element),
                value -> {
                    if(value.isBlank()) {
                        empty.add(value);
                    }
                    return encode(value.strip());
                }, unknown, errors);
        if(!errors.isEmpty()) {
            throw new MissingValueException("%" + errors.get(0) + "%");
        }
        if(!unknown.isEmpty()) {
            throw new MissingValueException("no value for %" + unknown.get(0) + "%");
        }
        if(!empty.isEmpty()) {
            throw new MissingValueException("no value for a placeholder of " + filter);
        }
        return filled;
    }

    private static String valueOf(String name, IArchimateElement element) {
        switch(name) {
            case "element.name":
                return element.getName();
            case "element.cleanName":
                return com.pixlabs.archi.enterprisetoolkit.Placeholders.cleanName(element.getName());
            case "element.id":
                return element.getId();
            case "element.documentation":
                return element.getDocumentation();
            case "element.type":
                return element.eClass().getName();
            default:
                String key = name.startsWith("element.properties.") ? name.substring("element.properties.".length())
                        : name.startsWith("element.") ? name.substring("element.".length()) : name;
                for(IProperty property : element.getProperties()) {
                    if(key.equals(property.getKey())) {
                        return property.getValue();
                    }
                }
                return null;
        }
    }

    /** URL-encodes a value, with spaces as %20 rather than +. */
    static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
