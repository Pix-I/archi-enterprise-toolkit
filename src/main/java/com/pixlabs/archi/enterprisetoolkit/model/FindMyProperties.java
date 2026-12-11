package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.gef.EditPart;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * The questionnaires of config/model/find-my-properties.json (built into
 * /find-my-properties.xml), for right-click > Find my properties... on elements and
 * relationships: questions whose answers set properties (see {@link FindPropertiesDialog}).
 */
public final class FindMyProperties {

    static final String CONFIG = "/find-my-properties.xml";

    /** The keys for the element's or relationship's own name and documentation (not properties). */
    public static final String NAME = "$name";
    public static final String DOCUMENTATION = "$documentation";

    /** Sets a property (or $name, $documentation); a null value removes it (empties the documentation). */
    public record Change(String key, String value) {
    }

    /** An answer to choose: the properties it sets, and the next question (0: the end). */
    public record Answer(String text, List<Change> changes, int next) {
    }

    /**
     * A question: answers to choose from, or (property not null) a value to type for that
     * property, followed by the question next (0: the end).
     */
    public record Question(int number, String text, String property, int next, List<Answer> answers) {

        public boolean typed() {
            return property != null;
        }
    }

    /** A named set of questions, for some element and relationship types. Question 1 comes first. */
    public record Questionnaire(String name, Set<String> types, List<Question> questions) {

        public boolean appliesTo(IArchimateConcept concept) {
            return types.contains(concept.eClass().getName());
        }

        /** Question n (from 1). */
        public Question question(int n) {
            return questions.get(n - 1);
        }
    }

    private static List<Questionnaire> questionnaires;

    private FindMyProperties() {
    }

    /** The questionnaires built into this bundle, in file order (read once). */
    public static synchronized List<Questionnaire> get() {
        if(questionnaires == null) {
            try {
                questionnaires = load();
            }
            catch(Exception ex) {
                throw new IllegalStateException("Could not read find-my-properties.xml: " + ex.getMessage(), ex);
            }
        }
        return questionnaires;
    }

