package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.draw2d.IFigure;
import org.eclipse.draw2d.geometry.Rectangle;
import org.eclipse.gef.EditPart;
import org.eclipse.gef.GraphicalEditPart;
import org.eclipse.gef.GraphicalViewer;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.diagram.IDiagramModelEditor;
import com.archimatetool.editor.diagram.util.DiagramUtils;
import com.archimatetool.editor.ui.ArchiLabelProvider;
import com.archimatetool.export.svg.SVGExportProvider;
import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.IProperty;

/**
 * File > Export > "Export to HTML…" (also on right-click when views are selected in the model tree): saves the selected views as one self-contained HTML page
 * (see {@link HtmlPage}).
 * <ul>
 * <li>In a view: that view.</li>
 * <li>In the model tree: the selected views, and every view inside selected folders.</li>
 * </ul>
 */
public class ExportHtmlHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        List<IDiagramModel> views = viewsToExport(HandlerUtil.getActivePart(event), HandlerUtil.getCurrentSelection(event));
        if(views.isEmpty()) {
            MessageDialog.openInformation(shell, "Export to HTML",
                    "Open a view, or select one or more views or folders in the Models tree, then try again.");
            return null;
        }

        File file = askForFile(shell, views);
        if(file == null) {
            return null;
        }

        Exception[] failure = new Exception[1];
        BusyIndicator.showWhile(shell.getDisplay(), () -> {
            try {
                Files.writeString(file.toPath(), HtmlPage.build(titleFor(views), render(views)), StandardCharsets.UTF_8);
            }
            catch(Exception ex) {
                failure[0] = ex;
            }
        });

        if(failure[0] != null) {
            ILog.of(ExportHtmlHandler.class).error("Export to HTML failed", failure[0]);
            MessageDialog.openError(shell, "Export to HTML", "Could not export to HTML:\n" + failure[0].getMessage());
        }
        else if(MessageDialog.openQuestion(shell, "Export to HTML",
                (views.size() == 1 ? "Exported 1 view" : "Exported " + views.size() + " views") + " to\n" + file + "\n\nOpen it now?")) {
            Program.launch(file.getAbsolutePath());
        }
        return null;
    }

    /** The views the command applies to, in model tree order. */
    public static List<IDiagramModel> viewsToExport(IWorkbenchPart part, ISelection selection) {
        if(part instanceof IDiagramModelEditor editor && editor.getModel() != null) {
            return List.of(editor.getModel());
        }

        Set<Object> picked = new LinkedHashSet<>();
        Set<IArchimateModel> models = new LinkedHashSet<>();
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                Object object = item instanceof EditPart editPart ? editPart.getModel() : item;
                if(object instanceof IDiagramModel view && view.getArchimateModel() != null) {
                    picked.add(view);
                    models.add(view.getArchimateModel());
                }
                else if(object instanceof IFolder folder && folder.getArchimateModel() != null) {
                    picked.add(folder);
                    models.add(folder.getArchimateModel());
                }
            }
        }

        // Walk each model's views in tree order, keeping the picked views and everything in picked folders
        List<IDiagramModel> result = new ArrayList<>();
        for(IArchimateModel model : models) {
            IFolder views = model.getFolder(FolderType.DIAGRAMS);
            if(views != null) {
                collect(views, picked, picked.contains(views), result);
            }
        }
        return result;
    }

    /** Folders first, then views: the order of Archi's model tree. */
    private static void collect(IFolder folder, Set<Object> picked, boolean all, List<IDiagramModel> result) {
        for(IFolder child : folder.getFolders()) {
            collect(child, picked, all || picked.contains(child), result);
        }
        for(Object element : folder.getElements()) {
            if(element instanceof IDiagramModel view && (all || picked.contains(view))) {
                result.add(view);
            }
        }
    }

    /** The HTML page of one view. Call on the UI thread. */
    public static String page(IDiagramModel view) throws Exception {
        return HtmlPage.build(nameOf(view), render(List.of(view)));
    }

    private static List<HtmlPage.View> render(List<IDiagramModel> views) throws Exception {
        SVGExportProvider svg = new SVGExportProvider();
        List<HtmlPage.View> result = new ArrayList<>();
        for(IDiagramModel view : views) {
            result.add(new HtmlPage.View(folderPath(view), nameOf(view), view.getDocumentation(),
                    svg.getSVGString(view, true), hotspots(view)));
        }
        return result;
    }

    /** Archi's SVG export adds this margin around the diagram (AbstractExportProvider.getViewportBounds). */
    private static final int SVG_MARGIN = 10;

    /**
     * Where each element ends up in the SVG, with what to show on hover.
     * The view is laid out the same way Archi's SVG export does it, so default
     * sizes and nested elements land exactly where they are drawn.
     */
    // DiagramUtils is deprecated since Archi 5.12, but its replacement (DiagramImageFactory) does not
    // exist before 5.12; DiagramUtils works on every Archi 5.x (5.12 forwards it to DiagramImageFactory).
    @SuppressWarnings("deprecation")
    static List<HtmlPage.Hotspot> hotspots(IDiagramModel view) {
        List<HtmlPage.Hotspot> result = new ArrayList<>();
        Shell shell = new Shell(); // never shown: hosts the off-screen viewer
        try {
            GraphicalViewer viewer = DiagramUtils.createViewer(view, shell);
            // Extent of the printable layer (100 x 100 when empty), as Archi's SVG export measures it
            Rectangle viewport = DiagramUtils.getDiagramExtents(viewer).getCopy().expand(SVG_MARGIN, SVG_MARGIN);
            addHotspots(view, viewer, viewport, result);
        }
        finally {
            shell.dispose();
        }
        return result;
    }

    /** Parents before children, so nested elements sit on top and get the hover. */
    private static void addHotspots(IDiagramModelContainer container, GraphicalViewer viewer, Rectangle viewport, List<HtmlPage.Hotspot> result) {
        for(IDiagramModelObject child : container.getChildren()) {
            if(child instanceof IDiagramModelArchimateObject object
                    && viewer.getEditPartRegistry().get(object) instanceof GraphicalEditPart part
                    && part.getFigure().getParent() != null) {
                IFigure figure = part.getFigure();
                Rectangle bounds = figure.getBounds().getCopy();
                figure.getParent().translateToAbsolute(bounds); // bounds are in the parent's coordinates
                IArchimateConcept concept = object.getArchimateConcept();
                List<String[]> properties = new ArrayList<>();
                for(IProperty property : concept.getProperties()) {
                    properties.add(new String[] { property.getKey(), property.getValue() });
                }
                result.add(new HtmlPage.Hotspot(bounds.x - viewport.x, bounds.y - viewport.y, bounds.width, bounds.height,
                        ArchiLabelProvider.INSTANCE.getLabel(concept),
                        ArchiLabelProvider.INSTANCE.getDefaultName(concept.eClass()),
                        concept.getDocumentation(), properties));
            }
            if(child instanceof IDiagramModelContainer nested) {
                addHotspots(nested, viewer, viewport, result);
            }
        }
    }

    /** Model name, then the folders below "Views" that hold the view. */
    static List<String> folderPath(IDiagramModel view) {
        List<String> folders = new ArrayList<>();
        for(Object parent = view.eContainer(); parent instanceof IFolder folder; parent = folder.eContainer()) {
            if(folder.getType() != FolderType.DIAGRAMS) {
                folders.add(0, nameOf(folder.getName()));
            }
        }
        folders.add(0, nameOf(view.getArchimateModel().getName()));
        return folders;
    }

    static String titleFor(List<IDiagramModel> views) {
        if(views.size() == 1) {
            return nameOf(views.get(0));
        }
        Set<String> models = new LinkedHashSet<>();
        views.forEach(view -> models.add(nameOf(view.getArchimateModel().getName())));
        return models.size() == 1 ? models.iterator().next() : "Views";
    }

    private static String nameOf(IDiagramModel view) {
        return nameOf(view.getName());
    }

    private static String nameOf(String name) {
        return name == null || name.isBlank() ? "(unnamed)" : name.strip();
    }

    private static File askForFile(Shell shell, List<IDiagramModel> views) {
        FileDialog dialog = new FileDialog(shell, SWT.SAVE);
        dialog.setText("Export to HTML");
        dialog.setFilterExtensions(new String[] { "*.html", "*.*" });
        dialog.setFileName(titleFor(views).replaceAll("[\\\\/:*?\"<>|]+", "_") + ".html");
        dialog.setOverwrite(true);
        String path = dialog.open();
        if(path == null) {
            return null;
        }
        return new File(path.toLowerCase().endsWith(".html") || path.toLowerCase().endsWith(".htm") ? path : path + ".html");
    }
}
