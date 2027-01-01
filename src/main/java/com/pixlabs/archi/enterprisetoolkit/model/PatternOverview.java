package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDocumentable;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;

/**
 * What a template is matched on, for the box under its picture in Search patterns and Manage
 * patterns: each value is a chip.
 * <ul>
 * <li>Technology stack: the element types it applies to and the properties they must have, then
 * those it sets.</li>
 * <li>Technical pattern: three boxes, the source, the connection and the target (one box per
 * target), each with its type and properties.</li>
 * <li>Application pattern: the service it applies to, its access channel, the components
 * realizing it and its definition.</li>
 * <li>Any other kind: its properties.</li>
 * </ul>
 * The "template" property is left out (the kind is said next to the name), and the status too.
 */
final class PatternOverview {

    /** TYPE: an element or relationship type, or an element; VALUE: a property's value; NONE: nothing asked for. */
    enum Look {
        TYPE, VALUE, NONE
    }

    record Chip(String text, Look look) {
    }

    /** A label and its chips, or a text instead of them. key: the property's own name (the tooltip), or "". */
    record Field(String label, String key, List<Chip> chips, String text) {
    }

    /** A box of a technical pattern: Source, Connection or Target. */
    record Box(String title, List<Field> fields) {
    }

    private static final Chip ANY = new Chip("any", Look.NONE);

    final String name;
    final String subtitle;
    final List<String> problems;
    /** The boxes (source, connection, targets; empty for other kinds), then the lines. */
    final List<Box> boxes = new ArrayList<>();
    final List<Field> fields = new ArrayList<>();
    /** A remark under it all, or "". */
    private String remark = "";

    /** kind: as in the "template" property. subtitle: what is said next to the name. */
    PatternOverview(String name, String subtitle, String kind, IProperties owner, IDiagramModelContainer root, List<String> problems) {
        this.name = name;
        this.subtitle = subtitle;
        this.problems = problems;
        List<IArchimateElement> sources = PatternProject.named(root, "{source}");
        List<IArchimateElement> targets = PatternProject.drawn(root).stream().filter(e -> TemplateViews.isTargetName(e.getName()))
                .sorted(java.util.Comparator.comparing(e -> TemplateViews.endKey(e.getName()))).toList();
        List<IProperty> own = properties(owner);
        switch(kind == null ? "" : TemplateKind.normalize(kind)) {
            case TemplateViews.STACK -> stack(own, sources);
            case TemplateViews.PATTERN, TemplateViews.LEGACY_PATTERN -> pattern(own, root, sources, targets);
            case TemplateViews.APPLICATION_PATTERN -> application(own, owner, root, sources);
            default -> {
                own.forEach(p -> fields.add(field(p)));
                for(IArchimateElement end : java.util.stream.Stream.concat(sources.stream(), targets.stream()).toList()) {
                    List<Chip> chips = new ArrayList<>(List.of(new Chip(TemplateViews.label(end.eClass()), Look.TYPE)));
                    end.getProperties().forEach(p -> chips.add(new Chip(label(p.getKey()) + ": " + text(p.getValue()), Look.VALUE)));
                    fields.add(new Field(label(TemplateViews.endKey(end.getName())), "", chips, ""));
                }
                if(fields.isEmpty()) {
                    remark = "No properties.";
                }
            }
        }
    }

    /** The properties that count: the owner's, then those a view takes from its folders; neither the kind nor the status. */
    private static List<IProperty> properties(IProperties owner) {
        List<IProperty> result = new ArrayList<>();
        Set<String> keys = new LinkedHashSet<>();
        for(IProperty property : owner.getProperties()) {
            keys.add(TemplateKind.normalize(property.getKey()));
            result.add(property);
        }
        if(owner instanceof IArchimateDiagramModel view) {
            TemplateKind.inherited(view).forEach((key, property) -> {
                if(!keys.contains(key)) {
                    result.add(property);
                }
            });
        }
        result.removeIf(p -> TemplateKind.normalize(p.getKey()).equals("template") || TemplateStatus.isKey(p.getKey()));
        return result;
    }

    private void stack(List<IProperty> own, List<IArchimateElement> sources) {
        List<Chip> types = own.stream().filter(p -> is(p, "elementType")).flatMap(p -> types(p.getValue()).stream()).toList();
        fields.add(new Field("Applies to", "elementType", types.isEmpty() ? typesOf(sources) : types, ""));
        own.stream().filter(p -> !is(p, "elementType")).forEach(p -> fields.add(field(p)));
        linked(sources, fields);
        for(IArchimateElement source : sources) {
            for(IProperty property : source.getProperties()) {
                fields.add(new Field("Sets " + lower(label(property.getKey())), property.getKey(), values(property.getValue()), ""));
            }
        }
    }