    static List<Questionnaire> load() throws Exception {
        try(InputStream in = FindMyProperties.class.getResourceAsStream(CONFIG)) {
            if(in == null) {
                return List.of();
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Element root = factory.newDocumentBuilder().parse(in).getDocumentElement();
            List<Questionnaire> result = new ArrayList<>();
            for(Element questionnaire : children(root, "questionnaire")) {
                List<Question> questions = new ArrayList<>();
                for(Element question : children(questionnaire, "question")) {
                    List<Answer> answers = new ArrayList<>();
                    for(Element answer : children(question, "answer")) {
                        List<Change> changes = new ArrayList<>();
                        for(Element set : children(answer, "set")) {
                            changes.add(new Change(set.getAttribute("key"), set.getAttribute("value")));
                        }
                        for(Element remove : children(answer, "remove")) {
                            changes.add(new Change(remove.getAttribute("key"), null));
                        }
                        answers.add(new Answer(answer.getAttribute("text"), List.copyOf(changes), Integer.parseInt(answer.getAttribute("next"))));
                    }
                    questions.add(new Question(Integer.parseInt(question.getAttribute("n")), question.getAttribute("text"),
                            question.hasAttribute("property") ? question.getAttribute("property") : null,
                            question.hasAttribute("next") ? Integer.parseInt(question.getAttribute("next")) : 0, List.copyOf(answers)));
                }
                result.add(new Questionnaire(questionnaire.getAttribute("name"),
                        Set.of(questionnaire.getAttribute("types").split(" ")), List.copyOf(questions)));
            }
            return List.copyOf(result);
        }
    }

    private static List<Element> children(Element parent, String name) {
        List<Element> result = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for(int i = 0; i < nodes.getLength(); i++) {
            if(nodes.item(i).getNodeType() == Node.ELEMENT_NODE && name.equals(nodes.item(i).getNodeName())) {
                result.add((Element)nodes.item(i));
            }
        }
        return result;
    }

    /** The element or relationship behind a selected item (on a view or in the model tree), or null. */
    public static IArchimateConcept conceptOf(Object item) {
        Object object = item instanceof EditPart part ? part.getModel() : item;
        if(object instanceof IDiagramModelArchimateComponent component) {
            object = component.getArchimateConcept();
        }
        return object instanceof IArchimateConcept concept ? concept : null;
    }

    /** The elements and relationships among the selected items, without duplicates. */
    public static List<IArchimateConcept> conceptsOf(List<?> items) {
        Set<IArchimateConcept> result = new LinkedHashSet<>();
        for(Object item : items) {
            IArchimateConcept concept = conceptOf(item);
            if(concept != null && concept.getArchimateModel() != null) {
                result.add(concept);
            }
        }
        return List.copyOf(result);
    }

    /** The questionnaires for at least one of the concepts, in file order. */
    public static List<Questionnaire> applying(List<IArchimateConcept> concepts) {
        return get().stream().filter(q -> concepts.stream().anyMatch(q::appliesTo)).toList();
    }

    /** "Name", "Documentation", or the property name. */
    public static String label(String key) {
        return switch(key) {
            case NAME -> "Name";
            case DOCUMENTATION -> "Documentation";
            default -> key;
        };
    }

    /**
     * The concept's value for the property (its first one with that key), or null when it has none.
     * For $name and $documentation: the name and documentation (null when empty).
     */
    public static String valueOf(IArchimateConcept concept, String key) {
        if(NAME.equals(key) || DOCUMENTATION.equals(key)) {
            String value = NAME.equals(key) ? concept.getName() : concept.getDocumentation();
            return value == null || value.isEmpty() ? null : value;
        }
        for(IProperty property : concept.getProperties()) {
            if(key.equals(property.getKey())) {
                return property.getValue() == null ? "" : property.getValue();
            }
        }
        return null;
    }

    /**
     * The properties the answers set, in order: later answers win. A typed answer that is
     * empty changes nothing. chosen holds, per question number, the chosen Answer or the typed text.
     */
    public static Map<String, Change> changes(Questionnaire questionnaire, List<Integer> path, Map<Integer, Object> chosen) {
        Map<String, Change> changes = new LinkedHashMap<>();
        for(int n : path) {
            Question question = questionnaire.question(n);
            Object choice = chosen.get(n);
            if(question.typed()) {
                if(choice instanceof String text && !text.isBlank()) {
                    changes.remove(question.property());
                    changes.put(question.property(), new Change(question.property(), text.strip()));
                }
            }
            else if(choice instanceof Answer answer) {
                for(Change change : answer.changes()) {
                    changes.remove(change.key());
                    changes.put(change.key(), change);
                }
            }
        }
        return changes;
    }

    /** The answer whose properties the concept already has, or null: it is preselected. */
    public static Answer current(Question question, IArchimateConcept concept) {
        for(Answer answer : question.answers()) {
            if(!answer.changes().isEmpty() && answer.changes().stream().allMatch(c -> Objects.equals(valueOf(concept, c.key()), c.value()))) {
                return answer;
            }
        }
        return null;
    }

    /** Applies the changes to each concept, as one undoable step. Properties already right are left alone. */
    public static EditsCommand plan(String label, List<IArchimateConcept> concepts, List<Change> changes) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        for(IArchimateConcept concept : concepts) {
            for(Change change : changes) {
                if(NAME.equals(change.key()) || DOCUMENTATION.equals(change.key())) {
                    boolean name = NAME.equals(change.key());
                    String old = name ? concept.getName() : concept.getDocumentation();
                    String value = change.value() == null ? "" : change.value();
                    if(!value.equals(old == null ? "" : old)) {
                        edits.add(new EditsCommand.Edit(() -> set(concept, name, value), () -> set(concept, name, old)));
                    }
                    continue;
                }
                List<IProperty> same = concept.getProperties().stream().filter(p -> change.key().equals(p.getKey())).toList();
                if(change.value() == null) {
                    for(IProperty property : same) {
                        int[] at = {0}; // where it was, so undo puts it back in its place
                        edits.add(new EditsCommand.Edit(() -> {
                            at[0] = concept.getProperties().indexOf(property);
                            concept.getProperties().remove(property);
                        }, () -> concept.getProperties().add(Math.min(at[0], concept.getProperties().size()), property)));
                    }
                }
                else if(!same.isEmpty()) {
                    IProperty property = same.get(0);
                    String old = property.getValue();
                    if(!change.value().equals(old)) {
                        edits.add(new EditsCommand.Edit(() -> property.setValue(change.value()), () -> property.setValue(old)));
                    }
                }
                else {
                    IProperty property = IArchimateFactory.eINSTANCE.createProperty(change.key(), change.value());
                    edits.add(new EditsCommand.Edit(() -> concept.getProperties().add(property), () -> concept.getProperties().remove(property)));
                }
            }
        }
        return new EditsCommand(label, edits);
    }

    private static void set(IArchimateConcept concept, boolean name, String value) {
        if(name) {
            concept.setName(value);
        }
        else {
            concept.setDocumentation(value);
        }
    }
}
