package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.core.expressions.PropertyTester;

/**
 * Lets plugin.xml show the Set vital submenu only for the allowed element types:
 * {@code <test property="com.pixlabs.archi.enterprisetoolkit.vitalApplicable"/>}
 * is true for an element (on a view or in the model tree) whose type is listed in vital.json.
 */
public class VitalPropertyTester extends PropertyTester {

    @Override
    public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
        return "vitalApplicable".equals(property) && Vital.get().elementOf(receiver) != null;
    }
}
