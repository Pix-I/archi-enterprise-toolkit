package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.EditPart;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.window.Window;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.diagram.IDiagramModelEditor;
import com.archimatetool.editor.ui.services.EditorManager;
import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateModelObject;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.model.DiagramTypes.DiagramType;
import com.pixlabs.archi.enterprisetoolkit.model.DiagramTypes.Generation;

/**
 * Archi Toolbox > Generate > (diagram type): creates a view of that diagram type in a
 * folder the user chooses. When a view is selected (or open) and a rule of
 * config/model/views/generate/ generates the type from that view's type, the new view is built
 * from it (see {@link ViewGenerator}), copying only the selected figures when some are
 * selected on the open view; otherwise it is empty. One undoable step.
 */
public class GenerateHandler extends AbstractHandler {

    /** The diagram type's name, set by the Generate submenu items. */
    public static final String DIAGRAM_TYPE_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.generate.diagramType";

    static final String TITLE = "Generate";

    /**
     * Where Generate was asked from: the model, the selected or open view (or null), the
     * selected folder (or null), and the figures selected on the open view (or none).
     */
    record Context(IArchimateModel model, IArchimateDiagramModel source, IFolder folder, Set<IDiagramModelObject> selected) {
    }

    /** The context of a selection in the model tree, or of the diagram editor that is the part. */
    static Context context(IWorkbenchPart part, ISelection selection) {
        IArchimateModel model = null;
        IArchimateDiagramModel source = null;
        IFolder folder = null;
        Set<IDiagramModelObject> selected = new LinkedHashSet<>();
        if(selection instanceof IStructuredSelection structured && !structured.isEmpty()) {
            for(Object item : structured.toList()) {
                Object object = item instanceof EditPart editPart ? editPart.getModel() : item;
                if(object instanceof IArchimateModel m) {
                    model = model == null ? m : model;
                }
                else if(object instanceof IArchimateModelObject o && o.getArchimateModel() != null) {
                    model = model == null ? o.getArchimateModel() : model;
                }
                if(object instanceof IFolder f && folder == null) {
                    folder = f;
                }
                if(item instanceof EditPart && object instanceof IDiagramModelObject figure) {
                    selected.add(figure);
                }
            }
            if(structured.size() == 1 && structured.getFirstElement() instanceof IArchimateDiagramModel view) {
                source = view;
            }
        }
        if(source == null && part instanceof IDiagramModelEditor editor && editor.getModel() instanceof IArchimateDiagramModel view) {
            source = view;
            model = view.getArchimateModel();
        }
        final IArchimateDiagramModel on = source;
        selected.removeIf(figure -> on == null || figure.getDiagramModel() != on);
        return model == null ? null : new Context(model, source, folder, selected);
    }

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        DiagramTypes types;
        try {
            types = DiagramTypes.get();
        }
        catch(Exception ex) {
            ILog.of(GenerateHandler.class).error("Could not read the diagram types", ex);
            MessageDialog.openError(shell, TITLE, "Could not read the diagram types:\n" + ex.getMessage());
            return null;
        }
        DiagramType type = types.named(event.getParameter(DIAGRAM_TYPE_PARAMETER));
        if(type == null) {
            MessageDialog.openInformation(shell, TITLE, types.types().isEmpty()
                    ? "No diagram types are configured: add them to config/model/views/diagram-types.json."
                    : "Choose a diagram type in the Generate menu.");
            return null;
        }
        Context context = context(HandlerUtil.getActivePart(event), HandlerUtil.getCurrentSelection(event));
        if(context == null) {
            MessageDialog.openInformation(shell, TITLE, "Select a model, a folder or a view to generate the view in.");
            return null;
        }

        IFolder views = context.model().getFolder(FolderType.DIAGRAMS);
        IFolder folder = inViews(context.folder(), views) ? context.folder()
                : context.source() != null && context.source().eContainer() instanceof IFolder f ? f : views;
        String from = context.source() == null ? null : DiagramTypes.typeOf(context.source());
        Generation generation = context.source() == null ? null : types.generation(from, type.name());

