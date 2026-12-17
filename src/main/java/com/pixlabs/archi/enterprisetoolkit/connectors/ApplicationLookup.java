package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.io.InputStream;
import java.util.List;
import java.util.Locale;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;

import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Entity;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Ref;

/**
 * Looks an application up in Backstage (Find my application > Look up in Backstage), with
 * config/connectors/application-lookup.json, built into application-lookup.xml:
 * <ul>
 * <li>"path": the address to call after the repository connector's source (the Backstage), with
 * placeholders: {kind}, {componentType}, {name} (the application as a Backstage name: lower
 * case, other characters than letters, digits, '.', '_' and '-' as '-'), {shortName} (its short
 * name as a Backstage name, else {name}), {id} (its id as written), {title} (the name as
 * written) and {namespace}. Each value is URL-encoded. A filter left without a value
 * ("spec.type=" when componentType is empty) is dropped.</li>
 * <li>"kind": the entity kind, "component" by default;</li>
 * <li>"componentType": the Component's spec.type, e.g. "service" (empty: any type).</li>
 * </ul>
 * An application with a Backstage reference (the CSV's backstage column, e.g.
 * component:default/crm) is read by that reference instead (by-name).
 */
public final class ApplicationLookup {

    static final String CONFIG = "/application-lookup.xml";
    static final String DEFAULT_PATH = "api/catalog/entities/by-query?filter=kind={kind},spec.type={componentType},metadata.name={name}";

    /** The application looked up: its name, short name, id ("" when it has none) and Backstage reference (or null). */
    public record Target(String name, String shortName, String id, String reference) {
    }

    /** The lookup's settings. */
    public record Config(String path, String kind, String componentType) {
    }

    /** What Backstage answered: the address called, the HTTP status, the body, the entities read from it, or the error. */
    public record Answer(String url, int status, String body, List<Entity> entities, String error) {

        boolean ok() {
            return error == null;
        }
    }

    private ApplicationLookup() {
    }

    /** The settings built into the plugin, or the defaults when there are none. */
    public static Config config() throws Exception {
        try(InputStream in = ApplicationLookup.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                return new Config(DEFAULT_PATH, "component", "");
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
            String path = root.getAttribute("path");
            String kind = root.getAttribute("kind");
            return new Config(path.isBlank() ? DEFAULT_PATH : path, kind.isBlank() ? "component" : kind, root.getAttribute("componentType"));
        }
    }

    /** The application's name as a Backstage name: "Customer Portal" -> "customer-portal". */
    static String backstageName(String name) {
        return name.strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "-").replaceAll("^-+|-+$", "");
    }

    /** The address to call for the application: source + path, its placeholders filled (and encoded). */
    static String url(String source, Config config, Target target) {
        String name = target.name();
        String path = config.path().strip();
        String filled = fill(path, "kind", config.kind());
        filled = fill(filled, "componentType", config.componentType() == null ? "" : config.componentType().strip());
        filled = fill(filled, "shortName", backstageName(blank(target.shortName()) ? name : target.shortName()));
        filled = fill(filled, "id", blank(target.id()) ? "" : target.id().strip());
        filled = fill(filled, "name", backstageName(name));
        filled = fill(filled, "title", name.strip());
        filled = fill(filled, "namespace", "default");
        // a filter with no value ("spec.type=" with no componentType) is dropped
        filled = filled.replaceAll("(?<=[=,])[A-Za-z0-9_.]+=(?=,|&|$)", "").replaceAll(",,+", ",").replaceAll("=,", "=").replaceAll(",(?=&|$)", "");
        String base = source.endsWith("/") ? source : source + "/";
        return base + (filled.startsWith("/") ? filled.substring(1) : filled);
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }

    private static String fill(String text, String key, String value) {
        return text.replace("{" + key + "}", RepositoryConnector.encode(value));
    }

    /**
     * Calls Backstage for the application: by its reference when it has one (e.g.
     * component:default/crm), else at the configured path. Never throws: a failure is in the answer.
     */
    static Answer lookUp(Backstage backstage, RepositoryConnector connector, Config config, Target target) {
        String reference = target.reference();
        String url;
        if(reference != null && !reference.isBlank()) {
            Ref ref = Ref.parse(reference, config.kind());
            url = backstage.catalog() + "entities/by-name/" + RepositoryConnector.encode(ref.kind()) + "/" + RepositoryConnector.encode(ref.namespace())
                    + "/" + RepositoryConnector.encode(ref.name());
        }
        else {
            url = url(connector.source(), config, target);
        }
        RepositoryConnector.Result result;
        try {
            result = backstage.fetch(url);
        }
        catch(RuntimeException ex) {
            return new Answer(url, 0, null, List.of(), "the address can't be called: " + ex.getMessage());
        }
        String body = result.body() == null ? "" : result.body();
        if(result.error() != null) {
            return new Answer(url, result.status(), body, List.of(), result.error());
        }
        if(result.status() == 404) {
            return new Answer(url, 404, body, List.of(), null);
        }
        if(!result.ok()) {
            return new Answer(url, result.status(), body, List.of(), "Backstage answered HTTP " + result.status());
        }
        try {
            return new Answer(url, result.status(), body, List.copyOf(Backstage.entities(Json.parse(body))), null);
        }
        catch(RuntimeException ex) {
            return new Answer(url, result.status(), body, List.of(), "the answer is not JSON");
        }
    }
}
