package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IFolder;

/** Asks which views of one diagram type to combine, and the new view's name and folder. */
class CombineViewsDialog extends Dialog {

    private final Map<String, List<IArchimateDiagramModel>> byType;
    private final Set<IArchimateDiagramModel> preferred;
    private final IFolder root;
    private String type;
    private IFolder folder;
    private List<IArchimateDiagramModel> views = List.of();
    private String name = "";

    private Combo typeCombo;
    private Table table;
    private Text nameText;
    private Tree tree;
    private String proposed = "";

    /**
     * @param byType    the views to choose from, by diagram type
     * @param type      the type chosen at first
     * @param preferred the views ticked at first when several are of the type chosen; otherwise all are
     * @param root      the Views folder
     * @param folder    the folder chosen at first
     */
    CombineViewsDialog(Shell shell, Map<String, List<IArchimateDiagramModel>> byType, String type, Set<IArchimateDiagramModel> preferred,
            IFolder root, IFolder folder) {
        super(shell);
        this.byType = byType;
        this.type = type;
        this.preferred = preferred;
        this.root = root;
        this.folder = folder;
    }

    String type() {
        return type;
    }

    List<IArchimateDiagramModel> views() {
        return views;
    }

    String name() {
        return name;
    }

    IFolder folder() {
        return folder;
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(CombineViewsHandler.TITLE);
    }

    @Override
    protected boolean isResizable() {
        return true;
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        Label intro = new Label(area, SWT.WRAP);
        intro.setText("Makes one new view with what is on the ticked views, each element drawn once (or once in each figure it is nested in)."
                + " The ticked views are not changed.");
        GridDataFactory.fillDefaults().grab(true, false).hint(520, SWT.DEFAULT).applyTo(intro);

        new Label(area, SWT.NONE).setText("Diagram type:");
        typeCombo = new Combo(area, SWT.READ_ONLY);
        typeCombo.setItems(byType.keySet().toArray(String[]::new));
        typeCombo.setText(type);
        GridDataFactory.fillDefaults().grab(true, false).applyTo(typeCombo);

        new Label(area, SWT.NONE).setText("Views to combine (two or more):");
        table = new Table(area, SWT.CHECK | SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL);
        table.setHeaderVisible(true);
        new TableColumn(table, SWT.LEFT).setText("View");
        new TableColumn(table, SWT.LEFT).setText("Folder");
        GridDataFactory.fillDefaults().grab(true, true).hint(SWT.DEFAULT, 170).applyTo(table);
        table.addListener(SWT.Selection, e -> update());

        new Label(area, SWT.NONE).setText("Name of the new view:");
        nameText = new Text(area, SWT.BORDER);
        GridDataFactory.fillDefaults().grab(true, false).applyTo(nameText);
        nameText.addListener(SWT.Modify, e -> update());

        new Label(area, SWT.NONE).setText("Folder:");
        tree = new Tree(area, SWT.BORDER | SWT.SINGLE);
        GridDataFactory.fillDefaults().grab(true, true).hint(SWT.DEFAULT, 150).applyTo(tree);
        add(new TreeItem(tree, SWT.NONE), root);
        tree.getItem(0).setExpanded(true);
        tree.addListener(SWT.Selection, e -> update());

        typeCombo.addListener(SWT.Selection, e -> showType());
        showType();
        return area;
    }

    private void add(TreeItem item, IFolder of) {
        item.setText(of.getName());
        item.setData(of);
        for(IFolder child : of.getFolders()) {
            add(new TreeItem(item, SWT.NONE), child);
        }
        if(of == folder) {
            tree.setSelection(item);
        }
    }

    /** Lists the views of the type chosen, and proposes a name as long as none was typed. */
    private void showType() {
        type = typeCombo.getText();
        List<IArchimateDiagramModel> all = byType.get(type);
        boolean some = all.stream().filter(preferred::contains).count() > 1;
        table.removeAll();
        for(IArchimateDiagramModel view : all) {
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(new String[] { view.getName(), ImportIntoModel.folderPath(view) });
            item.setData(view);
            item.setChecked(!some || preferred.contains(view));
        }
        for(TableColumn column : table.getColumns()) {
            column.pack();
        }
        if(nameText.getText().equals(proposed)) {
            proposed = type + " - combined";
            nameText.setText(proposed);
        }
        update();
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IDialogConstants.OK_ID, "Combine", true);
        createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
        update();
    }

    private void update() {
        if(getButton(IDialogConstants.OK_ID) != null) {
            getButton(IDialogConstants.OK_ID).setEnabled(!nameText.getText().isBlank() && tree.getSelectionCount() == 1
                    && Arrays.stream(table.getItems()).filter(TableItem::getChecked).count() > 1);
        }
    }

    @Override
    protected void okPressed() {
        List<IArchimateDiagramModel> ticked = new ArrayList<>();
        for(TableItem item : table.getItems()) {
            if(item.getChecked()) {
                ticked.add((IArchimateDiagramModel)item.getData());
            }
        }
        views = ticked;
        name = nameText.getText().strip();
        folder = (IFolder)tree.getSelection()[0].getData();
        super.okPressed();
    }
}
