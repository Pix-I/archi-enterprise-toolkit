package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.gef.EditPart;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IGrouping;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * The kind of template ("template" property) of the views, groupings and folders of the template
 * project (patterns.archimate), for the right-click Template menu, and the properties a view or
 * folder takes from the folders holding it, as the build reads them: those of each folder from
 * its own up to the nearest one with a valid "template" (that one included), the nearest
 * folder's value winning for a key.
 */
public final class TemplateKind {

    /** The kinds, in menu order, with their labels. */
    public static final Map<String, String> KINDS = kinds();

    private static Map<String, String> kinds() {
        Map<String, String> kinds = new LinkedHashMap<>();
        kinds.put(TemplateViews.PATTERN, "Technical pattern");
        kinds.put(TemplateViews.APPLICATION_PATTERN, "Application pattern");
        kinds.put(TemplateViews.STACK, "Technology stack");
        kinds.put(TemplateViews.VIEW, "View template");
        kinds.put(TemplateViews.RULE, "Validation rule");
        return java.util.Collections.unmodifiableMap(kinds);
    }

    private TemplateKind() {
    }

    /**
     * What the Template menu acts on for a selected item: a view (in the model tree, or its
     * background), a grouping (in the tree, or its figure) or a folder of the Views folder, of the
     * template project; else null.
     */
    public static IProperties targetOf(Object item) {
        Object object = item instanceof EditPart part ? part.getModel() : item;
        if(object instanceof IDiagramModelArchimateObject figure) {
            object = figure.getArchimateElement();
        }
        boolean fits = object instanceof IArchimateDiagramModel || object instanceof IGrouping
                || (object instanceof IFolder folder && underViews(folder));
        return fits && TemplateViews.isTemplateProject(TemplateViews.modelOf(object)) ? (IProperties)object : null;
    }

    /** The kinds a target can have: a grouping can't be a view template. */
    public static List<String> kindsFor(IProperties target) {
        List<String> kinds = new ArrayList<>(KINDS.keySet());
        if(target instanceof IGrouping) {
            kinds.remove(TemplateViews.VIEW);
        }
        return kinds;
    }

    /** Whether a "template" value is one of the kinds (or the older "pattern"). */
    public static boolean isValid(String value) {
        String v = normalize(value);
        return KINDS.containsKey(v) || TemplateViews.LEGACY_PATTERN.equals(v);
    }

    /** The value of the object's own "template" property, lower case, or null. */
    public static String own(IProperties target) {
        String value = TemplateViews.ownTemplate(target);
        return value == null ? null : normalize(value);
    }

    /** The kind a view or folder takes from the folders holding it (lower case), or null. */
    public static String inheritedKind(EObject node) {
        IProperty property = inherited(node).get("template");
        return property == null ? null : normalize(property.getValue());
    }

    /**
     * The properties a view or folder takes from the folders holding it, by key in lower case, in
     * the folders' order (outermost first): empty when no folder above has a "template" property,
     * or when the nearest one's is not valid.
     */
    public static Map<String, IProperty> inherited(EObject node) {
        List<IFolder> chain = new ArrayList<>(); // nearest first
        IFolder from = null;
        for(EObject at = node == null ? null : node.eContainer(); at instanceof IFolder folder; at = folder.eContainer()) {
            chain.add(folder);
            if(TemplateViews.ownTemplate(folder) != null) {
                from = folder;
                break;
            }
        }
        if(from == null || !isValid(TemplateViews.ownTemplate(from)) || countTemplates(from) != 1) {
            return Map.of();
        }
        Map<String, IProperty> result = new LinkedHashMap<>();
        for(int i = chain.size() - 1; i >= 0; i--) { // outermost first, the nearest overriding
            Map<String, IProperty> own = new LinkedHashMap<>(); // the first of a key in a folder counts
            for(IProperty property : chain.get(i).getProperties()) {
                String key = normalize(property.getKey());
                if(!key.isEmpty() && !TemplateStatus.isKey(key)) { // the status is never passed on
                    own.putIfAbsent(key, property);
                }
            }
            own.forEach((key, property) -> {
                result.remove(key); // in the order of the folder giving it
                result.put(key, property);
            });
        }
        return result;
    }

    private static int countTemplates(IProperties object) {
        return (int)object.getProperties().stream().filter(p -> "template".equals(normalize(p.getKey()))).count();
    }

    /**
     * The edits giving the targets the kind (replacing their "template" properties with one), or
     * removing it (kind null).
     */
    public static List<EditsCommand.Edit> editsFor(List<IProperties> targets, String kind) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        for(IProperties target : targets) {
            List<IProperty> existing = target.getProperties().stream().filter(p -> "template".equals(normalize(p.getKey()))).toList();
            if(kind == null ? existing.isEmpty()
                    : existing.size() == 1 && kind.equals(normalize(existing.get(0).getValue())) && "template".equals(existing.get(0).getKey())) {
                continue; // already so
            }
            List<IProperty> before = List.copyOf(target.getProperties());
            List<IProperty> after = new ArrayList<>(before);
            int at = existing.isEmpty() ? after.size() : after.indexOf(existing.get(0));
            after.removeAll(existing);
            if(kind != null) {
                after.add(Math.min(at, after.size()), IArchimateFactory.eINSTANCE.createProperty("template", kind));
            }
            edits.add(new EditsCommand.Edit(
                    () -> { target.getProperties().clear(); target.getProperties().addAll(after); },
                    () -> { target.getProperties().clear(); target.getProperties().addAll(before); }));
        }
        return edits;
    }

    private static boolean underViews(IFolder folder) {
        for(EObject at = folder; at instanceof IFolder f; at = f.eContainer()) {
            if(f.getType() == FolderType.DIAGRAMS) {
                return true;
            }
        }
        return false;
    }

    static String normalize(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
    }
}
