package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CompoundCommand;

import com.archimatetool.editor.views.tree.commands.NewDiagramCommand;
import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;

/**
 * New > (diagram type) in the model tree: an ArchiMate view named after the diagram type,
 * with its diagramType property, and the frame of the type's view template (template = view
 * in the patterns model) drawn on it. Added like Archi's New > ArchiMate View (selected, its
 * name edited in place); one undo step.
 */
final class NewTypedView {

    private NewTypedView() {
    }

    /** The folder of the Views folder (or a folder in it) the item is or is in, or null when it is not under Views. */
    static IFolder viewsFolderOf(Object item) {
        EObject at = item instanceof IFolder folder ? folder
                : item instanceof IArchimateDiagramModel view ? view.eContainer() : null;
        for(EObject f = at; f instanceof IFolder folder; f = f.eContainer()) {
            if(folder.getType() == FolderType.DIAGRAMS) {
                return (IFolder)at;
            }
        }
        return null;
    }

    /** What the command adds: the view (not in the model yet) and the model edits its frame needs. */
    record Planned(IArchimateDiagramModel view, List<EditsCommand.Edit> frameEdits) {
    }

    /** The new view of the diagram type, framed by its view template when it has one. */
    static Planned plan(IArchimateModel model, String diagramType, IArchimateDiagramModel template) {
        IArchimateDiagramModel view = IArchimateFactory.eINSTANCE.createArchimateDiagramModel();
        view.setName(diagramType);
        view.getProperties().add(IArchimateFactory.eINSTANCE.createProperty(DiagramTypes.PROPERTY, diagramType));
        List<EditsCommand.Edit> edits = template == null ? List.of() : ViewTemplateApply.frame(view, template, model);
        return new Planned(view, edits);
    }

    /** The command adding the planned view to the folder: the frame's elements first, then the view, as Archi adds a new view. */
    static Command command(IFolder folder, Planned planned) {
        CompoundCommand command = new CompoundCommand("New " + planned.view().getName());
        if(!planned.frameEdits().isEmpty()) {
            command.add(new EditsCommand("New " + planned.view().getName(), planned.frameEdits()));
        }
        command.add(new NewDiagramCommand(folder, planned.view(), "New " + planned.view().getName()));
        return command;
    }
}
