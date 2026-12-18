package com.pixlabs.archi.enterprisetoolkit.model;

/**
 * Access channels with a specification: everything after the first "." of an access
 * channel value (config/model/set-values/access-channel.json's propertyName) specifies it, e.g.
 * customer.app and customer.web are the channel customer. The specification only counts
 * when it is asked for: a rule asking for "customer" matches customer, customer.app and
 * customer.web; a rule asking for "customer.app" matches only customer.app. Other
 * properties compare whole values.
 */
public final class Channels {

    private Channels() {
    }

    /** Whether the key is the access channel's property (case ignored). */
    public static boolean isChannel(String key) {
        String name = StatusProperty.accessChannel().propertyName();
        return key != null && name != null && !name.isBlank() && key.strip().equalsIgnoreCase(name.strip());
    }

    /** The channel of a value: the part before its first ".", stripped (customer.app → customer). */
    public static String channel(String value) {
        if(value == null) {
            return null;
        }
        String v = value.strip();
        int dot = v.indexOf('.');
        return dot < 0 ? v : v.substring(0, dot).strip();
    }

    /** Whether the value (one item) of the key's property matches the wanted value, case ignored. */
    public static boolean matches(String key, String actual, String wanted) {
        return matches(key, actual, wanted, true);
    }

    /**
     * Whether the element's value (a comma-separated list: one item is enough) matches the
     * wanted value (also a comma-separated list: any of its items), case ignored, with
     * access channel specifications. A value equal to the whole wanted text matches too.
     */
    public static boolean matchesAny(String key, String actual, String wanted) {
        if(actual == null || wanted == null) {
            return false;
        }
        if(actual.strip().equalsIgnoreCase(wanted.strip())) {
            return true;
        }
        for(String want : wanted.split(",")) {
            if(want.isBlank()) {
                continue;
            }
            for(String item : actual.split(",")) {
                if(matches(key, item, want)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** In a matching rule's value: fits an element or relationship that doesn't have the property (or has it empty). */
    public static final String DEFAULT = "default";

    /**
     * Whether a template's matching rule fits the properties of an element or relationship:
     * one of its values for the key (case ignored) matches the wanted value ({@link #matchesAny});
     * when it has no value for the key (or only empty ones), the wanted list must name "default".
     */
    public static boolean fitsRule(java.util.List<com.archimatetool.model.IProperty> properties, String key, String wanted) {
        boolean given = false;
        for(com.archimatetool.model.IProperty property : properties) {
            if((key.equalsIgnoreCase(property.getKey() == null ? "" : property.getKey().strip())
                    || PatternApply.isTechnologyStack(key) && PatternApply.isTechnologyStack(property.getKey())) && property.getValue() != null
                    && !property.getValue().isBlank()) {
                given = true;
                if(matchesAny(key, property.getValue(), wanted)) {
                    return true;
                }
            }
        }
        return !given && isDefault(wanted);
    }

    /** Whether the wanted value lists "default" (case ignored). */
    public static boolean isDefault(String wanted) {
        for(String want : (wanted == null ? "" : wanted).split(",")) {
            if(want.strip().equalsIgnoreCase(DEFAULT)) {
                return true;
            }
        }
        return false;
    }

    /** As {@link #matches(String, String, String)}, with case taken into account unless ignoreCase. */
    public static boolean matches(String key, String actual, String wanted, boolean ignoreCase) {
        if(actual == null || wanted == null) {
            return false;
        }
        String a = actual.strip();
        String w = wanted.strip();
        if(ignoreCase ? a.equalsIgnoreCase(w) : a.equals(w)) {
            return true;
        }
        if(w.contains(".") || !isChannel(key)) {
            return false; // the specification is asked for, or not an access channel
        }
        String c = channel(a);
        return ignoreCase ? c.equalsIgnoreCase(w) : c.equals(w);
    }
}
