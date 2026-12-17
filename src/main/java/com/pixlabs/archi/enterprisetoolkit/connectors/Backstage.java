package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IApplicationComponent;
import com.archimatetool.model.IApplicationInterface;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IProperty;

/**
 * Reads the Backstage software catalog: the repository connector's source is the Backstage
 * (config/connectors/repository-connector.json; sourceConfig "catalogPath" is its catalog
 * API, "refProperty" the element property holding an entity reference). Read only: only GET
 * calls are made.
 * <ul>
 * <li>{@link #search}: GET {catalog}entities/by-query, Components and APIs.</li>
 * <li>{@link #byRef}: GET {catalog}entities/by-name/{kind}/{namespace}/{name}.</li>
 * <li>{@link #find}: the entity of an application component or interface, by its
 * reference property, else by name.</li>
 * </ul>
 */
public final class Backstage {

    /**
     * The catalog API's path after the source, the source (the web site), the reference
     * property, and the status an imported API gets from its lifecycle (keys: see {@link #lifecycleKey}).
     */
    public record Config(String catalogPath, String webUrl, String refProperty, Map<String, String> lifecycleStatus) {

        public Config(String catalogPath, String webUrl, String refProperty) {
            this(catalogPath, webUrl, refProperty, Map.of());
        }

        /** The status for an API's lifecycle, or null when the lifecycle has none. */
        public String statusOf(String lifecycle) {
            return lifecycle == null || lifecycleStatus == null ? null : lifecycleStatus.get(lifecycleKey(lifecycle));
        }
    }

