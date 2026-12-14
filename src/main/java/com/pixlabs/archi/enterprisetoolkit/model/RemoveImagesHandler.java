package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.gef.commands.CompoundCommand;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateModel;

/** Archi Toolbox > Remove images from project: the whole model's Image figures and images, after asking. */
public class RemoveImagesHandler extends AbstractHandler {

    static final String TITLE = "Remove images from project";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        IArchimateModel model = RemoveUnusedHandler.model(HandlerUtil.getCurrentSelection(event));
        if(model == null) {
            MessageDialog.openInformation(shell, TITLE, "Select a model, or something in it.");
            return null;
        }
        ProjectImages.Found found = ProjectImages.find(model);
        if(found.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "\"" + model.getName() + "\" has no images: nothing to remove.");
            return null;
        }
        StringBuilder list = new StringBuilder();
        if(!found.figures().isEmpty()) {
            list.append("\n- ").append(count(found.figures().size(), "Image figure")).append(" on views, deleted with their connections");
        }
        if(!found.withImage().isEmpty()) {
            list.append("\n- ").append(count(found.withImage().size(), "figure")).append(" showing an image (elements, groups, notes...), whose image is cleared");
        }
        if(!found.profiles().isEmpty()) {
            list.append("\n- ").append(count(found.profiles().size(), "specialization")).append(" with an image, whose image is cleared");
        }
        String text = "Remove the images of \"" + model.getName() + "\":" + list + "\n\n"
                + "Markers set as images (such as Set vital's heart) are cleared too. "
                + "Once the model is saved, its file no longer holds the images. Edit > Undo puts everything back.";
        if(!MessageDialog.openConfirm(shell, TITLE, text)) {
            return null;
        }
        CompoundCommand command = ProjectImages.command(found);
        if(model.getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(command);
        }
        else {
            command.execute();
        }
        return null;
    }

    private static String count(int n, String noun) {
        return n + " " + noun + (n == 1 ? "" : "s");
    }
}
