package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CCombo;
import org.eclipse.swt.custom.TableEditor;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.archimatetool.editor.ui.ArchiLabelProvider;
import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IFolder;

/**
 * Asks which model to import the views into, and which of their elements to merge
 * into the possible duplicates found there (ticked rows are merged).
 */
public class ImportIntoModelDialog extends Dialog {

    /**
     * The model chosen, the merges (element of the views -> element of the chosen model)
     * and the folder for the views: one of the model's, or the name of a new one (both null
     * when they keep their folders).
     */
    public record Choice(IArchimateModel target, Map<IArchimateElement, IArchimateElement> merges, String newFolder, IFolder folder) {
    }

    /** The folder name offered for several views (one view: its own name). */
    static final String DEFAULT_FOLDER = "Imported views";

    private final List<? extends IDiagramModel> views;
    private final List<IArchimateModel> targets;
    /** The folder to start with, or null. */
    private final IFolder start;
    private Combo modelCombo;
    private Button newFolderButton;
    private Text folderName;
    private Label summary;
    private Table table;
    private Composite selectButtons;
    private final List<TableEditor> editors = new ArrayList<>();
    private List<ImportIntoModel.Match> matches = List.of();
    /** The candidate chosen for each row (index into Match.candidates). */
    private int[] chosen = new int[0];
    private Choice choice;

