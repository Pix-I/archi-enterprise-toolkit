package com.pixlabs.archi.enterprisetoolkit;

import org.eclipse.core.expressions.PropertyTester;

/**
 * "featureEnabled": true when the feature named in args (its id, see {@link Features.Feature})
 * is switched on. Used in plugin.xml to hide the menu entries of switched-off features.
 * "admin": true when Admin is ticked in Preferences > Release ({@link Releases#isAdmin}).
 */
public class FeaturePropertyTester extends PropertyTester {

    @Override
    public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
        if("admin".equals(property)) {
            return Releases.isAdmin();
        }
        if(args == null || args.length == 0) {
            return true;
        }
        Features.Feature feature = Features.Feature.byId(String.valueOf(args[0]));
        return feature == null || Features.isEnabled(feature);
    }
}