    /** A lifecycle as lifecycleStatus keys it: lower case, - and _ as spaces, spaces collapsed. */
    public static String lifecycleKey(String lifecycle) {
        return lifecycle.replaceAll("[-_]", " ").strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /** A Backstage entity reference, e.g. component:default/crm. */
    public record Ref(String kind, String namespace, String name) {

        /** Parses "kind:namespace/name", "kind:name", "namespace/name" or "name"; kind and namespace default. */
        public static Ref parse(String text, String defaultKind) {
            String rest = text.strip();
            String kind = defaultKind;
            int colon = rest.indexOf(':');
            if(colon > 0 && !rest.substring(0, colon).contains("/")) {
                kind = rest.substring(0, colon);
                rest = rest.substring(colon + 1);
            }
            String namespace = "default";
            int slash = rest.indexOf('/');
            if(slash > 0) {
                namespace = rest.substring(0, slash);
                rest = rest.substring(slash + 1);
            }
            return new Ref(kind.toLowerCase(Locale.ROOT), namespace.toLowerCase(Locale.ROOT), rest.toLowerCase(Locale.ROOT));
        }

        @Override
        public String toString() {
            return kind + ":" + namespace + "/" + name;
        }
    }

    /**
     * A Component or API of the catalog: what the import uses of it. providedBy: the
     * components an API's apiProvidedBy relations name. ownerRef, tribeRef: the groups of its
     * ownedBy and hasTribe relations (null without). owner, tribe: their names (see
     * {@link BackstageRun#complete}; owner falls back on spec.owner). groupName: a group's
     * display name (spec.profile.displayName, else title, else name).
     */
    public record Entity(Ref ref, String kind, String name, String title, String description, String type, String lifecycle,
            String owner, String system, List<Ref> providesApis, List<Ref> consumesApis, List<Ref> dependsOn, Object definition,
            List<String> tags, List<Ref> providedBy, Ref ownerRef, Ref tribeRef, String tribe, String groupName) {

        public Entity(Ref ref, String kind, String name, String title, String description, String type, String lifecycle,
                String owner, String system, List<Ref> providesApis, List<Ref> consumesApis, List<Ref> dependsOn, Object definition,
                List<String> tags) {
            this(ref, kind, name, title, description, type, lifecycle, owner, system, providesApis, consumesApis, dependsOn, definition,
                    tags, List.of(), null, null, null, null);
        }

        /** The same entity with the names of its owner and tribe. */
        public Entity withGroups(String ownerName, String tribeName) {
            return new Entity(ref, kind, name, title, description, type, lifecycle, ownerName == null ? owner : ownerName, system,
                    providesApis, consumesApis, dependsOn, definition, tags, providedBy, ownerRef, tribeRef,
                    tribeName == null ? tribe : tribeName, groupName);
        }

        /** The name shown and given to the element: the title, else the name. */
        public String displayName() {
            return title != null && !title.isBlank() ? title.strip() : name;
        }

        public boolean isComponent() {
            return "component".equals(ref.kind());
        }

        public boolean isApi() {
            return "api".equals(ref.kind());
        }

        /** The Components and APIs it links to. */
        public List<Ref> linked() {
            Set<Ref> all = new LinkedHashSet<>();
            all.addAll(providesApis);
            all.addAll(consumesApis);
            all.addAll(providedBy);
            all.addAll(dependsOn.stream().filter(r -> r.kind().equals("component")).toList());
            return List.copyOf(all);
        }

        /** Reads an entity of the catalog's JSON (null if it is not an object with a name). */
        public static Entity from(Object json) {
            if(!(json instanceof Map<?, ?> entity) || !(entity.get("metadata") instanceof Map<?, ?> metadata)
                    || !(metadata.get("name") instanceof String name)) {
                return null;
            }
            Map<?, ?> spec = entity.get("spec") instanceof Map<?, ?> s ? s : Map.of();
            String kind = text(entity.get("kind"));
            kind = kind == null ? "component" : kind;
            String namespace = text(metadata.get("namespace"));
            Ref ref = new Ref(kind.toLowerCase(Locale.ROOT), namespace == null ? "default" : namespace.toLowerCase(Locale.ROOT),
                    name.toLowerCase(Locale.ROOT));
            String ns = ref.namespace();
            List<Ref> provides = refs(spec.get("providesApis"), "api", ns);
            List<Ref> consumes = refs(spec.get("consumesApis"), "api", ns);
            List<Ref> depends = refs(spec.get("dependsOn"), "component", ns);
            String system = text(spec.get("system"));
            List<Ref> providedBy = new ArrayList<>();
            Ref ownerRef = null;
            Ref tribeRef = null;
            // the relations the catalog worked out, when the spec doesn't say it
            if(entity.get("relations") instanceof List<?> relations) {
                for(Object each : relations) {
                    if(each instanceof Map<?, ?> relation && text(relation.get("type")) instanceof String type
                            && text(relation.get("targetRef")) instanceof String target) {
                        Ref to = Ref.parse(target, "component");
                        switch(type) {
                            case "apiProvidedBy" -> add(providedBy, Ref.parse(target, "component"));
                            case "ownedBy" -> ownerRef = ownerRef == null ? Ref.parse(target, "group") : ownerRef;
                            case "hasTribe" -> tribeRef = tribeRef == null ? Ref.parse(target, "group") : tribeRef;
                            case "providesApi" -> add(provides, to);
                            case "consumesApi" -> add(consumes, to);
                            case "dependsOn" -> add(depends, to);
                            case "partOf" -> {
                                if(system == null && to.kind().equals("system")) {
                                    system = to.name();
                                }
                            }
                            default -> {
                            }
                        }
                    }
                }
            }
            List<String> tags = new ArrayList<>();
            if(metadata.get("tags") instanceof List<?> list) {
                for(Object tag : list) {
                    if(text(tag) instanceof String t) {
                        tags.add(t);
                    }
                }
            }
            String groupName = spec.get("profile") instanceof Map<?, ?> profile ? text(profile.get("displayName")) : null;
            if(groupName == null || groupName.isBlank()) {
                String title = text(metadata.get("title"));
                groupName = title != null && !title.isBlank() ? title.strip() : name;
            }
            String owner = shortName(text(spec.get("owner")));
            return new Entity(ref, kind, name, text(metadata.get("title")), text(metadata.get("description")), text(spec.get("type")),
                    text(spec.get("lifecycle")), ownerRef != null ? ownerRef.name() : owner, shortName(system), provides, consumes, depends,
                    spec.get("definition"), List.copyOf(tags), List.copyOf(providedBy), ownerRef, tribeRef,
                    tribeRef == null ? null : tribeRef.name(), groupName);
        }

        private static void add(List<Ref> refs, Ref ref) {
            if(!refs.contains(ref)) {
                refs.add(ref);
            }
        }

        private static List<Ref> refs(Object value, String kind, String namespace) {
            List<Ref> refs = new ArrayList<>();
            List<?> list = value instanceof List<?> l ? l : value == null ? List.of() : List.of(value);
            for(Object each : list) {
                if(text(each) instanceof String t && !t.isBlank()) {
                    Ref ref = Ref.parse(t, kind);
                    add(refs, t.contains("/") ? ref : new Ref(ref.kind(), namespace, ref.name()));
                }
            }
            return refs;
        }
    }

    /** One page of search results. */
    public record Page(List<Entity> entities, int total, String nextCursor, int status, String error) {
    }

    /** What the window searches for. kind: "component", "api" or null (both). Empty texts are ignored. */
    public record Query(String kind, String text, String system, String owner) {
    }

    /** Page size of a search. */
    static final int LIMIT = 100;

    private final RepositoryConnector connector;
    private final Config config;

    public Backstage(RepositoryConnector connector, Config config) {
        this.connector = connector;
        this.config = config;
    }

    /** The catalog settings of the connector (sourceConfig), or null without a connector. */
    public static Config loadConfig() throws Exception {
        try(InputStream in = Backstage.class.getResourceAsStream(RepositoryConnector.CONFIG)) {
            if(in == null) {
                return null;
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
            NodeList nodes = root.getElementsByTagName("catalog");
            Element catalog = nodes.getLength() == 0 ? null : (Element)nodes.item(0);
            String source = root.getAttribute("source");
            Map<String, String> lifecycleStatus = new java.util.LinkedHashMap<>();
            if(catalog != null) {
                NodeList statuses = catalog.getElementsByTagName("status");
                for(int i = 0; i < statuses.getLength(); i++) {
                    Element status = (Element)statuses.item(i);
                    lifecycleStatus.put(lifecycleKey(status.getAttribute("lifecycle")), status.getAttribute("value"));
                }
            }
            return new Config(catalog == null ? "api/catalog/" : catalog.getAttribute("catalogPath"),
                    source.isEmpty() || source.endsWith("/") ? source : source + "/",
                    catalog == null ? "catalogRef" : catalog.getAttribute("refProperty"),
                    Map.copyOf(lifecycleStatus));
        }
    }

    public Config config() {
        return config;
    }

    /** The catalog API's address, e.g. http://127.0.0.1:8000/api/catalog/. */
    public String catalog() {
        String source = connector.source();
        return (source.endsWith("/") ? source : source + "/") + config.catalogPath();
    }

    /** The Components and APIs matching the query, by name; cursor: the previous page's nextCursor, or null. */
    public Page search(Query query, String cursor) {
        StringBuilder url = new StringBuilder(catalog()).append("entities/by-query?limit=").append(LIMIT);
        if(cursor != null) {
            url.append("&cursor=").append(RepositoryConnector.encode(cursor));
        }
        else {
            List<String> kinds = query.kind() == null ? List.of("component", "api") : List.of(query.kind());
            for(String kind : kinds) {
                // filters are ANDed within one filter, ORed between filters
                StringBuilder filter = new StringBuilder("kind=").append(kind);
                if(!blank(query.system())) {
                    filter.append(",spec.system=").append(query.system().strip());
                }
                if(!blank(query.owner())) {
                    filter.append(",spec.owner=").append(query.owner().strip());
                }
                url.append("&filter=").append(RepositoryConnector.encode(filter.toString()));
            }
            url.append("&orderField=").append(RepositoryConnector.encode("metadata.name,asc"));
            if(!blank(query.text())) {
                url.append("&fullTextFilterTerm=").append(RepositoryConnector.encode(query.text().strip()))
                   .append("&fullTextFilterFields=").append(RepositoryConnector.encode("metadata.name,metadata.title"));
            }
        }
        RepositoryConnector.Result result = get(url.toString());
        if(!result.ok()) {
            return new Page(List.of(), 0, null, result.status(), problem(result));
        }
        Object json;
        try {
            json = Json.parse(result.body());
        }
        catch(RuntimeException ex) {
            return new Page(List.of(), 0, null, result.status(), "the catalog's answer is not JSON (" + url + ")");
        }
        List<Entity> entities = new ArrayList<>();
        Object items = json instanceof Map<?, ?> map ? map.get("items") : json;
        if(items instanceof List<?> list) {
            for(Object each : list) {
                Entity entity = Entity.from(each);
                if(entity != null) {
                    entities.add(entity);
                }
            }
        }
        int total = entities.size();
        String next = null;
        if(json instanceof Map<?, ?> map) {
            if(map.get("totalItems") instanceof Number n) {
                total = n.intValue();
            }
            if(map.get("pageInfo") instanceof Map<?, ?> pageInfo && text(pageInfo.get("nextCursor")) instanceof String c && !c.isBlank()) {
                next = c;
            }
        }
        return new Page(List.copyOf(entities), total, next, result.status(), null);
    }

    /** The entity with this reference, or null when the catalog has none (an error is thrown for other failures). */
    public Entity byRef(Ref ref) throws java.io.IOException {
        String url = catalog() + "entities/by-name/" + RepositoryConnector.encode(ref.kind()) + "/" + RepositoryConnector.encode(ref.namespace())
                + "/" + RepositoryConnector.encode(ref.name());
        RepositoryConnector.Result result = get(url);
        if(result.status() == 404) {
            return null;
        }
        if(!result.ok()) {
            throw new java.io.IOException(problem(result));
        }
        try {
            return Entity.from(Json.parse(result.body()));
        }
        catch(RuntimeException ex) {
            throw new java.io.IOException("the catalog's answer is not JSON (" + url + ")");
        }
    }

    /**
     * The entity of an application component (a Component) or interface (an API): by its
     * reference property, else by name (the entity's name or title, case ignored). Null
     * when none is found.
     */
    public Entity find(IArchimateElement element) throws java.io.IOException {
        String kind = kindOf(element);
        if(kind == null) {
            return null;
        }
        String ref = property(element, config.refProperty());
        if(ref != null && !ref.isBlank()) {
            Entity entity = byRef(Ref.parse(ref, kind));
            if(entity != null) {
                return entity;
            }
        }
        String name = element.getName() == null ? "" : element.getName().strip();
        if(name.isEmpty()) {
            return null;
        }
        // the name as a Backstage name (crm-api), then the title
        String asName = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "-").replaceAll("^-+|-+$", "");
        for(String field : List.of("metadata.name=" + asName, "metadata.title=" + name)) {
            if(field.endsWith("=")) {
                continue;
            }
            String url = catalog() + "entities/by-query?limit=5&filter=" + RepositoryConnector.encode("kind=" + kind + "," + field);
            RepositoryConnector.Result result = get(url);
            if(!result.ok()) {
                throw new java.io.IOException(problem(result));
            }
            Object json;
            try {
                json = Json.parse(result.body());
            }
            catch(RuntimeException ex) {
                throw new java.io.IOException("the catalog's answer is not JSON (" + url + ")");
            }
            Object items = json instanceof Map<?, ?> map ? map.get("items") : json;
            if(items instanceof List<?> list) {
                for(Object each : list) {
                    Entity entity = Entity.from(each);
                    if(entity != null && (entity.name().equalsIgnoreCase(asName) || name.equalsIgnoreCase(entity.displayName()))) {
                        return entity;
                    }
                }
            }
        }
        return null;
    }

    /** The entity's page in Backstage's web site (at the source). */
    public String webPage(Ref ref) {
        if(config.webUrl() == null || config.webUrl().isBlank()) {
            return null;
        }
        return config.webUrl() + "catalog/" + RepositoryConnector.encode(ref.namespace()) + "/" + RepositoryConnector.encode(ref.kind()) + "/"
                + RepositoryConnector.encode(ref.name());
    }

    /** "component" for an application component, "api" for an application interface, else null. */
    public static String kindOf(IArchimateElement element) {
        return element instanceof IApplicationComponent ? "component" : element instanceof IApplicationInterface ? "api" : null;
    }

    /** A GET call to any address of the Backstage (with the connector's headers and sign-in). */
    public RepositoryConnector.Result fetch(String url) {
        return get(url);
    }

    /** The entities of a catalog answer: a list, an object with "items", or one entity. */
    public static List<Entity> entities(Object json) {
        List<Entity> entities = new ArrayList<>();
        Object items = json instanceof Map<?, ?> map && map.containsKey("items") ? map.get("items") : json;
        for(Object each : items instanceof List<?> list ? list : List.of(items == null ? List.of() : items)) {
            Entity entity = Entity.from(each);
            if(entity != null) {
                entities.add(entity);
            }
        }
        return entities;
    }

    private RepositoryConnector.Result get(String url) {
        return connector.call(new RepositoryConnector.Request(null, null, URI.create(url)));
    }

    static String problem(RepositoryConnector.Result result) {
        if(result.error() != null) {
            return result.error() + " (" + result.uri() + ")";
        }
        String body = result.body() == null ? "" : result.body().strip();
        return "the catalog answered HTTP " + result.status() + " for " + result.uri()
                + (body.isEmpty() ? "" : ":\n" + (body.length() > 400 ? body.substring(0, 400) + "..." : body));
    }

    static String property(IArchimateElement element, String key) {
        for(IProperty property : element.getProperties()) {
            if(key.equals(property.getKey())) {
                return property.getValue();
            }
        }
        return null;
    }

    /** group:default/team -> team */
    static String shortName(String ref) {
        if(ref == null || ref.isBlank()) {
            return null;
        }
        String rest = ref.strip();
        rest = rest.substring(rest.indexOf(':') + 1);
        return rest.substring(rest.lastIndexOf('/') + 1);
    }

    private static String text(Object value) {
        return value instanceof String s ? s : value instanceof Number || value instanceof Boolean ? String.valueOf(value) : null;
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }
}
