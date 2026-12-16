package com.pixlabs.archi.enterprisetoolkit.connectors;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.ProgressBar;
import org.eclipse.ui.menus.WorkbenchWindowControlContribution;

/**
 * The Sync patterns button in Archi's main toolbar, with a small progress bar next to it while
 * patterns are being synced ({@link PatternSync}); its tooltip says where the patterns in use
 * come from and how the last sync went.
 */
public class PatternSyncControl extends WorkbenchWindowControlContribution {

    private Button button;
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
        button = new Button(area, SWT.PUSH | SWT.FLAT);
        button.setText("⟳ Sync patterns");
        button.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, true));
        button.addListener(SWT.Selection, e -> PatternSync.start(true));
        bar = new ProgressBar(area, SWT.HORIZONTAL | SWT.SMOOTH);
        GridData barData = new GridData(SWT.BEGINNING, SWT.CENTER, false, true);
        barData.widthHint = 70;
        barData.heightHint = 8;
        bar.setLayoutData(barData);
        bar.setMaximum(100);
        PatternSync.addListener(listener);
        area.addListener(SWT.Dispose, e -> PatternSync.removeListener(listener));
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
        button.getParent().layout(true);
    }
}
