package com.pixlabs.archi.enterprisetoolkit;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.draw2d.FigureCanvas;
import org.eclipse.draw2d.geometry.Rectangle;
import org.eclipse.gef.GraphicalEditPart;
import org.eclipse.gef.GraphicalViewer;
import org.eclipse.jface.action.IMenuListener2;
import org.eclipse.jface.action.IMenuManager;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Control;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.actions.QuickMenuCreator;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.menus.IMenuService;

import com.pixlabs.archi.enterprisetoolkit.Features.Feature;

/**
 * Ctrl+Shift+A: pops up the items of the right-click menus' Quick actions submenu (plugin.xml,
 * "popup:...quickActions") next to what is selected.
 */
public class QuickActionsHandler extends AbstractHandler {

    static final String MENU = "com.pixlabs.archi.enterprisetoolkit.quickActions";

    @Override
    public boolean isEnabled() {
        return Features.isEnabled(Feature.QUICK_ACTIONS);
    }

    @Override
    public Object execute(ExecutionEvent event) {
        IWorkbenchWindow window = HandlerUtil.getActiveWorkbenchWindow(event);
        IMenuService menus = window == null ? null : window.getService(IMenuService.class);
        if(menus == null) {
            return null;
        }
        var part = HandlerUtil.getActivePart(event);
        GraphicalViewer viewer = part == null ? null : part.getAdapter(GraphicalViewer.class);
        new QuickMenuCreator() {
            @Override
            protected void fillMenu(IMenuManager menu) {
                MenuManager manager = (MenuManager)menu;
                menus.populateContributionManager(manager, "popup:" + MENU);
                manager.addMenuListener(new IMenuListener2() {
                    @Override
                    public void menuAboutToShow(IMenuManager shown) {
                    }

                    @Override
                    public void menuAboutToHide(IMenuManager hidden) {
                        // a new menu is made each time; its items go once the one picked has run
                        window.getShell().getDisplay().asyncExec(() -> menus.releaseContributions(manager));
                    }
                });
            }

            @Override
            protected Point computeMenuLocation(Control focus) {
                Point at = viewer != null && viewer.getControl() == focus ? below(viewer) : null;
                return at != null ? focus.toDisplay(at) : super.computeMenuLocation(focus);
            }
        }.createMenu();
        return null;
    }

    /** The bottom left corner of the figure selected last, or null when it is out of sight (or the view itself is selected). */
    private static Point below(GraphicalViewer viewer) {
        var selected = viewer.getSelectedEditParts();
        if(selected.isEmpty() || !(selected.get(selected.size() - 1) instanceof GraphicalEditPart part)
                || part == viewer.getContents() || !(viewer.getControl() instanceof FigureCanvas canvas)) {
            return null;
        }
        Rectangle bounds = part.getFigure().getBounds().getCopy();
        part.getFigure().translateToAbsolute(bounds);
        Point at = new Point(bounds.x, bounds.y + bounds.height);
        return canvas.getClientArea().contains(at) ? at : null;
    }
}
