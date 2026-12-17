package com.pixlabs.archi.enterprisetoolkit;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Reads the XML files the build writes into the plugin (patterns.xml, diagram-types.xml...) and
 * those Sync patterns downloads: parsed with secure processing, without namespaces.
 */
public final class Xml {

    private Xml() {
    }

    /** The document read from the stream (the stream is not closed). */
    public static Document parse(InputStream in) throws ParserConfigurationException, SAXException, IOException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        return factory.newDocumentBuilder().parse(in);
    }

    /** The document read from the bytes. */
    public static Document parse(byte[] xml) throws ParserConfigurationException, SAXException, IOException {
        return parse(new ByteArrayInputStream(xml));
    }

    /** The parent's child elements with that name, in order (its grandchildren are not looked at). */
    public static List<Element> children(Element parent, String name) {
        List<Element> result = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for(int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if(node instanceof Element element && name.equals(element.getLocalName() != null ? element.getLocalName() : element.getNodeName())) {
                result.add(element);
            }
        }
        return result;
    }
}