    private void pattern(List<IProperty> own, IDiagramModelContainer root, List<IArchimateElement> sources, List<IArchimateElement> targets) {
        Map<String, List<Field>> ends = new LinkedHashMap<>();
        ends.put("source", new ArrayList<>());
        List<Field> connection = new ArrayList<>();
        targets.forEach(t -> ends.put(TemplateViews.endKey(t.getName()), new ArrayList<>()));
        int rules = 0;
        for(IProperty property : own) {
            String key = property.getKey() == null ? "" : property.getKey().strip();
            int dot = key.indexOf('.');
            List<Field> end = dot < 0 ? null : ends.get(key.substring(0, dot).toLowerCase(Locale.ROOT));
            if(end != null) {
                end.add(new Field(label(key.substring(dot + 1)), key, values(property.getValue()), ""));
            }
            else if(is(property, "connectionType")) {
                connection.add(0, new Field("", key, types(property.getValue()), ""));
            }
            else {
                connection.add(field(property));
            }
            rules++;
        }
        for(IArchimateElement end : java.util.stream.Stream.concat(sources.stream(), targets.stream()).toList()) {
            for(IProperty property : end.getProperties()) {
                ends.get(TemplateViews.endKey(end.getName())).add(field(property));
                rules++;
            }
        }
        List<Field> source = new ArrayList<>(List.of(new Field("", "", typesOf(sources), "")));
        source.addAll(ends.get("source"));
        linked(sources, source);
        int figures = sources.isEmpty() ? 0 : PatternProject.figures(root, sources.get(0));
        if(figures > 1) {
            source.add(new Field("Drawn", "", List.of(new Chip(figures + " times", Look.NONE)), ""));
        }
        boxes.add(new Box("Source", source));
        boxes.add(new Box("Connection", connection.isEmpty() ? List.of(new Field("", "", List.of(ANY), "")) : connection));
        for(IArchimateElement target : targets) {
            String key = TemplateViews.endKey(target.getName());
            List<Field> in = new ArrayList<>(List.of(new Field("", "", typesOf(List.of(target)), "")));
            in.addAll(ends.get(key));
            boxes.add(new Box(key.equals("target") ? "Target" : "Target " + key.substring("target".length()), in));
        }
        if(rules == 0) {
            remark = "No matching rule: Generate doesn't apply it by itself.";
        }
    }