        String intro;
        String name;
        if(generation != null) {
            intro = "The view is built from \"" + context.source().getName() + "\" (" + from + "), following the generate rule \""
                    + generation.name() + "\".";
            name = context.source().getName() + " - " + type.name();
            if(!context.selected().isEmpty()) {
                int n = context.selected().size();
                intro += " Only the " + (n == 1 ? "selected figure is" : n + " selected figures are") + " copied.";
            }
        }
        else {
            intro = "The view is empty: " + (context.source() == null ? "no view is selected."
                    : "no generate rule makes a " + type.name() + " from " + (from == null ? "\"" + context.source().getName() + "\", which has no diagramType property." : "a " + from + " view."));
            name = type.name();
        }
        // built before asking, so a missing required property stops it straight away
        ViewGenerator.Generated generated;
        try {
        generated = ViewGenerator.build(name, type.name(), generation == null ? null : context.source(), generation,
                context.selected(), new ViewGenerator.StackChooser() {
                    @Override
                    public Patterns.Stack choose(com.archimatetool.model.IArchimateElement element, List<Patterns.Stack> fitting) {
                        return chooseStack(shell, TITLE + " " + type.name(), element, fitting);
                    }

                    @Override
                    public Patterns.Pattern choosePattern(com.archimatetool.model.IArchimateRelationship relationship, List<Patterns.Pattern> fitting) {
                        return GenerateHandler.choosePattern(shell, TITLE + " " + type.name(), relationship, fitting);
                    }

                    @Override
                    public Patterns.Pattern choosePattern(com.archimatetool.model.IArchimateElement source, List<Patterns.Pattern> fitting,
                            List<java.util.Map<String, com.archimatetool.model.IArchimateRelationship>> relationships) {
                        return GenerateHandler.choosePattern(shell, TITLE + " " + type.name(), source, fitting, relationships);
                    }
                });
        }
        catch(java.util.concurrent.CancellationException ex) {
            return null; // cancelled at a technology stack change: nothing generated
        }
        if(!generated.complete()) {
            List<String> missing = generated.missing();
            String list = String.join("\n", missing.subList(0, Math.min(20, missing.size())))
                    + (missing.size() > 20 ? "\n... and " + (missing.size() - 20) + " more" : "");
            MessageDialog.openError(shell, TITLE + " " + type.name(), "The view can't be generated: "
                    + (missing.size() == 1 ? "this misses a required property" : "these elements and connections miss required properties")
                    + " (generate rule \"" + generation.name() + "\"):\n\n" + list
                    + "\n\nFill them in (in the Properties tab, or with Set access channel on services) and generate again.");
            return null;
        }
        intro += " Choose its name and the folder it goes in.";
        GenerateDialog dialog = new GenerateDialog(shell, TITLE + " " + type.name(), intro, views, folder, name);
        if(dialog.open() != Window.OK) {
            return null;
        }

