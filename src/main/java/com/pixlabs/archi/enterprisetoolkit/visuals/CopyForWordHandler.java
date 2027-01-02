package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.draw2d.geometry.Rectangle;
import org.eclipse.gef.GraphicalViewer;
import org.eclipse.jface.action.IStatusLineManager;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.RTFTransfer;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.diagram.util.DiagramUtils;
import com.archimatetool.editor.ui.ArchiLabelProvider;
import com.archimatetool.model.IArchimateConcept;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateComponent;
import com.archimatetool.model.IProperties;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.Placeholders;
import com.pixlabs.archi.enterprisetoolkit.model.BrokenRulesDialog;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules;
import com.pixlabs.archi.enterprisetoolkit.model.DiagramTypes;

/**
 * "Copy to clipboard": puts the selected views (or the open one) on the clipboard as a section to paste
 * into a Word document, laid out by the template of each view's diagram type (see
 * {@link WordTemplate}). The views are those Export to HTML would take. When they break validation
 * rules (but for the info ones), the rules are listed first, with their fixes.
 */
public class CopyForWordHandler extends AbstractHandler {

    private static final String TITLE = "Copy to clipboard";

    /** The image is drawn larger than it is shown, to stay sharp when printed. */
    private static final double IMAGE_SCALE = 2;

    /** Around the diagram, in pixels. */
    private static final int IMAGE_MARGIN = 10;