    private void application(List<IProperty> own, IProperties owner, IDiagramModelContainer root, List<IArchimateElement> sources) {
        fields.add(new Field("Applies to", "", typesOf(sources), ""));
        List<IProperty> channels = own.stream().filter(p -> Channels.isChannel(p.getKey()) && p.getValue() != null && !p.getValue().isBlank()).toList();
        String channelName = StatusProperty.accessChannel().propertyName();
        fields.add(new Field(label(channelName), channelName, channels.isEmpty() ? List.of(ANY)
                : channels.stream().flatMap(p -> values(p.getValue()).stream()).toList(), ""));
        Set<String> realizing = new LinkedHashSet<>();
        for(var it = root.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateConnection connection && connection.getArchimateRelationship() instanceof IArchimateRelationship r
                    && r.eClass() == IArchimatePackage.Literals.REALIZATION_RELATIONSHIP && sources.contains(r.getTarget())) {
                realizing.add(text(r.getSource().getName()));
            }
        }
        if(!realizing.isEmpty()) {
            fields.add(new Field("Realized by", "", realizing.stream().map(n -> new Chip(n, Look.TYPE)).toList(), ""));
        }
        own.stream().filter(p -> !Channels.isChannel(p.getKey())).forEach(p -> fields.add(field(p)));
        String definition = owner instanceof IDocumentable d ? firstSentence(d.getDocumentation()) : "";
        fields.add(definition.isEmpty() ? new Field("Definition", "", List.of(new Chip("none: only its name is matched", Look.NONE)), "")
                : new Field("Definition", "", List.of(), definition));
    }

    /** The application the template is linked to ({CRM}), when it is. */
    private static void linked(List<IArchimateElement> sources, List<Field> to) {
        sources.stream().map(s -> TemplateViews.linkedApplication(s.getName())).filter(java.util.Objects::nonNull)
                .forEach(a -> to.add(new Field("Linked to", "", List.of(new Chip(a, Look.TYPE)), "")));
    }

    /** The first sentence of a text, on one line. */
    static String firstSentence(String text) {
        String line = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        java.util.regex.Matcher end = java.util.regex.Pattern.compile("[.!?](?= \\p{Lu})").matcher(line);
        return end.find() ? line.substring(0, end.end()) : line;
    }

    private static boolean is(IProperty property, String key) {
        return property.getKey() != null && property.getKey().strip().equalsIgnoreCase(key);
    }

    private static Field field(IProperty property) {
        return new Field(label(property.getKey()), text(property.getKey()), values(property.getValue()), "");
    }

    private static List<Chip> typesOf(List<IArchimateElement> elements) {
        List<Chip> chips = elements.stream().map(e -> TemplateViews.label(e.eClass())).distinct().map(t -> new Chip(t, Look.TYPE)).toList();
        return chips.isEmpty() ? List.of(ANY) : chips;
    }

    /** The items of an elementType or connectionType list: data-object or DataObject is "Data Object". */
    private static List<Chip> types(String list) {
        List<Chip> chips = new ArrayList<>();
        for(String item : text(list).split(",")) {
            StringBuilder words = new StringBuilder();
            for(String word : item.strip().replaceAll("([a-z])([A-Z])", "$1 $2").split("[\\s_-]+")) {
                if(!word.isEmpty()) {
                    words.append(words.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
                }
            }
            if(words.toString().equalsIgnoreCase("any")) {
                chips.add(ANY);
            }
            else if(!words.isEmpty()) {
                chips.add(new Chip(words.toString(), Look.TYPE));
            }
        }
        return chips.isEmpty() ? List.of(ANY) : chips;
    }

    /** The items of a value: any of them fits; "default" is an element without the property. */
    private static List<Chip> values(String list) {
        List<Chip> chips = new ArrayList<>();
        boolean unset = false;
        for(String item : text(list).split(",")) {
            if(item.strip().equalsIgnoreCase(Channels.DEFAULT)) {
                unset = true;
            }
            else if(!item.isBlank()) {
                chips.add(new Chip(item.strip(), Look.VALUE));
            }
        }
        if(unset) {
            chips.add(new Chip(chips.isEmpty() ? "not set" : "or not set", Look.NONE));
        }
        return chips.isEmpty() ? List.of(new Chip("empty", Look.NONE)) : chips;
    }

    /** "technology-stack" is "Technology stack", "diagramType" is "Diagram type"; capitals such as API are kept. */
    static String label(String key) {
        String words = java.util.regex.Pattern.compile("(?<=[a-z])[A-Z](?=[a-z])").matcher(text(key).strip().replaceAll("[_-]+", " ")
                .replaceAll("(?<=[a-z])\\.(?=[a-z])", " ")).replaceAll(m -> " " + m.group().toLowerCase(Locale.ROOT));
        return words.isEmpty() ? "(no name)" : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    private static String lower(String label) {
        return label.length() > 1 && Character.isUpperCase(label.charAt(1)) ? label : Character.toLowerCase(label.charAt(0)) + label.substring(1);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    // --- Shown as a page, or as text on a computer without an embedded browser ---

    /** The page. dark: on a dark background. */
    String html(boolean dark) {
        StringBuilder html = new StringBuilder("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>")
                .append("body{font-family:-apple-system,\"Segoe UI\",Helvetica,Arial,sans-serif;font-size:13px;line-height:1.4;margin:10px 14px;word-wrap:break-word;")
                .append(dark ? "color:#e6e6e6;background:#2b2b2b}" : "color:#24292f;background:#fff}")
                .append(".h{font-size:15px;font-weight:600;margin-bottom:10px}.k{font-size:12px;font-weight:400;margin-left:8px}")
                .append(".k,.l,.r,.a{color:").append(dark ? "#a8a8a8" : "#59636e").append("}")
                .append(".c{display:inline-block;padding:2px 9px;border-radius:6px;border:1px solid transparent;margin:0 5px 5px 0}")
                .append(dark ? ".TYPE{background:#3c3489;color:#e3e1fd}.VALUE{background:#085041;color:#c9f2e4}.NONE{border:1px dashed #8a8a8a;color:#b8b8b8}"
                        : ".TYPE{background:#eeedfe;color:#3c3489}.VALUE{background:#e1f5ee;color:#085041}.NONE{border:1px dashed #9a9a9a;color:#59636e}")
                .append(".f{display:flex;align-items:baseline}.f .l{flex:0 0 130px;padding-right:8px;box-sizing:border-box}.f .v{flex:1;min-width:0}")
                .append(".t{margin-bottom:5px}.p{margin:0 0 10px;padding:6px 10px;border-radius:6px;")
                .append(dark ? "background:#5c1f1f;color:#ffd9d9}" : "background:#fcebeb;color:#791f1f}")
                // the three boxes side by side, one under the other when the window is narrow
                .append(".flow{display:flex;align-items:center}.b{border:1px solid ").append(dark ? "#5a5a5a" : "#d0d7de")
                .append(";border-radius:8px;padding:8px 10px 4px}.b>b{display:block;font-weight:600;margin-bottom:6px}.g{flex:1;min-width:0;align-self:stretch;display:flex;flex-direction:column}")
                .append(".g .b{flex:1}.g .b+.b{margin-top:6px}.b .l{font-size:12px;margin-bottom:2px}.a{padding:0 7px;font-size:16px}.a:after{content:\"\\2192\"}")
                .append("@media(max-width:430px){.flow{display:block}.a{text-align:center;padding:2px}.a:after{content:\"\\2193\"}.f .l{flex-basis:105px}}")
                .append("</style></head><body><div class=\"h\">").append(Markdown.escape(name)).append(" <span class=\"k\">").append(Markdown.escape(subtitle)).append("</span></div>");
        if(!problems.isEmpty()) {
            html.append("<div class=\"p\">");
            problems.forEach(p -> html.append("<div>").append(Markdown.escape(p)).append("</div>"));
            html.append("</div>");
        }
        if(!boxes.isEmpty()) {
            html.append("<div class=\"flow\">");
            for(int i = 0; i < boxes.size(); i++) {
                // the targets share the last place
                html.append(i > 0 && i < 3 ? "</div><div class=\"a\"></div>" : "").append(i < 3 ? "<div class=\"g\">" : "");
                html.append("<div class=\"b\"><b>").append(Markdown.escape(boxes.get(i).title())).append("</b>");
                for(Field field : boxes.get(i).fields()) {
                    html.append(field.label().isEmpty() ? "" : "<div class=\"l\"" + tip(field) + ">" + Markdown.escape(field.label()) + "</div>")
                            .append("<div>").append(value(field)).append("</div>");
                }
                html.append("</div>");
            }
            html.append("</div></div>");
        }
        for(Field field : fields) {
            html.append("<div class=\"f\"><div class=\"l\"").append(tip(field)).append(">").append(Markdown.escape(field.label()))
                    .append("</div><div class=\"v\">").append(value(field)).append("</div></div>");
        }
        return html.append(remark.isEmpty() ? "" : "<div class=\"r\" style=\"margin-top:8px\">" + Markdown.escape(remark) + "</div>").append("</body></html>").toString();
    }

    /** The property's own name, when the label says it otherwise. */
    private static String tip(Field field) {
        return field.key().isEmpty() || field.key().equals(field.label()) ? "" : " title=\"" + Markdown.escape(field.key()) + "\"";
    }

    private static String value(Field field) {
        if(!field.text().isEmpty()) {
            return "<div class=\"t\">" + Markdown.escape(field.text()) + "</div>";
        }
        StringBuilder html = new StringBuilder();
        field.chips().forEach(c -> html.append("<span class=\"c ").append(c.look()).append("\">").append(Markdown.escape(c.text())).append("</span>"));
        return html.toString();
    }

    String text() {
        StringBuilder text = new StringBuilder(name).append(" (").append(subtitle).append(")\n");
        problems.forEach(p -> text.append("  - ").append(p).append('\n'));
        for(Box box : boxes) {
            text.append('\n').append(box.title()).append('\n');
            box.fields().forEach(f -> line(text, f));
        }
        if(!fields.isEmpty()) {
            text.append('\n');
            fields.forEach(f -> line(text, f));
        }
        return text.append(remark.isEmpty() ? "" : "\n" + remark + "\n").toString();
    }

    private static void line(StringBuilder text, Field field) {
        text.append("  ").append(field.label().isEmpty() ? "" : field.label() + ": ")
                .append(field.text().isEmpty() ? String.join(", ", field.chips().stream().map(Chip::text).toList()) : field.text()).append('\n');
    }
}
