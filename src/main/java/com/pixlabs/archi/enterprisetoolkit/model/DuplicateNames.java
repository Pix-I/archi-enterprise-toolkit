package com.pixlabs.archi.enterprisetoolkit.model;

import java.beans.PropertyChangeEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.emf.common.notify.Notification;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.gef.commands.CommandStackEvent;
import org.eclipse.gef.commands.CommandStackEventListener;
import org.eclipse.swt.widgets.Display;

import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.editor.ui.ArchiLabelProvider;
import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IProperty;
import com.archimatetool.model.util.IModelContentListener;
import com.pixlabs.archi.enterprisetoolkit.Features;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Finds elements of the same type with the same name, and merges them.
 * <p>
 * Another element of the same type is a possible duplicate when:
 * <ul>
 * <li>its name is the same (ignoring case and extra spaces);</li>
 * <li>this name has text in brackets, e.g. "Customer Relationship Management (CRM)",
 * and the other name contains that text as a whole word, e.g. "CRM";</li>
 * <li>or the other way round: the other name has text in brackets that is this name.</li>
 * </ul>
 * Text in curly brackets is left out of these comparisons: "Payments {v2}" is the same
 * name as "Payments".
 * When an element is renamed (and the rename is not an undo or redo), the user is
 * asked whether to merge it into the duplicate. Merging is one undoable command.
 */
public final class DuplicateNames {

    /** Text inside { }, left out when names are compared. */
    private static final Pattern CURLY = Pattern.compile("\\{[^{}]*\\}");

    /** Text inside ( ) or [ ]. */
    private static final Pattern BRACKETS = Pattern.compile("\\(([^()]*)\\)|\\[([^\\[\\]]*)\\]");

    /** Elements renamed by the command being executed; checked once it has run. */
    private static final Set<IArchimateElement> RENAMED = new LinkedHashSet<>();

    private static final Map<CommandStack, Boolean> HOOKED = Collections.synchronizedMap(new WeakHashMap<>());

    private static final IModelContentListener LISTENER = DuplicateNames::notifyChanged;

    private static final CommandStackEventListener STACK_LISTENER = DuplicateNames::stackChanged;

    private DuplicateNames() {
    }

    // ---------------------------------------------------------------- matching

