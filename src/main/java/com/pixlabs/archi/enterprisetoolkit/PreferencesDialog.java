package com.pixlabs.archi.enterprisetoolkit;

import java.util.EnumMap;
import java.util.Map;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

import com.pixlabs.archi.enterprisetoolkit.model.PatternMatchingPreferences;

/**
 * The "Preferences" window (Archi Toolbox vX.Y.Z menu), in tabs:
 * <ul>
 * <li>Features: the plugin's Java features with a check box each;</li>
 * <li>Pattern matching: the synonym and stop-word lists of Suggest application patterns,
 * edited in sub-tabs (see {@link PatternMatchingPreferences}).</li>
 * </ul>
 * OK saves every tab (features apply straight away; the lists count at the next Refresh of
 * Suggest application patterns); Cancel leaves everything as it was.
 */
public final class PreferencesDialog extends Dialog {

    /** The tabs, in order: {@link #PreferencesDialog(Shell, int)} opens on one. */
    public static final int FEATURES = 0;
    public static final int PATTERN_MATCHING = 1;

    private final int startTab;
    private Table table;
    private PatternMatchingPreferences patternMatching;

    public PreferencesDialog(Shell parent) {
        this(parent, FEATURES);
    }

    public PreferencesDialog(Shell parent, int startTab) {
        super(parent);
        this.startTab = startTab;
        setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Preferences");
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        TabFolder tabs = new TabFolder(area, SWT.TOP);
        tabs.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        TabItem featuresTab = new TabItem(tabs, SWT.NONE);
        featuresTab.setText("Features");
        featuresTab.setControl(features(tabs));

        TabItem patternTab = new TabItem(tabs, SWT.NONE);
        patternTab.setText("Pattern matching");
        patternMatching = new PatternMatchingPreferences(tabs);
        patternTab.setControl(patternMatching.control());
        tabs.setSelection(startTab);
        return area;
    }

    /** The Features tab: one check box per feature, and switch all on / off. */
    private Control features(Composite parent) {
        Composite page = new Composite(parent, SWT.NONE);
        page.setLayout(new GridLayout(1, false));

        Label intro = new Label(page, SWT.WRAP);
        GridData introData = new GridData(SWT.FILL, SWT.TOP, true, false);
        introData.widthHint = 620;
        intro.setLayoutData(introData);
        intro.setText("Choose which features of the Archi Enterprise Toolkit are switched on. A feature that is switched off"
                + " disappears from the menus and stops doing anything automatically. The choice is kept when Archi restarts.");

        table = new Table(page, SWT.CHECK | SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        GridData tableData = new GridData(SWT.FILL, SWT.FILL, true, true);
        tableData.heightHint = Math.min(Features.Feature.values().length + 1, 22) * table.getItemHeight() + 8;
        table.setLayoutData(tableData);
        String[] headers = { "Feature", "Area", "What it does" };
        for(String header : headers) {
            new TableColumn(table, SWT.LEFT).setText(header);
        }
        for(Features.Feature feature : Features.Feature.values()) {
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(new String[] { feature.label(), feature.area(), feature.description() });
            item.setChecked(Features.isEnabled(feature));
            item.setData(feature);
        }
        for(TableColumn column : table.getColumns()) {
            column.pack();
        }

        Composite buttons = new Composite(page, SWT.NONE);
        buttons.setLayout(new GridLayout(2, true));
        for(boolean on : new boolean[] { true, false }) {
            Button button = new Button(buttons, SWT.PUSH);
            button.setText(on ? "Switch all on" : "Switch all off");
            button.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            button.addListener(SWT.Selection, e -> {
                for(TableItem item : table.getItems()) {
                    item.setChecked(on);
                }
            });
        }
        return page;
    }

    @Override
    protected void okPressed() {
        try {
            patternMatching.save();
        }
        catch(Exception ex) {
            MessageDialog.openError(getShell(), "Preferences", "Could not save the pattern matching lists:\n" + ex.getMessage());
            return;
        }
        Map<Features.Feature, Boolean> choices = new EnumMap<>(Features.Feature.class);
        for(TableItem item : table.getItems()) {
            choices.put((Features.Feature)item.getData(), item.getChecked());
        }
        Features.setEnabled(choices);
        super.okPressed();
    }

    @Override
    protected boolean canHandleShellCloseEvent() {
        return !patternMatching.changed() || MessageDialog.openQuestion(getShell(), "Preferences",
                "The pattern matching lists have changes that are not saved. Close without saving them?");
    }

    @Override
    protected void cancelPressed() {
        if(canHandleShellCloseEvent()) {
            super.cancelPressed();
        }
    }
}
