package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.net.URL;

import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.ProgressBar;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.eclipse.ui.menus.WorkbenchWindowControlContribution;

/**
 * The Sync patterns button in Archi's main toolbar, with a small progress bar next to it while
 * patterns are being synced ({@link PatternSync}); its tooltip says where the patterns in use
 * come from and how the last sync went. The button is a flat tool item with an icon (as Archi's
 * own toolbar buttons), so it takes the toolbar's height and font on every system: a push
 * button was squeezed and unreadable on Windows.
 */
public class PatternSyncControl extends WorkbenchWindowControlContribution {

    private ToolItem button;
    private Image icon;
    private ProgressBar bar;
    private final Runnable listener = this::changed;

    public PatternSyncControl() {
        super("com.pixlabs.archi.enterprisetoolkit.patternSync.control");
    }

    @Override
    protected Control createControl(Composite parent) {
        Composite area = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(2, false);
        layout.marginHeight = 0;
        layout.marginWidth = 2;
        layout.horizontalSpacing = 4;
        area.setLayout(layout);
        area.setBackgroundMode(SWT.INHERIT_DEFAULT);
        ToolBar tools = new ToolBar(area, SWT.FLAT | SWT.RIGHT);
        tools.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, true));
        button = new ToolItem(tools, SWT.PUSH);
        URL url = PatternSyncControl.class.getResource("/icons/sync.png");
        if(url != null) {
            icon = ImageDescriptor.createFromURL(url).createImage(false); // @2x picked up on HiDPI screens
        }
        if(icon != null) {
            button.setImage(icon);
        }
        button.setText("Sync patterns");
        button.addListener(SWT.Selection, e -> PatternSync.start(true));
        bar = new ProgressBar(area, SWT.HORIZONTAL | SWT.SMOOTH);
        GridData barData = new GridData(SWT.BEGINNING, SWT.CENTER, false, true);
        barData.widthHint = 70;
        barData.heightHint = 8;
        bar.setLayoutData(barData);
        bar.setMaximum(100);
        PatternSync.addListener(listener);
        area.addListener(SWT.Dispose, e -> {
            PatternSync.removeListener(listener);
            if(icon != null) {
                icon.dispose();
            }
        });
        show();
        return area;
    }

    private void changed() {
        if(button != null && !button.isDisposed()) {
            button.getDisplay().asyncExec(this::show);
        }
    }

    private void show() {
        if(button == null || button.isDisposed() || bar.isDisposed()) {
            return;
        }
        PatternSync.Progress progress = PatternSync.progress();
        bar.setVisible(progress.running());
        if(progress.running()) {
            // unknown: a bar that still moves a little each time something is reported
            bar.setSelection(progress.percent() >= 0 ? progress.percent() : Math.min(95, bar.getSelection() + 5));
        }
        else {
            bar.setSelection(0);
        }
        String tip = PatternSync.describe();
        button.setToolTipText(tip);
        bar.setToolTipText(tip);
        bar.getParent().layout(true);
    }
}