    /** Above this many pixels (about 200 MB in memory), the image is drawn at its normal size. */
    private static final long MAX_PIXELS = 50_000_000;

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        IWorkbenchPart part = HandlerUtil.getActivePart(event);
        List<IDiagramModel> views = ExportHtmlHandler.viewsToExport(part, HandlerUtil.getCurrentSelection(event));
        if(views.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE,
                    "Open a view, or select one or more views or folders in the Models tree, then try again.");
            return null;
        }

        ConnectionRules rules;
        try {
            templates(views); // a mistake in a template is reported before the rules are looked at
            rules = ConnectionRules.get();
        }
        catch(Exception ex) {
            report(shell, ex);
            return null;
        }

        // The broken rules come first, to fix them or copy anyway; without any, the copy is made at once
        List<IArchimateDiagramModel> diagrams = views.stream().filter(IArchimateDiagramModel.class::isInstance)
                .map(IArchimateDiagramModel.class::cast).toList();
        if(BrokenRulesDialog.anyBroken(rules, diagrams)) {
            BrokenRulesDialog.openBefore(shell, diagrams, rules, TITLE, () -> copyAndReport(shell, part, views, rules));
        }
        else {
            copyAndReport(shell, part, views, rules);
        }
        return null;
    }

    private static void copyAndReport(Shell shell, IWorkbenchPart part, List<IDiagramModel> chosen, ConnectionRules rules) {
        // The window doesn't block Archi: a view can have been deleted since
        List<IDiagramModel> views = chosen.stream().filter(view -> view.getArchimateModel() != null).toList();
        if(views.isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "Nothing was copied: the views were deleted since.");
            return;
        }
        Throwable[] failure = new Throwable[1];
        BusyIndicator.showWhile(shell.getDisplay(), () -> {
            try {
                copy(shell, views, rules);
            }
            catch(Exception | OutOfMemoryError | org.eclipse.swt.SWTError ex) {
                failure[0] = ex;
            }
        });
        if(failure[0] != null) {
            report(shell, failure[0]);
        }
        else {
            showStatus(part, (views.size() == 1 ? "1 view" : views.size() + " views") + " copied: paste into your Word document");
        }
    }

    private static void report(Shell shell, Throwable failure) {
        if(failure instanceof WordTemplate.TemplateException) {
            MessageDialog.openError(shell, TITLE, "Nothing was copied.\n\n" + failure.getMessage());
            return;
        }
        ILog.of(CopyForWordHandler.class).error("Copy to clipboard failed", failure);
        MessageDialog.openError(shell, TITLE, "Could not copy to the clipboard:\n" + failure.getMessage());
    }

    /** Each view's template. */
    private static Map<IDiagramModel, WordTemplate> templates(List<IDiagramModel> views) throws IOException {
        Map<IDiagramModel, WordTemplate> templates = new LinkedHashMap<>();
        for(IDiagramModel view : views) {
            templates.put(view, WordTemplate.forType(view instanceof IProperties properties ? DiagramTypes.typeOf(properties) : null));
        }
        return templates;
    }

    private static void copy(Shell shell, List<IDiagramModel> views, ConnectionRules rules) throws Exception {
        List<WordSection.Block> blocks = new ArrayList<>();
        for(Map.Entry<IDiagramModel, WordTemplate> entry : templates(views).entrySet()) {
            blocks.addAll(entry.getValue().fill(content(entry.getKey(), rules)));
        }
        Clipboard clipboard = new Clipboard(shell.getDisplay());
        try {
            clipboard.setContents(new Object[] { WordSection.rtf(blocks), WordSection.text(blocks) },
                    new Transfer[] { RTFTransfer.getInstance(), TextTransfer.getInstance() });
        }
        finally {
            clipboard.dispose();
        }
    }

    /** The view as a PNG; null when nothing is drawn on it. */
    // Deprecated since Archi 5.12, but its replacement does not exist before (see ExportHtmlHandler.hotspots)
    @SuppressWarnings("deprecation")
    private static WordSection.Picture picture(IDiagramModel view) {
        if(view.getChildren().isEmpty()) {
            return null;
        }
        Shell shell = new Shell(); // never shown: hosts the off-screen viewer
        Image image = null;
        try {
            GraphicalViewer viewer = DiagramUtils.createViewer(view, shell);
            Rectangle size = DiagramUtils.getDiagramExtents(viewer).getCopy().expand(IMAGE_MARGIN, IMAGE_MARGIN);
            double scale = size.width * (double)size.height * IMAGE_SCALE * IMAGE_SCALE > MAX_PIXELS ? 1 : IMAGE_SCALE;
            image = DiagramUtils.createImage(viewer, scale, IMAGE_MARGIN);
            ImageLoader loader = new ImageLoader();
            loader.data = new ImageData[] { image.getImageData() };
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            loader.save(png, SWT.IMAGE_PNG);
            return new WordSection.Picture(png.toByteArray(), size.width, size.height);
        }
        finally {
            if(image != null) {
                image.dispose();
            }
            shell.dispose();
        }
    }

    /** What the view's placeholders stand for; its elements and relationships are listed once, however often they are drawn. */
    private static WordTemplate.Content content(IDiagramModel view, ConnectionRules rules) {
        Set<IArchimateElement> elements = new LinkedHashSet<>();
        Set<IArchimateRelationship> relationships = new LinkedHashSet<>();
        for(Iterator<?> contents = view.eAllContents(); contents.hasNext();) {
            if(contents.next() instanceof IDiagramModelArchimateComponent component) {
                IArchimateConcept concept = component.getArchimateConcept();
                if(concept instanceof IArchimateElement element) {
                    elements.add(element);
                }
                else if(concept instanceof IArchimateRelationship relationship) {
                    relationships.add(relationship);
                }
            }
        }

        Comparator<String> alphabetical = String.CASE_INSENSITIVE_ORDER;
        return new WordTemplate.Content(
                item(name(view.getName()), ArchiLabelProvider.INSTANCE.getDefaultName(view.eClass()), view.getDocumentation(), view.getId(), Map.of(), view),
                elements.stream()
                        .sorted(Comparator.comparing(CopyForWordHandler::type, alphabetical).thenComparing(element -> name(element.getName()), alphabetical))
                        .map(element -> item(name(element.getName()), type(element), element.getDocumentation(), element.getId(), Map.of(), element)).toList(),
                relationships.stream()
                        .sorted(Comparator.comparing((IArchimateRelationship r) -> end(r.getSource()), alphabetical).thenComparing(r -> end(r.getTarget()), alphabetical))
                        .map(r -> item(text(r.getName()), type(r), r.getDocumentation(), r.getId(),
                                Map.of("source", end(r.getSource()), "target", end(r.getTarget())), r)).toList(),
                () -> view instanceof IArchimateDiagramModel diagram
                        ? BrokenRulesDialog.describe(rules, diagram).stream().map(fields -> new WordTemplate.Item(fields, List.of())).toList() : List.of(),
                () -> picture(view));
    }

    private static WordTemplate.Item item(String name, String type, String documentation, String id, Map<String, String> more, Object owner) {
        Map<String, String> fields = new HashMap<>(more);
        fields.put("name", name);
        fields.put("cleanname", Placeholders.cleanName(name));
        fields.put("type", type);
        fields.put("documentation", text(documentation));
        fields.put("id", text(id));
        List<String[]> properties = new ArrayList<>();
        if(owner instanceof IProperties holder) {
            for(IProperty property : holder.getProperties()) {
                properties.add(new String[] { property.getKey(), property.getValue() });
            }
        }
        return new WordTemplate.Item(fields, properties);
    }

    /** A relationship can start or end on another one, which often has no name. */
    private static String end(IArchimateConcept concept) {
        if(concept == null) {
            return "";
        }
        return concept instanceof IArchimateRelationship && text(concept.getName()).isEmpty() ? type(concept) : name(concept.getName());
    }

    private static String type(IArchimateConcept concept) {
        return ArchiLabelProvider.INSTANCE.getDefaultName(concept.eClass());
    }

    private static String text(String text) {
        return text == null ? "" : text.strip();
    }

    private static String name(String name) {
        return text(name).isEmpty() ? "(unnamed)" : text(name);
    }

    private static void showStatus(IWorkbenchPart part, String message) {
        IStatusLineManager status = part instanceof IEditorPart editor ? editor.getEditorSite().getActionBars().getStatusLineManager()
                : part instanceof IViewPart view ? view.getViewSite().getActionBars().getStatusLineManager() : null;
        if(status != null) {
            status.setMessage(message);
        }
    }
}
