package com.pixlabs.archi.enterprisetoolkit;

import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;

/** Reads a property of an element, relationship, view or note. */
public final class PropertyValues {

    private PropertyValues() {
    }

    /** The value of the first property with exactly that key (case and spaces count), or null when there is none. */
    public static String of(IProperties owner, String key) {
        for(IProperty property : owner.getProperties()) {
            if(key.equals(property.getKey())) {
                return property.getValue();
            }
        }
        return null;
    }
}
