package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CancellationException;

import javax.xml.XMLConstants;

import org.eclipse.core.runtime.ILog;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.draw2d.geometry.Rectangle;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IApplicationInterface;
import com.archimatetool.model.IApplicationService;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IAssignmentRelationship;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.ViewGeometry;

/**
 * Imports the endpoints of an application interface's Swagger as application services.
 * <p>
 * The interface's "swagger" property (see config/connectors/swagger-import.json) says
 * where the Swagger is: an http(s) URL, a file path, or the name of a sample bundled
 * with the plugin (any *.json put in config/connectors/swagger). Each endpoint becomes an
 * application service named after its operation id (else its summary), with the HTTP
 * method and path as properties, assigned from the interface. The API's base URL is
 * written to the interface. Importing again updates names and adds new endpoints;
 * services whose endpoint has gone are kept and reported.
 * <p>
 * Run from a view, the services not yet on it are laid out in a grid below the
 * interface, coloured by HTTP method and labelled with the method and path.
 */
public final class SwaggerImport {

    static final String CONFIG = "/swagger-import.xml";
    static final String SAMPLES = "/swagger/";

    static final int SERVICE_WIDTH = 200;
    static final int SERVICE_HEIGHT = 60;
    static final int GAP = 20;
    static final int COLUMNS = 3;
    static final int DROP = 50; // space between the interface and the first row

    public record Config(String swaggerProperty, String baseUrlProperty, String methodProperty, String pathProperty,
            Map<String, String> colours, List<String> samples) {
    }

    /** What an import did (or will do, before the edits run). */
    public record Plan(IApplicationInterface api, Swagger swagger, List<EditsCommand.Edit> edits,
            int added, int updated, int unchanged, int placed, List<IApplicationService> gone) {
    }

    private static Config config;

    private SwaggerImport() {
    }

    /** The configuration built into this bundle (read once). */
    public static synchronized Config config() throws Exception {
        if(config == null) {
            config = loadConfig();
        }
        return config;
    }

    static Config loadConfig() throws Exception {
        try(InputStream in = SwaggerImport.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                throw new IOException(CONFIG + " is missing from the plugin");
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
            Map<String, String> colours = new LinkedHashMap<>();
            NodeList colourNodes = root.getElementsByTagName("colour");
            for(int i = 0; i < colourNodes.getLength(); i++) {
                Element colour = (Element)colourNodes.item(i);
                colours.put(colour.getAttribute("method"), colour.getAttribute("value"));
            }
            List<String> samples = new ArrayList<>();
            NodeList sampleNodes = root.getElementsByTagName("sample");
            for(int i = 0; i < sampleNodes.getLength(); i++) {
                samples.add(((Element)sampleNodes.item(i)).getAttribute("name"));
            }
            return new Config(root.getAttribute("swaggerProperty"), root.getAttribute("baseUrlProperty"),
                    root.getAttribute("methodProperty"), root.getAttribute("pathProperty"), colours, samples);
        }
    }

    // ---------------------------------------------------------------- reading the Swagger