    ImportIntoModelDialog(Shell parent, List<? extends IDiagramModel> views, List<IArchimateModel> targets, IFolder start) {
        super(parent);
        this.views = views;
        this.targets = targets;
        this.start = start;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    /** The choice, or null when cancelled. */
    public static Choice ask(Shell parent, List<? extends IDiagramModel> views, List<IArchimateModel> targets, IFolder start) {
        ImportIntoModelDialog dialog = new ImportIntoModelDialog(parent, views, targets, start);
        return dialog.open() == OK ? dialog.choice : null;
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Import into other model");
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(2, false));

        Label intro = new Label(area, SWT.WRAP);
        intro.setText("Import " + (views.size() == 1 ? "the view \"" + views.get(0).getName() + "\"" : views.size() + " views")
                + " (" + ImportIntoModel.conceptsOn(views).size() + " elements and relationships) into:");
        GridData introData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        introData.widthHint = 740;
        intro.setLayoutData(introData);

        new Label(area, SWT.NONE).setText("Model:");
        modelCombo = new Combo(area, SWT.READ_ONLY | SWT.DROP_DOWN);
        modelCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        for(IArchimateModel model : targets) {
            modelCombo.add(label(model));
        }
        modelCombo.select(start == null ? 0 : Math.max(0, targets.indexOf(start.getArchimateModel())));
        String startPath = startPath();

        newFolderButton = new Button(area, SWT.CHECK);
        newFolderButton.setText(startPath == null ? "Put the views in a new folder named:" : "Put the views in the folder:");
        String ownName = views.size() == 1 ? views.get(0).getName() : null;
        folderName = new Text(area, SWT.BORDER);
        // a "/" in the view's name is not meant as a subfolder
        String newName = ownName == null || ownName.isBlank() ? DEFAULT_FOLDER : ownName.replaceAll("\\s*/\\s*", " - ");
        folderName.setText(startPath == null ? newName : startPath);
        folderName.setToolTipText("A / makes a subfolder: Sales/Orders puts the views in Orders, inside Sales.");
        newFolderButton.setSelection(startPath != null);
        folderName.setEnabled(startPath != null);
        folderName.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        newFolderButton.addListener(SWT.Selection, e -> folderName.setEnabled(newFolderButton.getSelection()));
        modelCombo.addListener(SWT.Selection, e -> {
            // the folder to start with is only in its own model; what the user typed stays
            boolean own = start != null && target() == start.getArchimateModel();
            if(startPath != null && folderName.getText().equals(own ? newName : startPath)) {
                folderName.setText(own ? startPath : newName);
                newFolderButton.setSelection(own);
                folderName.setEnabled(own);
            }
            refresh();
        });

        new Label(area, SWT.NONE);
        new Label(area, SWT.NONE).setText("A / makes a subfolder, e.g. Sales/Orders.");

        summary = new Label(area, SWT.WRAP);
        GridData summaryData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        summaryData.widthHint = 740;
        summary.setLayoutData(summaryData);

        table = new Table(area, SWT.CHECK | SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        GridData tableData = new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1);
        tableData.heightHint = 12 * table.getItemHeight();
        table.setLayoutData(tableData);
        for(String[] column : new String[][] { { "Element", "280" }, { "Type", "150" }, { "Merge into (in the chosen model)", "300" } }) {
            TableColumn tableColumn = new TableColumn(table, SWT.LEFT);
            tableColumn.setText(column[0]);
            tableColumn.setWidth(Integer.parseInt(column[1]));
        }

        selectButtons = new Composite(area, SWT.NONE);
        selectButtons.setLayout(new GridLayout(2, true));
        selectButtons.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false, 2, 1));
        Button all = new Button(selectButtons, SWT.PUSH);
        all.setText("Merge all");
        all.addListener(SWT.Selection, e -> check(true));
        Button none = new Button(selectButtons, SWT.PUSH);
        none.setText("Merge none");
        none.addListener(SWT.Selection, e -> check(false));

        refresh();
        return area;
    }

    /** "Model name (file.archimate)" when two open models share a name. */
    private String label(IArchimateModel model) {
        String name = model.getName();
        long same = targets.stream().filter(m -> m.getName() != null && m.getName().equals(name)).count();
        return same > 1 && model.getFile() != null ? name + "  (" + model.getFile().getName() + ")" : name;
    }

    /** "Sales/Orders" for a start folder inside the Views folder, null for any other: it can't hold views, or is where they go anyway. */
    private String startPath() {
        if(start == null || !targets.contains(start.getArchimateModel())) {
            return null;
        }
        String path = start.getName();
        IFolder top = start;
        while(top.eContainer() instanceof IFolder parent) {
            top = parent;
            if(top.eContainer() instanceof IFolder) {
                path = top.getName() + "/" + path;
            }
        }
        return top != start && top.getType() == FolderType.DIAGRAMS ? path : null;
    }

    private IArchimateModel target() {
        return targets.get(Math.max(0, modelCombo.getSelectionIndex()));
    }

    /** Finds the duplicates in the chosen model and lists them. */
    private void refresh() {
        editors.forEach(editor -> {
            if(editor.getEditor() != null) {
                editor.getEditor().dispose();
            }
            editor.dispose();
        });
        editors.clear();
        table.removeAll();

        IArchimateModel target = target();
        matches = ImportIntoModel.matches(views, target);
        chosen = new int[matches.size()];
        if(matches.isEmpty()) {
            summary.setText("No possible duplicates in \"" + target.getName() + "\": every element will be copied.");
        }
        else {
            summary.setText(matches.size() + (matches.size() == 1 ? " element looks" : " elements look") + " like elements already in \""
                    + target.getName() + "\". Ticked ones are merged: the imported view uses the existing element, which gets the properties"
                    + " it does not have (and the documentation if it has none). Unticked ones are copied as new elements."
                    + " Relationships that already exist between merged elements are reused.");
        }
        for(int i = 0; i < matches.size(); i++) {
            ImportIntoModel.Match match = matches.get(i);
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(0, match.element().getName());
            item.setText(1, typeName(match.element()));
            item.setChecked(match.merge());
            if(match.candidates().size() == 1) {
                item.setText(2, describe(match, 0));
            }
            else {
                int row = i;
                CCombo combo = new CCombo(table, SWT.READ_ONLY | SWT.FLAT);
                for(int c = 0; c < match.candidates().size(); c++) {
                    combo.add(describe(match, c));
                }
                combo.select(0);
                combo.addListener(SWT.Selection, e -> {
                    chosen[row] = combo.getSelectionIndex();
                    table.getItem(row).setChecked(true);
                });
                TableEditor editor = new TableEditor(table);
                editor.grabHorizontal = true;
                editor.setEditor(combo, item, 2);
                editors.add(editor);
            }
        }
        table.setEnabled(!matches.isEmpty());
        selectButtons.setVisible(!matches.isEmpty());
        summary.getParent().layout(true, true);
    }

    /** "Business Actor"; the class name when Archi's labels are not available. */
    private static String typeName(IArchimateElement element) {
        try {
            return ArchiLabelProvider.INSTANCE.getDefaultName(element.eClass());
        }
        catch(RuntimeException | LinkageError ex) {
            return element.eClass().getName();
        }
    }

    /** "Customer (Business / Sales)", noting a same-id or bracket match. */
    private static String describe(ImportIntoModel.Match match, int index) {
        IArchimateElement candidate = match.candidates().get(index);
        String path = ImportIntoModel.folderPath(candidate);
        String how = candidate.getId().equals(match.element().getId()) ? "same element"
                : DuplicateNames.match(match.element(), candidate) == DuplicateNames.Match.BRACKETS ? "similar name" : null;
        return candidate.getName() + (path.isEmpty() ? "" : "  (" + path + ")") + (how == null ? "" : "  [" + how + "]");
    }

    private void check(boolean on) {
        for(TableItem item : table.getItems()) {
            item.setChecked(on);
        }
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IDialogConstants.OK_ID, "Import", true);
        createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
    }

    @Override
    protected void okPressed() {
        Map<IArchimateElement, IArchimateElement> merges = new LinkedHashMap<>();
        for(int i = 0; i < matches.size(); i++) {
            if(table.getItem(i).getChecked()) {
                merges.put(matches.get(i).element(), matches.get(i).candidates().get(chosen[i]));
            }
        }
        String folder = null;
        // the start folder itself, not one found by its name
        boolean useStart = newFolderButton.getSelection() && start != null && target() == start.getArchimateModel()
                && folderName.getText().equals(startPath());
        if(newFolderButton.getSelection() && !useStart) {
            folder = folderName.getText().trim();
            if(ImportIntoModel.folderNames(folder).isEmpty()) {
                folder = DEFAULT_FOLDER;
            }
        }
        choice = new Choice(target(), merges, folder, useStart ? start : null);
        super.okPressed();
    }
}
