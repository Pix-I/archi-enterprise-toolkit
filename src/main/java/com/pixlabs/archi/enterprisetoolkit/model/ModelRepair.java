package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Help! My project won't load: repairs an Archi model file that Archi refuses to open,
 * working on its XML (Archi can't load it). Fixes:
 * <ul>
 * <li>Duplicate ids: the second and later objects with an id get a new one; references keep
 * pointing to the first.</li>
 * <li>Unresolved references: whatever points to an id the model doesn't have (a relationship's
 * source or target, a figure's element and what it holds, a connection's relationship or ends,
 * a view reference's view) is removed, then what points to those, until nothing more goes;
 * missing ids are dropped from connection (targetConnections) and specialization (profiles)
 * lists.</li>
 * <li>Archive models (saved with images, a zip): model.xml is read from inside the archive and
 * the fixed copy is an archive again, with the images.</li>
 * </ul>
 * The fixed model is written next to the original, as "name (fixed).archimate"; the original
 * is never changed.
 */
public final class ModelRepair {

    /** The model inside an archive model. */
    static final String ARCHIVE_MODEL = "model.xml";

    /** Attributes holding one id. */
    private static final List<String> SINGLE = List.of("source", "target", "archimateElement", "archimateRelationship");
    /** Attributes holding a list of ids. */
    private static final List<String> LISTS = List.of("targetConnections", "profiles");

    /** What was done: the fixed copy (null when there was nothing to fix), and a line per fix. */
    public record Result(File fixed, boolean archive, List<String> fixes) {
        public boolean changed() {
            return !fixes.isEmpty();
        }
    }

    private ModelRepair() {
    }

    /** Repairs the file; writes the fixed copy only when something was fixed. */
    public static Result repair(File file) throws Exception {
        byte[] bytes = Files.readAllBytes(file.toPath());
        boolean archive = bytes.length > 1 && bytes[0] == 'P' && bytes[1] == 'K';
        Map<String, byte[]> entries = new LinkedHashMap<>();
        byte[] xml = bytes;
        if(archive) {
            try(ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                for(ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                    entries.put(entry.getName(), zip.readAllBytes());
                }
            }
            xml = entries.get(ARCHIVE_MODEL);
            if(xml == null) {
                throw new IOException("The file is a zip archive but has no " + ARCHIVE_MODEL + ": it is not an Archi model.");
            }
        }
        Document doc = parse(xml);
        if(!"model".equals(doc.getDocumentElement().getLocalName())) {
            throw new IOException("The file is not an Archi model (its root is <" + doc.getDocumentElement().getNodeName() + ">).");
        }
        List<String> fixes = new ArrayList<>();
        fixDuplicateIds(doc, fixes);
        fixUnresolved(doc, fixes);
        if(fixes.isEmpty()) {
            return new Result(null, archive, fixes);
        }
        File fixed = fixedName(file);
        byte[] out = write(doc);
        if(archive) {
            try(OutputStream os = Files.newOutputStream(fixed.toPath()); ZipOutputStream zip = new ZipOutputStream(os)) {
                for(var entry : entries.entrySet()) {
                    zip.putNextEntry(new ZipEntry(entry.getKey()));
                    zip.write(ARCHIVE_MODEL.equals(entry.getKey()) ? out : entry.getValue());
                    zip.closeEntry();
                }
            }
        }
        else {
            Files.write(fixed.toPath(), out);
        }
        return new Result(fixed, archive, fixes);
    }

    /** "name (fixed).archimate", or "name (fixed 2).archimate"... when it exists. */
    static File fixedName(File file) {
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : ".archimate";
        File candidate = new File(file.getParentFile(), base + " (fixed)" + ext);
        for(int n = 2; candidate.exists(); n++) {
            candidate = new File(file.getParentFile(), base + " (fixed " + n + ")" + ext);
        }
        return candidate;
    }

    // ------------------------------------------------------------ duplicate ids

    static void fixDuplicateIds(Document doc, List<String> fixes) {
        Set<String> seen = new HashSet<>();
        for(Element e : all(doc)) {
            String id = e.getAttribute("id");
            if(id.isEmpty()) {
                continue;
            }
            if(!seen.add(id)) {
                String fresh = "id-" + UUID.randomUUID().toString().replace("-", "");
                e.setAttribute("id", fresh);
                seen.add(fresh);
                fixes.add(describe(e) + " had the id " + id + ", already used by another object: given a new id.");
            }
        }
    }

    // ------------------------------------------------------------ unresolved references

    static void fixUnresolved(Document doc, List<String> fixes) {
        List<Element> elements = all(doc);
        Set<String> ids = new HashSet<>();
        for(Element e : elements) {
            if(!e.getAttribute("id").isEmpty()) {
                ids.add(e.getAttribute("id"));
            }
        }
        // what goes, until nothing more does
        Set<Element> gone = new LinkedHashSet<>();
        Map<Element, String> why = new LinkedHashMap<>();
        boolean more = true;
        while(more) {
            more = false;
            Set<String> present = new HashSet<>(ids);
            for(Element e : gone) {
                present.remove(e.getAttribute("id"));
            }
            for(Element e : elements) {
                if(gone.contains(e) || e.getAttribute("id").isEmpty()) {
                    continue;
                }
                String reason = null;
                for(String attribute : references(e)) {
                    String ref = e.getAttribute(attribute);
                    if(!ref.isEmpty() && !present.contains(ref)) {
                        reason = "refers to " + attribute + " " + ref + (ids.contains(ref) ? " (removed itself)" : " (not in the model)");
                        break;
                    }
                }
                if(reason == null) {
                    Element holder = holderGone(e, gone);
                    if(holder != null) {
                        reason = "was inside " + lower(describe(holder));
                    }
                }
                if(reason != null) {
                    gone.add(e);
                    why.put(e, reason);
                    more = true;
                }
            }
        }
        for(Element e : gone) {
            fixes.add(describe(e) + " " + why.get(e) + ": removed.");
        }
        for(Element e : gone) {
            if(e.getParentNode() != null && holderGone(e, gone) == null) {
                e.getParentNode().removeChild(e);
            }
        }
        // ids that are no longer anywhere, out of the lists
        Set<String> left = new HashSet<>();
        for(Element e : all(doc)) {
            if(!e.getAttribute("id").isEmpty()) {
                left.add(e.getAttribute("id"));
            }
        }
        for(Element e : all(doc)) {
            for(String attribute : LISTS) {
                if(!e.hasAttribute(attribute)) {
                    continue;
                }
                List<String> kept = new ArrayList<>();
                List<String> dropped = new ArrayList<>();
                for(String id : e.getAttribute(attribute).trim().split("\\s+")) {
                    if(id.isEmpty()) {
                        continue;
                    }
                    (left.contains(id) ? kept : dropped).add(id);
                }
                if(!dropped.isEmpty()) {
                    if(kept.isEmpty()) {
                        e.removeAttribute(attribute);
                    }
                    else {
                        e.setAttribute(attribute, String.join(" ", kept));
                    }
                    fixes.add(describe(e) + " listed " + String.join(", ", dropped) + " in its " + attribute + ", which the model doesn't have: removed from the list.");
                }
            }
        }
    }

    /** The reference attributes of the element: its single-id ones, and a view reference's view. */
    private static List<String> references(Element e) {
        List<String> result = new ArrayList<>(SINGLE);
        if(e.getAttribute("xsi:type").endsWith("DiagramModelReference")) {
            result.add("model");
        }
        return result;
    }

    /** The nearest figure holding the element that goes, or null. */
    private static Element holderGone(Element e, Set<Element> gone) {
        for(Node p = e.getParentNode(); p instanceof Element parent; p = parent.getParentNode()) {
            if(gone.contains(parent)) {
                return parent;
            }
        }
        return null;
    }

    private static String lower(String text) {
        return text.isEmpty() ? text : Character.toLowerCase(text.charAt(0)) + text.substring(1);
    }

    /** What an element is, for the report: its kind, its name and the view it is on. */
    static String describe(Element e) {
        String type = e.getAttribute("xsi:type");
        String kind = type.isEmpty() ? e.getLocalName() : type.substring(type.indexOf(':') + 1);
        String name = e.getAttribute("name").trim();
        String view = null;
        for(Node p = e.getParentNode(); p instanceof Element parent; p = parent.getParentNode()) {
            if(parent.getAttribute("xsi:type").endsWith("ArchimateDiagramModel") || parent.getAttribute("xsi:type").endsWith("SketchModel")) {
                view = parent.getAttribute("name").trim();
                break;
            }
        }
        return "The " + kind + (name.isEmpty() ? "" : " \"" + name + "\"") + " (" + e.getAttribute("id") + ")"
                + (view != null ? " on the view \"" + view + "\"" : "");
    }

    // ------------------------------------------------------------ XML

    private static List<Element> all(Document doc) {
        List<Element> result = new ArrayList<>();
        NodeList list = doc.getElementsByTagName("*");
        for(int i = 0; i < list.getLength(); i++) {
            result.add((Element)list.item(i));
        }
        return result;
    }

    private static Document parse(byte[] xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        try(InputStream in = new ByteArrayInputStream(xml)) {
            var builder = factory.newDocumentBuilder();
            // the exception says it all: nothing printed to the console
            builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler() {
                @Override
                public void fatalError(org.xml.sax.SAXParseException e) throws org.xml.sax.SAXException {
                    throw e;
                }
            });
            return builder.parse(in);
        }
        catch(org.xml.sax.SAXParseException ex) {
            throw new IOException("The file is not valid XML (line " + ex.getLineNumber() + "): " + ex.getMessage()
                    + " It may be cut short or damaged; this can't be repaired automatically.", ex);
        }
    }

    private static byte[] write(Document doc) throws Exception {
        TransformerFactory factory = TransformerFactory.newInstance();
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
        var transformer = factory.newTransformer();
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transformer.transform(new DOMSource(doc), new StreamResult(out));
        return out.toByteArray();
    }
}