        generated.view().setName(dialog.name());
        var command = ViewGenerator.add(dialog.folder(), generated, TITLE + " " + type.name());
        if(context.model().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(command);
        }
        else {
            command.execute();
        }
        // once the stacks and patterns are applied, Prettify diagram tidies the new view (its own undo step)
        String prettified = null;
        if((!generated.stacks().isEmpty() || !generated.patterns().isEmpty())
                && com.pixlabs.archi.enterprisetoolkit.Features.isEnabled(com.pixlabs.archi.enterprisetoolkit.Features.Feature.RATIONALIZE_ZONES)) {
            try {
                var result = com.pixlabs.archi.enterprisetoolkit.visuals.ZoneRationalizer.plan(List.of(generated.view()));
                if(result.changed()) {
                    var tidy = new com.pixlabs.archi.enterprisetoolkit.EditsCommand("Prettify diagram", result.edits());
                    if(context.model().getAdapter(CommandStack.class) instanceof CommandStack stack) {
                        stack.execute(tidy);
                    }
                    else {
                        tidy.execute();
                    }
                    prettified = "Prettify diagram tidied the new view" + (result.zones() > 0 ? ": " + result.zones()
                            + (result.zones() == 1 ? " element drawn several times merged into one figure" : " elements drawn several times merged into one figure each") : "")
                            + ". Edit > Undo once undoes that, twice the view.";
                }
            }
            catch(RuntimeException ex) {
                prettified = "Prettify diagram could not tidy the new view: " + ex.getMessage();
            }
        }
        try {
            EditorManager.openDiagramEditor(generated.view());
        }
        catch(RuntimeException ex) {
            // the view is created; opening it is only a convenience
        }
        // no message when only existing elements were drawn: the view shows them
        if(!generated.created().isEmpty() || !generated.notes().isEmpty() || !generated.specialized().isEmpty() || !generated.stacks().isEmpty()
                || !generated.patterns().isEmpty()) {
            StringBuilder report = new StringBuilder();
            if(!generated.specialized().isEmpty()) {
                String profile = generation.specialize().stream().map(DiagramTypes.Specialize::name).distinct().reduce((a, b) -> a + "\", \"" + b).orElse("");
                report.append("Specialized as \"").append(profile).append("\": ").append(String.join(", ", generated.specialized())).append(".");
            }
            if(!generated.created().isEmpty()) {
                report.append(report.length() == 0 ? "" : "\n\n").append("Created ").append(generated.created().size() == 1 ? "1 element" : generated.created().size() + " elements")
                        .append(", linked on the new view: ").append(String.join(", ", generated.created())).append(".");
            }
            if(!generated.stacks().isEmpty()) {
                report.append(report.length() == 0 ? "" : "\n\n").append("Applied the technology stacks: ")
                        .append(String.join(", ", generated.stacks())).append(".");
            }
            if(!generated.patterns().isEmpty()) {
                report.append(report.length() == 0 ? "" : "\n\n").append("Applied the patterns: ")
                        .append(String.join(", ", generated.patterns())).append(".");
            }
            for(String note : generated.notes()) {
                report.append(report.length() == 0 ? "" : "\n\n").append(note);
            }
            if(prettified != null) {
                report.append("\n\n").append(prettified);
            }
            report.append("\n\nEdit > Undo removes the view and what was created with it.");
            MessageDialog.openInformation(shell, TITLE + " " + type.name(), report.toString());
        }
        return null;
    }

    /** Asks which pattern to apply to a relationship several fit (null: none); the one with the most rules is the default. */
    static Patterns.Pattern choosePattern(Shell shell, String title, com.archimatetool.model.IArchimateRelationship relationship,
            List<Patterns.Pattern> fitting) {
        String[] buttons = new String[fitting.size() + 1];
        for(int i = 0; i < fitting.size(); i++) {
            buttons[i] = fitting.get(i).name();
        }
        buttons[fitting.size()] = "None";
        int best = fitting.indexOf(ViewGenerator.mostRules(fitting));
        int answer = new MessageDialog(shell, title, null, "Several patterns fit " + RuleFixes.label(relationship.getSource()) + " to "
                + RuleFixes.label(relationship.getTarget()) + " (" + RuleFixes.type(relationship.eClass())
                + "). Which one should be applied to it on the new view?", MessageDialog.QUESTION, best, buttons).open();
        return answer >= 0 && answer < fitting.size() ? fitting.get(answer) : null;
    }

    /** Asks which pattern with several targets to apply to a source several fit (null: none); the one with the most rules is the default. */
    static Patterns.Pattern choosePattern(Shell shell, String title, com.archimatetool.model.IArchimateElement source, List<Patterns.Pattern> fitting,
            List<java.util.Map<String, com.archimatetool.model.IArchimateRelationship>> relationships) {
        String[] buttons = new String[fitting.size() + 1];
        StringBuilder which = new StringBuilder();
        for(int i = 0; i < fitting.size(); i++) {
            buttons[i] = fitting.get(i).name();
            which.append("\n").append(fitting.get(i).name()).append(": to ").append(String.join(", ",
                    relationships.get(i).values().stream().map(r -> RuleFixes.label(r.getTarget())).toList()));
        }
        buttons[fitting.size()] = "None";
        int best = fitting.indexOf(ViewGenerator.mostRules(fitting));
        int answer = new MessageDialog(shell, title, null, "Several patterns with several targets fit " + RuleFixes.label(source) + ":\n"
                + which + "\n\nWhich one should be applied to it on the new view? (None: the patterns with one target are tried on its relationships.)",
                MessageDialog.QUESTION, best, buttons).open();
        return answer >= 0 && answer < fitting.size() ? fitting.get(answer) : null;
    }

    /** Asks which technology stack template to apply to an element several fit (null: none). */
    static Patterns.Stack chooseStack(Shell shell, String title, com.archimatetool.model.IArchimateElement element, List<Patterns.Stack> fitting) {
        String[] buttons = new String[fitting.size() + 1];
        for(int i = 0; i < fitting.size(); i++) {
            buttons[i] = fitting.get(i).name();
        }
        buttons[fitting.size()] = "None";
        String name = element.getName() == null ? "" : element.getName().trim();
        int best = fitting.indexOf(StackApply.mostSpecific(fitting));
        int answer = new MessageDialog(shell, title, null, "Several technology stacks fit \"" + name + "\" ("
                + RuleFixes.type(element.eClass()) + "). Which one should be applied to it on the new view?",
                MessageDialog.QUESTION, best, buttons).open();
        return answer >= 0 && answer < fitting.size() ? fitting.get(answer) : null;
    }

    private static boolean inViews(IFolder folder, IFolder views) {
        for(Object o = folder; o instanceof IFolder f; o = f.eContainer()) {
            if(f == views) {
                return true;
            }
        }
        return false;
    }
}
