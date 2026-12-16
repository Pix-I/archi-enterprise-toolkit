package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * The status of a template of the patterns project: its "status" property, one of invalid, new,
 * ready for review, validated and published. Invalid and new templates are not built into the
 * plugin; a template without a status counts as published (templates made before statuses). The
 * status is never a matching rule, and folders don't pass it on.
 */
public final class TemplateStatus {

    public static final String KEY = "status";
    public static final String INVALID = "invalid";
    public static final String NEW = "new";
    public static final String READY = "ready for review";
    public static final String VALIDATED = "validated";
    public static final String PUBLISHED = "published";
    /** The statuses, in order. */
    public static final List<String> VALUES = List.of(INVALID, NEW, READY, VALIDATED, PUBLISHED);

    private TemplateStatus() {
    }

    /** The status written on the template (lower case), or null when it has none. */
    public static String of(IProperties owner) {
        for(IProperty property : owner.getProperties()) {
            if(KEY.equalsIgnoreCase(String.valueOf(property.getKey()).strip())) {
                return property.getValue() == null ? "" : property.getValue().strip().toLowerCase(Locale.ROOT);
            }
        }
        return null;
    }

    /** The status as shown: none counts as published; an unknown value is shown as it is. */
    public static String shown(IProperties owner) {
        String status = of(owner);
        return status == null ? PUBLISHED : status;
    }

    /** Whether the build puts a template of this status (null: none) into the plugin. */
    public static boolean isBuilt(String status) {
        return status == null || List.of(READY, VALIDATED, PUBLISHED).contains(status);
    }

    /** Whether a property key is the status (never a matching rule). */
    public static boolean isKey(String key) {
        return key != null && KEY.equalsIgnoreCase(key.strip());
    }

    /** The edits giving the templates the status (replacing theirs), or removing it (null). */
    public static List<EditsCommand.Edit> editsFor(List<? extends IProperties> owners, String status) {
        List<EditsCommand.Edit> edits = new ArrayList<>();
        for(IProperties owner : owners) {
            List<IProperty> existing = owner.getProperties().stream().filter(p -> isKey(p.getKey())).toList();
            if(status == null ? existing.isEmpty()
                    : existing.size() == 1 && status.equals(existing.get(0).getValue()) && KEY.equals(existing.get(0).getKey())) {
                continue;
            }
            List<IProperty> before = List.copyOf(owner.getProperties());
            List<IProperty> after = new ArrayList<>(before);
            int at = existing.isEmpty() ? after.size() : after.indexOf(existing.get(0));
            after.removeAll(existing);
            if(status != null) {
                // just after "template" when it has none yet
                if(existing.isEmpty()) {
                    for(int i = 0; i < after.size(); i++) {
                        if("template".equalsIgnoreCase(String.valueOf(after.get(i).getKey()).strip())) {
                            at = i + 1;
                            break;
                        }
                    }
                }
                after.add(Math.min(at, after.size()), IArchimateFactory.eINSTANCE.createProperty(KEY, status));
            }
            edits.add(new EditsCommand.Edit(
                    () -> { owner.getProperties().clear(); owner.getProperties().addAll(after); },
                    () -> { owner.getProperties().clear(); owner.getProperties().addAll(before); }));
        }
        return edits;
    }
}
