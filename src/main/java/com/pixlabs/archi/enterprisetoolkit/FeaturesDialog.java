package com.pixlabs.archi.enterprisetoolkit;

import java.util.EnumMap;
import java.util.Map;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

/**
 * The "Features" window: a list of the plugin's Java features with a check box each.
 * OK saves the choice (it applies straight away); Cancel leaves everything as it was.
 */
public final class FeaturesDialog extends Dialog {

    private static final int ALL_ON = IDialogConstants.CLIENT_ID + 1;
    private static final int ALL_OFF = IDialogConstants.CLIENT_ID + 2;

    private Table table;

    public FeaturesDialog(Shell parent) {
        super(parent);
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Features");
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        Label intro = new Label(area, SWT.WRAP);
        GridData introData = new GridData(SWT.FILL, SWT.TOP, true, false);
        introData.widthHint = 620;
        intro.setLayoutData(introData);
        intro.setText("Choose which features of the Archi Enterprise Toolkit are switched on. A feature that is switched off"
                + " disappears from the menus and stops doing anything automatically. The choice is kept when Archi restarts.");

        table = new Table(area, SWT.CHECK | SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        GridData tableData = new GridData(SWT.FILL, SWT.FILL, true, true);
        tableData.heightHint = (Features.Feature.values().length + 1) * table.getItemHeight() + 8;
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
        return area;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, ALL_ON, "Switch all on", false);
        createButton(parent, ALL_OFF, "Switch all off", false);
        super.createButtonsForButtonBar(parent);
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == ALL_ON || buttonId == ALL_OFF) {
            for(TableItem item : table.getItems()) {
                item.setChecked(buttonId == ALL_ON);
            }
            return;
        }
        super.buttonPressed(buttonId);
    }

    @Override
    protected void okPressed() {
        Map<Features.Feature, Boolean> choices = new EnumMap<>(Features.Feature.class);
        for(TableItem item : table.getItems()) {
            choices.put((Features.Feature)item.getData(), item.getChecked());
        }
        Features.setEnabled(choices);
        super.okPressed();
    }
}
