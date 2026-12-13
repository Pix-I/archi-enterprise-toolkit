package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.core.expressions.PropertyTester;

/**
 * Lets plugin.xml show the Set status submenu only for elements it applies to:
 * {@code <test property="com.pixlabs.archi.enterprisetoolkit.statusApplicable"/>}
 * is true for an element or relationship (on a view or in the model tree) of a type
 * listed in status.json (or of any type when none are listed); "accessChannelApplicable"
 * does the same for Set access channel (access-channel.json).
 */
public class StatusPropertyTester extends PropertyTester {

    @Override
    public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
        return switch(property) {
            case "statusApplicable" -> StatusProperty.get().elementOf(receiver) != null;
            case "accessChannelApplicable" -> StatusProperty.accessChannel().elementOf(receiver) != null;
            case "inViewsFolder" -> NewTypedView.viewsFolderOf(receiver) != null;
            default -> false;
        };
    }
}
