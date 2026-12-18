package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateModel;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.model.FindMyProperties.Questionnaire;

/**
 * Archi Toolbox > Find my properties... on elements and relationships (from the menu bar): asks the questions of config/model/properties/find-my-properties.json one at a time
 * (see {@link FindPropertiesDialog}), then sets the properties the answers give, as one step
 * that Edit > Undo reverts.
 */
public class FindPropertiesHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        List<IArchimateConcept> concepts = HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection selection
                ? FindMyProperties.conceptsOf(selection.toList()) : List.of();
        List<Questionnaire> questionnaires;
        try {
            questionnaires = FindMyProperties.applying(concepts);
        }
        catch(RuntimeException ex) {
            ILog.of(FindPropertiesHandler.class).error("Could not read the questions", ex);
            MessageDialog.openError(shell, FindPropertiesDialog.TITLE, ex.getMessage());
            return null;
        }
        if(questionnaires.isEmpty()) {
            MessageDialog.openInformation(shell, FindPropertiesDialog.TITLE,
                    "No questions are set up for the selected elements and relationships (config/model/properties/find-my-properties.json).");
            return null;
        }

        FindPropertiesDialog dialog = new FindPropertiesDialog(shell, concepts, questionnaires);
        if(dialog.open() != Window.OK || dialog.changes() == null || dialog.changes().isEmpty()) {
            return null;
        }
        Map<IArchimateModel, List<IArchimateConcept>> byModel = new LinkedHashMap<>();
        for(IArchimateConcept concept : dialog.targets()) {
            byModel.computeIfAbsent(concept.getArchimateModel(), m -> new ArrayList<>()).add(concept);
        }
        for(Map.Entry<IArchimateModel, List<IArchimateConcept>> entry : byModel.entrySet()) {
            EditsCommand command = FindMyProperties.plan("Find my properties", entry.getValue(), dialog.changes());
            if(!command.canExecute()) {
                continue;
            }
            if(entry.getKey().getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
        }
        return null;
    }
}
