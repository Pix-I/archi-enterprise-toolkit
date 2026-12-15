package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.core.runtime.ILog;
import org.eclipse.draw2d.IFigure;
import org.eclipse.draw2d.SWTGraphics;
import org.eclipse.draw2d.geometry.Rectangle;
import org.eclipse.gef.GraphicalEditPart;
import org.eclipse.gef.GraphicalViewer;
import org.eclipse.gef.LayerConstants;
import org.eclipse.gef.editparts.LayerManager;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

import com.archimatetool.editor.diagram.util.DiagramUtils;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;

/**
 * Pictures of what is drawn in the patterns model: a template's or a validation rule's view,
 * or only the part its grouping covers. Used by the Patterns, Technology stacks and
 * Validation rules windows and by the Validate window.
 */
final class TemplateImages {

    /** White space around a picture. */
    private static final int MARGIN = 10;

    private TemplateImages() {
    }

    /**
     * What root holds as drawn: its whole view, or only the part of the view its grouping
     * covers (connections included). The caller disposes of it. Null when it can't be drawn.
     */
    // DiagramUtils is deprecated since Archi 5.12, but its replacement (DiagramImageFactory) does not
    // exist before 5.12; DiagramUtils works on every Archi 5.x.
    @SuppressWarnings("deprecation")
    static Image render(Display display, IDiagramModelContainer root) {
        IDiagramModel diagram = root instanceof IDiagramModel whole ? whole
                : root instanceof IDiagramModelObject figure ? figure.getDiagramModel() : null;
        if(diagram == null) {
            return null;
        }
        Shell shell = new Shell(display); // never shown: hosts the off-screen viewer
        try {
            GraphicalViewer viewer = DiagramUtils.createViewer(diagram, shell);
            IFigure layer = ((LayerManager)viewer.getEditPartRegistry().get(LayerManager.ID)).getLayer(LayerConstants.PRINTABLE_LAYERS);
            Rectangle crop;
            if(root == diagram) {
                crop = DiagramUtils.getMinimumBounds(layer);
                crop = crop == null ? new Rectangle(0, 0, 100, 100) : crop.getCopy();
            }
            else if(viewer.getEditPartRegistry().get(root) instanceof GraphicalEditPart part && part.getFigure().getParent() != null) {
                crop = part.getFigure().getBounds().getCopy();
                part.getFigure().getParent().translateToAbsolute(crop); // bounds are in the parent's coordinates
            }
            else {
                return null;
            }
            crop.expand(MARGIN, MARGIN);
            Image image = new Image(display, Math.max(1, crop.width), Math.max(1, crop.height));
            GC gc = new GC(image);
            SWTGraphics graphics = new SWTGraphics(gc);
            try {
                graphics.setBackgroundColor(display.getSystemColor(SWT.COLOR_WHITE));
                graphics.fillRectangle(0, 0, crop.width, crop.height);
                graphics.translate(-crop.x, -crop.y);
                layer.paint(graphics);
            }
            finally {
                graphics.dispose();
                gc.dispose();
            }
            return image;
        }
        catch(RuntimeException ex) {
            ILog.of(TemplateImages.class).error("Could not draw the picture of " + diagram.getName(), ex);
            return null;
        }
        finally {
            shell.dispose();
        }
    }

    /** The image shrunk to fit the area (never enlarged) and centred; or the hint, centred, when there is no image. */
    static void paint(GC gc, org.eclipse.swt.graphics.Rectangle area, Image image, String hint) {
        if(image == null) {
            gc.setForeground(gc.getDevice().getSystemColor(SWT.COLOR_DARK_GRAY));
            Point size = gc.textExtent(hint);
            gc.drawText(hint, Math.max(0, (area.width - size.x) / 2), Math.max(0, (area.height - size.y) / 2), true);
            return;
        }
        org.eclipse.swt.graphics.Rectangle bounds = image.getBounds();
        double scale = Math.min(1, Math.min(area.width / (double)bounds.width, area.height / (double)bounds.height));
        int width = Math.max(1, (int)(bounds.width * scale));
        int height = Math.max(1, (int)(bounds.height * scale));
        gc.setAntialias(SWT.ON);
        gc.setInterpolation(SWT.HIGH);
        gc.drawImage(image, 0, 0, bounds.width, bounds.height, (area.width - width) / 2, (area.height - height) / 2, width, height);
    }

    /**
     * A white picture pane: it shows what picture() gives (drawn once per key and kept until the
     * pane is disposed), or hint() when that is null.
     */
    static final class Pane {

        private final Canvas canvas;
        private final java.util.Map<Object, Image> drawn = new java.util.HashMap<>();
        private Object key;
        private java.util.function.Supplier<IDiagramModelContainer> root;
        private String hint = "";

        Pane(Composite parent) {
            canvas = new Canvas(parent, SWT.BORDER | SWT.DOUBLE_BUFFERED);
            canvas.setBackground(canvas.getDisplay().getSystemColor(SWT.COLOR_WHITE));
            canvas.addPaintListener(e -> {
                Image image = null;
                if(key != null && root != null) {
                    image = drawn.computeIfAbsent(key, k -> {
                        IDiagramModelContainer container = root.get();
                        return container == null ? null : render(canvas.getDisplay(), container);
                    });
                }
                paint(e.gc, canvas.getClientArea(), image, hint);
            });
            canvas.addListener(SWT.Resize, e -> canvas.redraw());
            canvas.addDisposeListener(e -> {
                drawn.values().forEach(image -> {
                    if(image != null && !image.isDisposed()) {
                        image.dispose();
                    }
                });
                drawn.clear();
            });
        }

        Canvas control() {
            return canvas;
        }

        /** Shows what root gives (drawn the first time for this key), or the hint when there is nothing to draw. */
        void show(Object key, java.util.function.Supplier<IDiagramModelContainer> root, String hint) {
            this.key = key;
            this.root = root;
            this.hint = hint;
            canvas.redraw();
        }
    }
}