    /** The interface's Swagger location (its swagger property), or null. */
    public static String locationOf(IArchimateElement element, Config config) {
        String value = property(element, config.swaggerProperty());
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** Reads the Swagger text from a URL, a file or a bundled sample. */
    public static String read(String location, Config config) throws IOException, InterruptedException {
        String lower = location.toLowerCase(Locale.ROOT);
        if((lower.startsWith("http://") || lower.startsWith("https://")) && WindowsSignIn.isInUse()) {
            WindowsSignIn.Answer answer = WindowsSignIn.send("GET", URI.create(location),
                    Map.of("Accept", List.of("application/json, application/yaml;q=0.9, */*;q=0.8")), null);
            if(answer.error() != null) {
                throw new IOException("GET " + location + " failed: " + answer.error());
            }
            if(answer.status() / 100 != 2) {
                String why = WindowsSignIn.whyRefused(answer);
                throw new IOException("GET " + location + " returned HTTP " + answer.status() + (why == null ? "" : ". " + why));
            }
            return answer.body();
        }
        if(lower.startsWith("http://") || lower.startsWith("https://")) {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(location)).timeout(Duration.ofSeconds(30))
                    .header("Accept", "application/json, application/yaml;q=0.9, */*;q=0.8").GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if(response.statusCode() / 100 != 2) {
                throw new IOException("GET " + location + " returned HTTP " + response.statusCode());
            }
            return response.body();
        }
        if(lower.startsWith("file:")) {
            return Files.readString(Path.of(URI.create(location)), StandardCharsets.UTF_8);
        }
        try {
            Path path = Path.of(location);
            if(Files.isRegularFile(path)) {
                return Files.readString(path, StandardCharsets.UTF_8);
            }
        }
        catch(InvalidPathException ex) {
            // not a file path: try a bundled sample
        }
        String name = location.endsWith(".json") ? location.substring(0, location.length() - 5) : location;
        try(InputStream in = SwaggerImport.class.getResourceAsStream(SAMPLES + name + ".json")) {
            if(in != null) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        throw new IOException("Swagger not found: \"" + location + "\" is not an http(s) URL, an existing file or a bundled sample"
                + (config.samples().isEmpty() ? "." : " (" + String.join(", ", config.samples()) + ")."));
    }

    // ---------------------------------------------------------------- reading from the repository

    /** The attribute, in a repository connector entry's "paths", that says where the Swagger is in the answer. */
    public static final String SWAGGER_ATTRIBUTE = "swagger";

    /** A Swagger and where it came from; note says when a choice was made (e.g. several found). */
    public record Fetched(Swagger swagger, String from, String note) {
    }

    /**
     * The repository's answer for an interface, before an item is chosen: items is set
     * when the entry has a differentiator and the answer holds a list of items. match: the
     * "swagger" property's regular expression, or null.
     */
    public record Answer(String path, String from, URI uri, Object answer, RepositoryConnector.Items items, String match) {

        public Answer(String path, String from, URI uri, Object answer, RepositoryConnector.Items items) {
            this(path, from, uri, answer, items, null);
        }

        /** The items to choose from, or an empty list when there is nothing to choose. */
        public List<RepositoryConnector.Item> choices() {
            return items == null || items.items().size() < 2 ? List.of() : items.items();
        }
    }

    /** Picks one of several items (e.g. a pop-up); null when the user cancels. */
    public interface Chooser {
        RepositoryConnector.Item choose(List<RepositoryConnector.Item> items);
    }

    /**
     * The interface's Swagger: from the location in its swagger property when it has one,
     * otherwise from the repository, through the connector's first application-interface
     * entry with a "swagger" path. Null when neither applies. When the answer holds several
     * items (see the entry's differentiator), chooser picks one; without a chooser the
     * first is used.
     *
     * @throws CancellationException when the chooser returns null
     */
    public static Fetched fetch(IApplicationInterface api, Config config, RepositoryConnector connector, Chooser chooser) throws Exception {
        String location = locationOf(api, config);
        if(location != null) {
            return new Fetched(parse(read(location, config), location).resolvedAgainst(location), location, null);
        }
        Answer answer = ask(api, connector);
        if(answer == null) {
            return null;
        }
        RepositoryConnector.Item item = null;
        if(!answer.choices().isEmpty() && chooser != null) {
            item = chooser.choose(answer.choices());
            if(item == null) {
                throw new CancellationException("No item was chosen.");
            }
        }
        return use(answer, item, config);
    }

    public static Fetched fetch(IApplicationInterface api, Config config, RepositoryConnector connector) throws Exception {
        return fetch(api, config, connector, null);
    }

    /** Calls the repository for the interface. Null when the connector has no "swagger" path for interfaces. */
    public static Answer ask(IApplicationInterface api, RepositoryConnector connector) throws IOException {
        RepositoryConnector.Rule rule = connector == null ? null : connector.ruleWith(api, SWAGGER_ATTRIBUTE);
        if(rule == null) {
            return null;
        }
        String path = rule.paths().get(SWAGGER_ATTRIBUTE);
        RepositoryConnector.Request request;
        try {
            request = connector.requestFor(rule, api);
        }
        catch(RepositoryConnector.MissingValueException ex) {
            throw new IOException("Could not build the repository call: " + ex.getMessage() + ".");
        }
        RepositoryConnector.Result result = connector.call(request);
        if(result.error() != null) {
            throw new IOException("The repository call failed: " + result.error() + ".\nURL: " + request.uri());
        }
        if(!result.ok()) {
            throw logged("The repository returned HTTP " + result.status() + ".\nURL: " + request.uri(), result.body());
        }
        Object answer;
        try {
            answer = Json.parse(result.body() == null ? "" : result.body());
        }
        catch(RuntimeException ex) {
            throw logged("The repository's answer is not JSON (" + ex.getMessage() + ").\nURL: " + request.uri(), result.body());
        }
        RepositoryConnector.Items items = RepositoryConnector.split(answer, rule.differentiator());
        return new Answer(path, "the repository (" + request.uri() + ")", request.uri(), answer, items, rule.matches().get(SWAGGER_ATTRIBUTE));
    }

    /** Reads the Swagger from the answer: from the given item, or the first one when item is null. */
    public static Fetched use(Answer answer, RepositoryConnector.Item item, Config config) throws IOException, InterruptedException {
        String path = answer.path();
        List<Object> found;
        String note = null;
        String from = answer.from();
        if(answer.items() != null && !answer.items().items().isEmpty()) {
            List<RepositoryConnector.Item> items = answer.items().items();
            RepositoryConnector.Item used = item != null ? item : items.get(0);
            if(items.size() > 1) {
                note = item != null ? "Chosen: " + used.label() + " (one of " + items.size() + " items)."
                        : items.size() + " items found: the first one (" + used.label() + ") was used.";
            }
            found = answer.items().values(answer.answer(), used, path);
            if(found.isEmpty()) {
                String inside = answer.items().inItem(used.value(), path);
                String why = RepositoryConnector.whereMissing(used.value(), inside);
                throw logged("\"" + used.label() + "\" has no Swagger at \"" + inside + "\"" + (why == null ? "." : ": " + why)
                        + "\nURL: " + answer.uri(), used.value());
            }
            from = from + ", " + used.label();
        }
        else {
            found = RepositoryConnector.values(answer.answer(), path);
            // no differentiator: read the path from within each object of the answer's list
            RepositoryConnector.Items list = found.isEmpty() ? RepositoryConnector.firstList(answer.answer()) : null;
            if(list != null) {
                found = new ArrayList<>();
                for(RepositoryConnector.Item each : list.items()) {
                    found.addAll(RepositoryConnector.inItemValues(each.value(), list.listPath(), path));
                }
                if(found.isEmpty() && !list.items().isEmpty()) {
                    Object first = list.items().get(0).value();
                    String inside = list.inItem(first, path);
                    String why = RepositoryConnector.whereMissing(first, inside);
                    throw logged("The repository's answer has no Swagger at \"" + inside + "\" in its items"
                            + (why == null ? "." : ": in the first one, " + why) + "\nURL: " + answer.uri(), answer.answer());
                }
            }
            if(found.isEmpty()) {
                String why = RepositoryConnector.whereMissing(answer.answer(), path);
                throw logged("The repository's answer has no Swagger at \"" + path + "\"" + (why == null ? "." : ": " + why)
                        + "\nURL: " + answer.uri(), answer.answer());
            }
            if(found.size() > 1 && found.stream().distinct().count() > 1) {
                note = found.size() + " Swaggers found at \"" + path + "\": the first one was used.";
            }
        }
        if(answer.match() != null) {
            List<Object> kept = RepositoryConnector.keep(found, answer.match());
            if(kept.isEmpty()) {
                throw logged("The Swagger found at \"" + path + "\" doesn't match \"" + answer.match() + "\" (the property's \"match\").\nURL: "
                        + answer.uri(), found.get(0));
            }
            found = kept;
        }
        Object definition = found.get(0);
        if(definition instanceof Map<?, ?>) {
            try {
                return new Fetched(Swagger.from(definition), from, note);
            }
            catch(IllegalArgumentException ex) {
                throw logged("The value at \"" + path + "\" is not a usable Swagger: " + ex.getMessage(), definition);
            }
        }
        if(definition instanceof String text) {
            String trimmed = text.strip();
            String lower = trimmed.toLowerCase(Locale.ROOT);
            if((lower.startsWith("http://") || lower.startsWith("https://")) && !trimmed.contains("\n")) {
                String text2 = read(trimmed, config);
                return new Fetched(parse(text2, "the Swagger at " + trimmed).resolvedAgainst(trimmed), from + " -> " + trimmed, note);
            }
            return new Fetched(parse(trimmed, "the Swagger at \"" + path + "\""), from, note); // JSON or YAML text
        }
        throw logged("The value at \"" + path + "\" is not a Swagger: expected an object, JSON or YAML text, or a URL.", definition);
    }

    /** Swagger.parse, logging the text when it is not a usable Swagger. */
    static Swagger parse(String text, String what) throws IOException {
        try {
            return Swagger.parse(text);
        }
        catch(IllegalArgumentException ex) {
            throw logged("Could not read " + what + ": " + ex.getMessage(), text);
        }
    }

    /** How much of a value the error message shows; the log gets all of it. */
    static final int SHOWN_LINES = 25;
    static final int SHOWN_CHARS = 1500;

    /**
     * An error whose message shows the start of the value that was received, with the whole
     * value written to Archi's log (its location is given), so it can be checked.
     */
    static IOException logged(String message, Object value) {
        String text;
        if(value == null) {
            text = "(nothing)";
        }
        else if(value instanceof String string) {
            text = string.isBlank() ? "(empty)" : string;
        }
        else {
            StringBuilder out = new StringBuilder();
            RepositorySearch.pretty(value, 0, out);
            text = out.toString();
        }
        String logFile = null;
        try {
            ILog.of(SwaggerImport.class).warn("Import Swagger: " + message + "\nValue received:\n" + text);
            logFile = org.eclipse.core.runtime.Platform.getLogFileLocation().toOSString();
        }
        catch(RuntimeException | LinkageError ex) {
            // Eclipse's log is not available (outside Archi)
        }
        String[] lines = text.split("\n", -1);
        String shown = String.join("\n", java.util.Arrays.asList(lines).subList(0, Math.min(lines.length, SHOWN_LINES)));
        boolean cut = lines.length > SHOWN_LINES || shown.length() > SHOWN_CHARS;
        if(shown.length() > SHOWN_CHARS) {
            shown = shown.substring(0, SHOWN_CHARS);
        }
        return new IOException(message + "\n\nValue received" + (cut ? " (start)" : "") + ":\n" + shown + (cut ? "\n..." : "")
                + (logFile != null ? "\n\nThe whole value is in Archi's log: " + logFile : ""));
    }

    // ---------------------------------------------------------------- planning the import

    /**
     * The edits that import the Swagger into the interface. When onView is the interface
     * on a view, services not yet on that view are added to it below the interface.
     */
    public static Plan plan(IApplicationInterface api, Swagger swagger, IDiagramModelArchimateObject onView, Config config) {
        return plan(api, swagger, onView, config, false);
    }

    /** As above; inside: the services are drawn inside the interface's figure, which grows to hold them. */
    public static Plan plan(IApplicationInterface api, Swagger swagger, IDiagramModelArchimateObject onView, Config config, boolean inside) {
        IArchimateModel model = api.getArchimateModel();
        IArchimateFactory factory = IArchimateFactory.eINSTANCE;
        List<EditsCommand.Edit> edits = new ArrayList<>();

        if(swagger.baseUrl() != null) {
            setProperty(api, config.baseUrlProperty(), swagger.baseUrl(), edits);
        }

        // Services already imported for this interface, by "METHOD path"
        Map<String, IApplicationService> existing = new LinkedHashMap<>();
        Map<IApplicationService, IArchimateRelationship> assignments = new LinkedHashMap<>();
        for(IArchimateRelationship relationship : api.getSourceRelationships()) {
            if(relationship instanceof IAssignmentRelationship && relationship.getTarget() instanceof IApplicationService service) {
                String method = property(service, config.methodProperty());
                String path = property(service, config.pathProperty());
                if(method != null && path != null) {
                    existing.putIfAbsent(method.toUpperCase(Locale.ROOT) + " " + path, service);
                    assignments.putIfAbsent(service, relationship);
                }
            }
        }

        int added = 0;
        int updated = 0;
        int unchanged = 0;
        List<IApplicationService> services = new ArrayList<>(); // in Swagger order, for the layout
        for(Swagger.Endpoint endpoint : swagger.endpoints()) {
            IApplicationService service = existing.remove(endpoint.key());
            if(service == null) {
                IApplicationService created = factory.createApplicationService();
                created.setName(endpoint.name());
                created.getProperties().add(factory.createProperty(config.methodProperty(), endpoint.method()));
                created.getProperties().add(factory.createProperty(config.pathProperty(), endpoint.path()));
                IAssignmentRelationship assignment = factory.createAssignmentRelationship();
                IFolder serviceFolder = model.getDefaultFolderForObject(created);
                IFolder relationFolder = model.getDefaultFolderForObject(assignment);
                edits.add(new EditsCommand.Edit(() -> serviceFolder.getElements().add(created), () -> serviceFolder.getElements().remove(created)));
                edits.add(new EditsCommand.Edit(() -> {
                    relationFolder.getElements().add(assignment);
                    assignment.connect(api, created);
                }, () -> {
                    assignment.disconnect();
                    relationFolder.getElements().remove(assignment);
                }));
                assignments.put(created, assignment);
                services.add(created);
                added++;
            }
            else {
                int before = edits.size();
                if(!endpoint.name().equals(service.getName())) {
                    String oldName = service.getName();
                    edits.add(new EditsCommand.Edit(() -> service.setName(endpoint.name()), () -> service.setName(oldName)));
                }
                setProperty(service, config.methodProperty(), endpoint.method(), edits);
                setProperty(service, config.pathProperty(), endpoint.path(), edits);
                if(edits.size() > before) {
                    updated++;
                }
                else {
                    unchanged++;
                }
                services.add(service);
            }
        }

        int placed = 0;
        if(onView != null && onView.getDiagramModel() != null) {
            placed = inside ? layoutInside(onView, services, config, edits) : layout(onView, services, assignments, config, edits);
        }
        return new Plan(api, swagger, edits, added, updated, unchanged, placed, List.copyOf(existing.values()));
    }

    /** Adds the services that are not on the view yet, in a grid below the interface. Returns how many. */
    static int layout(IDiagramModelArchimateObject apiObject, List<IApplicationService> services,
            Map<IApplicationService, IArchimateRelationship> assignments, Config config, List<EditsCommand.Edit> edits) {
        IDiagramModel view = apiObject.getDiagramModel();
        List<IApplicationService> missing = services.stream().filter(s -> !isOnView(s, view)).toList();
        if(missing.isEmpty()) {
            return 0;
        }

        Rectangle api = ViewGeometry.absoluteBounds(apiObject);
        int columns = Math.min(COLUMNS, missing.size());
        int rows = (missing.size() + columns - 1) / columns;
        int blockWidth = columns * SERVICE_WIDTH + (columns - 1) * GAP;
        int blockHeight = rows * SERVICE_HEIGHT + (rows - 1) * GAP;
        Rectangle block = new Rectangle(Math.max(12, api.x + api.width / 2 - blockWidth / 2), api.bottom() + DROP, blockWidth, blockHeight);

        // Move the block down until it overlaps nothing already on the view
        List<Rectangle> taken = new ArrayList<>();
        for(IDiagramModelObject child : view.getChildren()) {
            taken.add(ViewGeometry.absoluteBounds(child));
        }
        for(int tries = 0; tries < 200; tries++) {
            Rectangle hit = null;
            for(Rectangle rectangle : taken) {
                if(rectangle.intersects(block)) {
                    hit = rectangle;
                    break;
                }
            }
            if(hit == null) {
                break;
            }
            block.y = hit.bottom() + GAP;
        }

        String label = "${name}\n${property:" + config.methodProperty() + "} ${property:" + config.pathProperty() + "}";
        IArchimateFactory factory = IArchimateFactory.eINSTANCE;
        for(int i = 0; i < missing.size(); i++) {
            IApplicationService service = missing.get(i);
            IDiagramModelArchimateObject object = factory.createDiagramModelArchimateObject();
            object.setArchimateElement(service);
            object.setBounds(block.x + (i % columns) * (SERVICE_WIDTH + GAP), block.y + (i / columns) * (SERVICE_HEIGHT + GAP),
                    SERVICE_WIDTH, SERVICE_HEIGHT);
            String colour = config.colours().get(String.valueOf(property(service, config.methodProperty())).toUpperCase(Locale.ROOT));
            if(colour != null) {
                object.setFillColor(colour);
            }
            object.getFeatures().putString("labelExpression", label); // Archi's label expression (TextRenderer.FEATURE_NAME)
            edits.add(new EditsCommand.Edit(() -> view.getChildren().add(object), () -> view.getChildren().remove(object)));

            IArchimateRelationship assignment = assignments.get(service);
            if(assignment != null) {
                IDiagramModelArchimateConnection connection = factory.createDiagramModelArchimateConnection();
                connection.setArchimateRelationship(assignment);
                edits.add(EditsCommand.connect(connection, apiObject, object));
            }
        }
        return missing.size();
    }

    static final int INSIDE_PAD = 20;
    static final int INSIDE_HEADER = 30;

    /** The size of an interface figure holding count services (see {@link #layoutInside}). */
    static int[] insideSize(int count) {
        int columns = Math.max(1, Math.min(COLUMNS, count));
        int rows = (count + columns - 1) / columns;
        return new int[] {2 * INSIDE_PAD + columns * SERVICE_WIDTH + (columns - 1) * GAP,
                INSIDE_HEADER + INSIDE_PAD + rows * SERVICE_HEIGHT + (rows - 1) * GAP};
    }

    /**
     * Draws the services not yet on the view inside the interface's figure, below what it
     * already holds, and grows the figure (and the figures holding it) to fit. The
     * assignments are shown by the nesting: no connections.
     */
    static int layoutInside(IDiagramModelArchimateObject apiObject, List<IApplicationService> services, Config config,
            List<EditsCommand.Edit> edits) {
        IDiagramModel view = apiObject.getDiagramModel();
        List<IApplicationService> missing = services.stream().filter(s -> !isOnView(s, view)).toList();
        if(missing.isEmpty()) {
            return 0;
        }
        int top = INSIDE_HEADER;
        for(IDiagramModelObject child : apiObject.getChildren()) {
            top = Math.max(top, child.getBounds().getY() + Math.max(child.getBounds().getHeight(), SERVICE_HEIGHT) + GAP);
        }
        int columns = Math.min(COLUMNS, missing.size());
        int rows = (missing.size() + columns - 1) / columns;
        String label = "${name}\n${property:" + config.methodProperty() + "} ${property:" + config.pathProperty() + "}";
        IArchimateFactory factory = IArchimateFactory.eINSTANCE;
        for(int i = 0; i < missing.size(); i++) {
            IApplicationService service = missing.get(i);
            IDiagramModelArchimateObject object = factory.createDiagramModelArchimateObject();
            object.setArchimateElement(service);
            object.setBounds(INSIDE_PAD + (i % columns) * (SERVICE_WIDTH + GAP), top + (i / columns) * (SERVICE_HEIGHT + GAP),
                    SERVICE_WIDTH, SERVICE_HEIGHT);
            String colour = config.colours().get(String.valueOf(property(service, config.methodProperty())).toUpperCase(Locale.ROOT));
            if(colour != null) {
                object.setFillColor(colour);
            }
            object.getFeatures().putString("labelExpression", label); // Archi's label expression (TextRenderer.FEATURE_NAME)
            edits.add(new EditsCommand.Edit(() -> apiObject.getChildren().add(object), () -> apiObject.getChildren().remove(object)));
        }
        // grow the interface, then each figure holding it, to fit
        int width = 2 * INSIDE_PAD + columns * SERVICE_WIDTH + (columns - 1) * GAP;
        int height = top + rows * SERVICE_HEIGHT + (rows - 1) * GAP + INSIDE_PAD;
        IDiagramModelObject figure = apiObject;
        while(figure != null) {
            IBounds b = figure.getBounds();
            int w = Math.max(b.getWidth() > 0 ? b.getWidth() : 120, width);
            int h = Math.max(b.getHeight() > 0 ? b.getHeight() : 55, height);
            if(w != b.getWidth() || h != b.getHeight()) {
                IDiagramModelObject f = figure;
                int x = b.getX();
                int y = b.getY();
                int ow = b.getWidth();
                int oh = b.getHeight();
                edits.add(new EditsCommand.Edit(() -> f.setBounds(x, y, w, h), () -> f.setBounds(x, y, ow, oh)));
            }
            if(!(figure.eContainer() instanceof IDiagramModelArchimateObject parent)) {
                break;
            }
            width = b.getX() + w + INSIDE_PAD;
            height = b.getY() + h + INSIDE_PAD;
            figure = parent;
        }
        return missing.size();
    }

    private static boolean isOnView(IApplicationService service, IDiagramModel view) {
        for(IDiagramModelArchimateComponent component : service.getReferencingDiagramComponents()) {
            if(component.getDiagramModel() == view) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- properties

    static String property(IArchimateElement element, String key) {
        for(IProperty property : element.getProperties()) {
            if(key.equals(property.getKey())) {
                return property.getValue();
            }
        }
        return null;
    }

    private static void setProperty(IArchimateElement element, String key, String value, List<EditsCommand.Edit> edits) {
        for(IProperty property : element.getProperties()) {
            if(key.equals(property.getKey())) {
                if(!value.equals(property.getValue())) {
                    String old = property.getValue();
                    edits.add(new EditsCommand.Edit(() -> property.setValue(value), () -> property.setValue(old)));
                }
                return;
            }
        }
        IProperty added = IArchimateFactory.eINSTANCE.createProperty(key, value);
        edits.add(new EditsCommand.Edit(() -> element.getProperties().add(added), () -> element.getProperties().remove(added)));
    }
}
