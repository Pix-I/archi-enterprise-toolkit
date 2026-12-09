package com.pixlabs.archi.enterprisetoolkit.connectors;

import org.eclipse.core.expressions.PropertyTester;

/**
 * "swaggerImportable": true for an application interface, on a view or in the model
 * tree. Shows "Import Swagger" in the Archi Toolbox submenu only for those.
 */
public class SwaggerPropertyTester extends PropertyTester {

    @Override
    public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
        return ImportSwaggerHandler.interfaceOf(receiver) != null;
    }
}
