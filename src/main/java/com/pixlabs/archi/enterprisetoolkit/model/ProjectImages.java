package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.gef.commands.CompoundCommand;

import com.archimatetool.editor.diagram.commands.DiagramCommandFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModelImage;
import com.archimatetool.model.IDiagramModelImageProvider;
import com.archimatetool.model.IProfile;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * Remove images from project: every Image figure on the model's views is deleted (with its
 * connections), and the image set on any other figure (element, group, note...) or on a
 * specialization is cleared. Archi saves only the images still in use, so the saved project
 * holds none afterwards. One undo step.
 */
public final class ProjectImages {

    /** What was found: the Image figures, and the figures and specializations showing an image. */
    public record Found(List<IDiagramModelImage> figures, List<IDiagramModelImageProvider> withImage, List<IProfile> profiles) {

        public boolean isEmpty() {
            return figures.isEmpty() && withImage.isEmpty() && profiles.isEmpty();
        }
    }

    private ProjectImages() {
    }

    public static Found find(IArchimateModel model) {
        List<IDiagramModelImage> figures = new ArrayList<>();
        List<IDiagramModelImageProvider> withImage = new ArrayList<>();
        for(var it = model.eAllContents(); it.hasNext();) {
            Object object = it.next();
            if(object instanceof IDiagramModelImage image) {
                figures.add(image);
            }
            else if(object instanceof IDiagramModelImageProvider provider && provider.getImagePath() != null) {
                withImage.add(provider);
            }
        }
        List<IProfile> profiles = new ArrayList<>();
        for(IProfile profile : model.getProfiles()) {
            if(profile.getImagePath() != null) {
                profiles.add(profile);
            }
        }
        return new Found(figures, withImage, profiles);
    }

    public static CompoundCommand command(Found found) {
        CompoundCommand command = new CompoundCommand("Remove images from project");
        List<EditsCommand.Edit> edits = new ArrayList<>();
        for(IDiagramModelImageProvider provider : found.withImage()) {
            String path = provider.getImagePath();
            edits.add(new EditsCommand.Edit(() -> provider.setImagePath(null), () -> provider.setImagePath(path)));
        }
        for(IProfile profile : found.profiles()) {
            String path = profile.getImagePath();
            edits.add(new EditsCommand.Edit(() -> profile.setImagePath(null), () -> profile.setImagePath(path)));
        }
        if(!edits.isEmpty()) {
            command.add(new EditsCommand("Clear images", edits));
        }
        for(IDiagramModelImage figure : found.figures()) {
            command.add(DiagramCommandFactory.createDeleteDiagramObjectCommand(figure));
        }
        return command;
    }
}
