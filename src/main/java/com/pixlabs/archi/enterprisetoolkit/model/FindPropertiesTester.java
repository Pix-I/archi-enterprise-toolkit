package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.core.expressions.PropertyTester;

import com.archimatetool.model.IArchimateConcept;

/**
 * Lets plugin.xml show Find my properties... only where it has questions:
 * {@code <test property="com.pixlabs.archi.enterprisetoolkit.hasQuestions"/>} is true for an
 * element or relationship (on a view or in the model tree) that a questionnaire in
 * find-my-properties.json is for.
 */
public class FindPropertiesTester extends PropertyTester {

    @Override
    public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
        if(!"hasQuestions".equals(property)) {
            return false;
        }
        IArchimateConcept concept = FindMyProperties.conceptOf(receiver);
        try {
            return concept != null && FindMyProperties.get().stream().anyMatch(q -> q.appliesTo(concept));
        }
        catch(RuntimeException ex) {
            return false;
        }
    }
}
