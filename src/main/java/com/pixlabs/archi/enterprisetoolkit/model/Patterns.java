package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.util.ArchimateResourceFactory;

/**
 * The patterns of config/model/patterns.json: each ArchiMate view of the patterns model
 * ("archimate.model") is a pattern, named after the view. The build checks the model and
 * puts it in the jar as patterns.archimate, with the list of patterns in patterns.xml.
 * <p>
 * On a pattern view, the elements named {source} and {target} stand for the two ends of
 * the relationship the pattern is applied to (see {@link PatternApply}).
 */
public final class Patterns {

    static final String CONFIG = "/patterns.xml";
    static final String MODEL = "/patterns.archimate";

    /** A pattern: its view in the patterns model, and the element types of {source} and {target}. */
    public record Pattern(String name, String viewId, String sourceType, String targetType) {
    }

    private static List<Pattern> patterns;
    private static IArchimateModel model;

    private Patterns() {
    }

    /** The patterns built into this bundle, in the model's order (read once). */
    public static synchronized List<Pattern> get() throws Exception {
        if(patterns == null) {
            patterns = load();
        }
        return patterns;
    }

    static List<Pattern> load() throws Exception {
        try(InputStream in = Patterns.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                return List.of();
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            NodeList nodes = factory.newDocumentBuilder().parse(in).getDocumentElement().getElementsByTagName("pattern");
            List<Pattern> result = new ArrayList<>();
            for(int i = 0; i < nodes.getLength(); i++) {
                Element pattern = (Element)nodes.item(i);
                result.add(new Pattern(pattern.getAttribute("name"), pattern.getAttribute("view"),
                        pattern.getAttribute("source"), pattern.getAttribute("target")));
            }
            return List.copyOf(result);
        }
    }

    /** The pattern with this name, or null. */
    public static Pattern named(String name) throws Exception {
        for(Pattern pattern : get()) {
            if(pattern.name().equals(name)) {
                return pattern;
            }
        }
        return null;
    }

    /** The patterns model, read once from the jar. It is never opened in Archi's model tree. */
    public static synchronized IArchimateModel model() throws Exception {
        if(model == null) {
            try(InputStream in = Patterns.class.getResourceAsStream(MODEL)) {
                if(in == null) {
                    throw new IllegalStateException("The patterns model is missing from the plugin: check config/model/patterns.json and rebuild.");
                }
                model = load(in);
            }
        }
        return model;
    }

    /** Reads an Archi model (.archimate, without images). */
    static IArchimateModel load(InputStream in) throws Exception {
        Resource resource = ArchimateResourceFactory.createNewResource(URI.createURI("patterns.archimate"));
        resource.load(in, null);
        return (IArchimateModel)resource.getContents().get(0);
    }

    /** Replaces the patterns model (tests). */
    static synchronized void use(List<Pattern> patterns, IArchimateModel model) {
        Patterns.patterns = patterns;
        Patterns.model = model;
    }

    /** The pattern's view in the patterns model. */
    public static IArchimateDiagramModel view(Pattern pattern) throws Exception {
        for(var it = model().eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateDiagramModel view && pattern.viewId().equals(view.getId())) {
                return view;
            }
        }
        throw new IllegalStateException("The view of the pattern \"" + pattern.name() + "\" is missing from the patterns model.");
    }
}