    /** Possible duplicates of the element in its model: same name first, then bracket matches. */
    public static List<IArchimateElement> duplicatesOf(IArchimateElement element) {
        IArchimateModel model = element.getArchimateModel();
        if(model == null) {
            return List.of();
        }
        List<IArchimateElement> all = new ArrayList<>();
        for(var it = model.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IArchimateElement other) {
                all.add(other);
            }
        }
        return duplicatesOf(element, all);
    }

    /** Possible duplicates of the element among the candidates (e.g. the selected elements). */
    public static List<IArchimateElement> duplicatesOf(IArchimateElement element, Collection<IArchimateElement> candidates) {
        String name = comparable(element.getName());
        if(element.getArchimateModel() == null || name.isEmpty()) {
            return List.of();
        }
        List<IArchimateElement> same = new ArrayList<>();
        List<IArchimateElement> related = new ArrayList<>();
        for(IArchimateElement other : candidates) {
            if(other == element || other.getArchimateModel() != element.getArchimateModel()) {
                continue;
            }
            Match match = match(element, other);
            if(match == Match.SAME_NAME) {
                same.add(other);
            }
            else if(match == Match.BRACKETS) {
                related.add(other);
            }
        }
        same.addAll(related);
        return same;
    }

    /** How two elements' names match (they must also be of the same type). */
    public enum Match {
        NONE, SAME_NAME, BRACKETS
    }

    /** Whether other could be a duplicate of element, in any model: same type and a matching name. */
    public static Match match(IArchimateElement element, IArchimateElement other) {
        if(other.eClass() != element.eClass()) {
            return Match.NONE;
        }
        String name = comparable(element.getName());
        String otherName = comparable(other.getName());
        if(name.isEmpty() || otherName.isEmpty()) {
            return Match.NONE;
        }
        if(otherName.equals(name)) {
            return Match.SAME_NAME;
        }
        // a component and the one Migrate made from it share the text in brackets of their names
        if(Migrate.related(element, other)) {
            return Match.NONE;
        }
        if(bracketed(element.getName()).stream().anyMatch(b -> containsWord(otherName, b))
                || bracketed(other.getName()).contains(name)) {
            return Match.BRACKETS;
        }
        return Match.NONE;
    }

    /** "Customer Relationship Management (CRM) [Sales]" -> ["crm", "sales"] */
    static List<String> bracketed(String name) {
        List<String> result = new ArrayList<>();
        if(name != null) {
            Matcher matcher = BRACKETS.matcher(CURLY.matcher(name).replaceAll(" "));
            while(matcher.find()) {
                String inside = normalise(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
                if(!inside.isEmpty()) {
                    result.add(inside);
                }
            }
        }
        return result;
    }

    /** The name as compared for duplicates: normalised, without the text in { }. */
    static String comparable(String name) {
        return name == null ? "" : normalise(CURLY.matcher(name).replaceAll(" "));
    }

    /** The key of an element of that type and name, for finding the one already in a model: type/normalised name. */
    static String key(EClass type, String name) {
        return type.getName() + "/" + normalise(name);
    }

    static String normalise(String name) {
        return name == null ? "" : name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /** True when text contains word as a whole word (not inside a longer word). */
    static boolean containsWord(String text, String word) {
        return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(word) + "(?![\\p{L}\\p{N}])").matcher(text).find();
    }

    // ---------------------------------------------------------------- merging

    /**
     * The edits that merge duplicate into keep: relationships and view appearances
     * move to keep, properties keep does not have are copied, documentation is
     * appended, and duplicate is deleted. Relationships between the two are deleted
     * (they would connect keep to itself).
     */
    static List<EditsCommand.Edit> mergeEdits(IArchimateElement duplicate, IArchimateElement keep) {
        return mergeEdits(duplicate, keep, false);
    }

    /**
     * As {@link #mergeEdits(IArchimateElement, IArchimateElement)}; with combine, a
     * relationship that keep already has (see {@link #sameRelationship}) is not moved
     * but combined with keep's: its lines on views, the properties keep's does not
     * have, its documentation (and its name, if keep's has none) go to keep's, and it
     * is deleted.
     */
    static List<EditsCommand.Edit> mergeEdits(IArchimateElement duplicate, IArchimateElement keep, boolean combine) {
        List<EditsCommand.Edit> edits = new ArrayList<>();

        Set<IArchimateRelationship> relationships = new LinkedHashSet<>(duplicate.getSourceRelationships());
        relationships.addAll(duplicate.getTargetRelationships());
        Set<IArchimateRelationship> removed = new LinkedHashSet<>();
        for(IArchimateRelationship relationship : relationships) {
            IArchimateConcept source = relationship.getSource();
            IArchimateConcept target = relationship.getTarget();
            IArchimateConcept newSource = source == duplicate ? keep : source;
            IArchimateConcept newTarget = target == duplicate ? keep : target;
            IArchimateRelationship existing = combine ? sameRelationship(relationship, newSource, newTarget, removed) : null;
            if(newSource == keep && newTarget == keep) {
                removed.add(relationship);
                deleteRelationship(relationship, edits);
            }
            else if(existing != null) {
                removed.add(relationship);
                combineRelationship(relationship, existing, edits);
            }
            else {
                edits.add(new EditsCommand.Edit(() -> relationship.connect(newSource, newTarget), () -> relationship.connect(source, target)));
            }
        }

        for(IDiagramModelArchimateComponent component : List.copyOf(duplicate.getReferencingDiagramComponents())) {
            if(component instanceof IDiagramModelArchimateObject object) {
                edits.add(new EditsCommand.Edit(() -> object.setArchimateElement(keep), () -> object.setArchimateElement(duplicate)));
            }
        }

        copyMissingProperties(duplicate, keep, edits);
        appendDocumentation(duplicate, keep, edits);
        removeFromFolder(duplicate, edits);
        return edits;
    }

    /** How many of duplicate's relationships keep already has (what "combine" would combine). */
    static int sameRelationships(IArchimateElement duplicate, IArchimateElement keep) {
        Set<IArchimateRelationship> relationships = new LinkedHashSet<>(duplicate.getSourceRelationships());
        relationships.addAll(duplicate.getTargetRelationships());
        Set<IArchimateRelationship> used = new LinkedHashSet<>();
        int count = 0;
        for(IArchimateRelationship relationship : relationships) {
            IArchimateConcept newSource = relationship.getSource() == duplicate ? keep : relationship.getSource();
            IArchimateConcept newTarget = relationship.getTarget() == duplicate ? keep : relationship.getTarget();
            if(!(newSource == keep && newTarget == keep) && sameRelationship(relationship, newSource, newTarget, used) != null) {
                used.add(relationship);
                count++;
            }
        }
        return count;
    }

    /**
     * Another relationship of the same type (and the same access type, strength, direction...)
     * from source to target, whose name is the same or empty on one side; null if none.
     * A relationship with the same name wins over one with an empty name.
     */
    static IArchimateRelationship sameRelationship(IArchimateRelationship relationship, IArchimateConcept source,
            IArchimateConcept target, Collection<IArchimateRelationship> excluded) {
        String name = normalise(relationship.getName());
        IArchimateRelationship unnamed = null;
        for(IArchimateRelationship other : source.getSourceRelationships()) {
            if(other == relationship || excluded.contains(other) || other.eClass() != relationship.eClass()
                    || other.getTarget() != target || !sameValues(relationship, other)) {
                continue;
            }
            String otherName = normalise(other.getName());
            if(otherName.equals(name)) {
                return other;
            }
            if(unnamed == null && (name.isEmpty() || otherName.isEmpty())) {
                unnamed = other;
            }
        }
        return unnamed;
    }

    /** The same values for the relationship's own attributes (access type, strength, directed), not id, name or documentation. */
    private static boolean sameValues(IArchimateRelationship a, IArchimateRelationship b) {
        for(org.eclipse.emf.ecore.EAttribute attribute : a.eClass().getEAllAttributes()) {
            if(attribute == IArchimatePackage.Literals.IDENTIFIER__ID || attribute == IArchimatePackage.Literals.NAMEABLE__NAME
                    || attribute == IArchimatePackage.Literals.DOCUMENTABLE__DOCUMENTATION || attribute.isDerived() || attribute.isTransient()) {
                continue;
            }
            if(!java.util.Objects.equals(a.eGet(attribute), b.eGet(attribute))) {
                return false;
            }
        }
        return true;
    }

    /** Moves the relationship's lines on views, properties, documentation and links to existing, then deletes it. */
    private static void combineRelationship(IArchimateRelationship relationship, IArchimateRelationship existing, List<EditsCommand.Edit> edits) {
        for(IDiagramModelArchimateComponent component : List.copyOf(relationship.getReferencingDiagramComponents())) {
            if(component instanceof IDiagramModelArchimateConnection connection) {
                edits.add(new EditsCommand.Edit(() -> connection.setArchimateRelationship(existing),
                        () -> connection.setArchimateRelationship(relationship)));
            }
        }
        // Relationships to or from this relationship (e.g. an association to it) move to existing
        Set<IArchimateRelationship> attached = new LinkedHashSet<>(relationship.getSourceRelationships());
        attached.addAll(relationship.getTargetRelationships());
        for(IArchimateRelationship other : attached) {
            IArchimateConcept[] ends = new IArchimateConcept[2];
            edits.add(new EditsCommand.Edit(() -> {
                ends[0] = other.getSource();
                ends[1] = other.getTarget();
                other.connect(ends[0] == relationship ? existing : ends[0], ends[1] == relationship ? existing : ends[1]);
            }, () -> other.connect(ends[0], ends[1])));
        }
        String name = relationship.getName() == null ? "" : relationship.getName();
        String existingName = existing.getName() == null ? "" : existing.getName();
        if(existingName.isBlank() && !name.isBlank()) {
            edits.add(new EditsCommand.Edit(() -> existing.setName(name), () -> existing.setName(existingName)));
        }
        copyMissingProperties(relationship, existing, edits);
        appendDocumentation(relationship, existing, edits);
        edits.add(new EditsCommand.Edit(relationship::disconnect, relationship::reconnect));
        removeFromFolder(relationship, edits);
    }

    private static void copyMissingProperties(IArchimateConcept from, IArchimateConcept to, List<EditsCommand.Edit> edits) {
        for(IProperty property : from.getProperties()) {
            boolean has = to.getProperties().stream().anyMatch(p -> p.getKey() != null && p.getKey().equals(property.getKey()));
            if(!has) {
                IProperty copy = IArchimateFactory.eINSTANCE.createProperty(property.getKey(), property.getValue());
                edits.add(new EditsCommand.Edit(() -> to.getProperties().add(copy), () -> to.getProperties().remove(copy)));
            }
        }
    }

    private static void appendDocumentation(IArchimateConcept from, IArchimateConcept to, List<EditsCommand.Edit> edits) {
        String documentation = from.getDocumentation() == null ? "" : from.getDocumentation().strip();
        String toDocumentation = to.getDocumentation() == null ? "" : to.getDocumentation();
        if(!documentation.isEmpty() && !toDocumentation.contains(documentation)) {
            String merged = toDocumentation.isBlank() ? documentation : toDocumentation.stripTrailing() + "\n\n" + documentation;
            edits.add(new EditsCommand.Edit(() -> to.setDocumentation(merged), () -> to.setDocumentation(toDocumentation)));
        }
    }

    private static void deleteRelationship(IArchimateRelationship relationship, List<EditsCommand.Edit> edits) {
        for(IDiagramModelArchimateComponent component : List.copyOf(relationship.getReferencingDiagramComponents())) {
            if(component instanceof IDiagramModelArchimateConnection connection) {
                edits.add(new EditsCommand.Edit(connection::disconnect, connection::reconnect));
            }
        }
        edits.add(new EditsCommand.Edit(relationship::disconnect, relationship::reconnect));
        removeFromFolder(relationship, edits);
    }

    private static void removeFromFolder(IArchimateConcept concept, List<EditsCommand.Edit> edits) {
        if(concept.eContainer() instanceof IFolder folder) {
            int[] index = new int[1];
            edits.add(new EditsCommand.Edit(() -> {
                index[0] = folder.getElements().indexOf(concept);
                folder.getElements().remove(concept);
            }, () -> folder.getElements().add(Math.min(index[0], folder.getElements().size()), concept)));
        }
    }

    /** Runs the merge as one undoable command on the model's command stack. */
    static void merge(IArchimateElement duplicate, IArchimateElement keep) {
        merge(duplicate, keep, false);
    }

    /** Runs the merge as one undoable command; with combine, relationships keep already has are combined. */
    static void merge(IArchimateElement duplicate, IArchimateElement keep, boolean combine) {
        CommandStack stack = (CommandStack)keep.getArchimateModel().getAdapter(CommandStack.class);
        EditsCommand command = new EditsCommand("Merge \"" + duplicate.getName() + "\" into \"" + keep.getName() + "\"",
                mergeEdits(duplicate, keep, combine));
        if(stack != null) {
            stack.execute(command);
        }
        else {
            command.execute();
        }
    }

    // ---------------------------------------------------------------- watching renames

    /** Starts watching renames in open and future models. Call on the UI thread. */
    public static void install() {
        IEditorModelManager.INSTANCE.addPropertyChangeListener(DuplicateNames::modelManagerChanged);
        for(IArchimateModel model : IEditorModelManager.INSTANCE.getModels()) {
            watch(model);
        }
    }

    private static void modelManagerChanged(PropertyChangeEvent event) {
        String name = event.getPropertyName();
        if((IEditorModelManager.PROPERTY_MODEL_CREATED.equals(name)
                || IEditorModelManager.PROPERTY_MODEL_OPENED.equals(name)
                || IEditorModelManager.PROPERTY_MODEL_LOADED.equals(name))
                && event.getNewValue() instanceof IArchimateModel model) {
            watch(model);
        }
    }

    private static void watch(IArchimateModel model) {
        model.removeModelContentListener(LISTENER);
        model.addModelContentListener(LISTENER);
    }

    private static void notifyChanged(Notification notification) {
        if(!Features.isEnabled(Features.Feature.DUPLICATE_NAMES)) {
            return; // switched off in the Features window
        }
        if(notification.getEventType() == Notification.SET
                && notification.getFeature() == IArchimatePackage.Literals.NAMEABLE__NAME
                && notification.getNotifier() instanceof IArchimateElement element
                && element.getArchimateModel() != null
                && !skipped(element)
                && element.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            // The command stack may not exist when the model is first watched: hook it on first use
            if(HOOKED.putIfAbsent(stack, Boolean.TRUE) == null) {
                stack.addCommandStackEventListener(STACK_LISTENER);
            }
            RENAMED.add(element);
        }
    }

    /**
     * No merge offer for application layer elements of the template project (patterns.archimate):
     * its templates repeat {source}, {target} and the like on purpose.
     */
    static boolean skipped(IArchimateElement element) {
        return element instanceof com.archimatetool.model.IApplicationElement && TemplateViews.isTemplateProject(element.getArchimateModel());
    }

    private static void stackChanged(CommandStackEvent event) {
        int detail = event.getDetail();
        if(detail == CommandStack.PRE_EXECUTE || detail == CommandStack.PRE_UNDO || detail == CommandStack.PRE_REDO
                || detail == CommandStack.POST_UNDO || detail == CommandStack.POST_REDO) {
            RENAMED.clear(); // only renames the user just made count, not undo or redo
        }
        else if(detail == CommandStack.POST_EXECUTE && !RENAMED.isEmpty()) {
            List<IArchimateElement> renamed = List.copyOf(RENAMED);
            RENAMED.clear();
            Display display = Display.getCurrent();
            if(display == null) {
                return; // not on the UI thread (e.g. a script): don't ask
            }
            display.asyncExec(() -> {
                for(IArchimateElement element : renamed) {
                    askToMerge(element);
                }
            });
        }
    }

    /** Asks whether to merge the element into a duplicate, if it has one. Returns the element kept, or null. */
    static IArchimateElement askToMerge(IArchimateElement element) {
        if(element.getArchimateModel() == null || isDefaultName(element) || !Features.isEnabled(Features.Feature.DUPLICATE_NAMES)) {
            return null;
        }
        List<IArchimateElement> duplicates = duplicatesOf(element);
        if(duplicates.isEmpty()) {
            return null;
        }
        MergeDialog.Choice choice = MergeDialog.ask(Display.getCurrent().getActiveShell(), element, duplicates);
        if(choice == null) {
            return null;
        }
        merge(element, choice.keep(), choice.combineRelationships());
        return choice.keep();
    }

    /** A new element still has Archi's default name ("Application Component"): not worth asking about. */
    private static boolean isDefaultName(IArchimateElement element) {
        return normalise(element.getName()).equals(normalise(ArchiLabelProvider.INSTANCE.getDefaultName(element.eClass())));
    }
}
