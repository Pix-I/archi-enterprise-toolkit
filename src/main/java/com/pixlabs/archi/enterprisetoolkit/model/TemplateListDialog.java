package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.eclipse.core.runtime.ILog;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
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
import org.eclipse.swt.widgets.Text;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;

/**
 * The top menu's Patterns... and Technology stacks... windows: the templates of the patterns
 * model in a list (a search box filters it), and Import, which asks the element(s) standing
 * for {source} (and {target}) and pastes the selected template onto the open view as drawn
 * (see {@link TemplatePaste}).
 */
final class TemplateListDialog extends Dialog {

    enum Kind {
        PATTERNS("Patterns", new String[] {"Name", "{source}", "{target}", "Adds"}),
        STACKS("Technology stacks", new String[] {"Name", "Element types", "Technology stack", "Access channel"});

        final String title;
        final String[] columns;

        Kind(String title, String[] columns) {
            this.title = title;
            this.columns = columns;
        }
    }

    /** One row: what it shows, and what Import pastes. */
    record Row(String[] cells, IDiagramModelContainer root, EClass sourceType, EClass targetType) {
    }

    private static final int IMPORT = IDialogConstants.CLIENT_ID + 1;

    private final Kind kind;
    private final List<Row> rows;
    private final IArchimateDiagramModel view;
    private Table table;
    private Text search;
    private final List<Row> shown = new ArrayList<>();

    TemplateListDialog(Shell shell, Kind kind, List<Row> rows, IArchimateDiagramModel view) {
        super(shell);
        this.kind = kind;
        this.rows = rows;
        this.view = view;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    /** The rows of the kind, from the patterns model built into the plugin. */
    static List<Row> rows(Kind kind) throws Exception {
        List<Row> result = new ArrayList<>();
        if(kind == Kind.PATTERNS) {
            for(Patterns.Pattern p : Patterns.get()) {
                IDiagramModelContainer root = Patterns.root(p);
                result.add(new Row(new String[] {p.name(), label(type(p.sourceType())), label(type(p.targetType())), adds(root)},
                        root, type(p.sourceType()), type(p.targetType())));
            }
        }
        else {
            for(Patterns.Stack s : Patterns.stacks()) {
                List<String> types = new ArrayList<>();
                for(String t : s.types()) {
                    types.add(label(type(t)));
                }
                types.sort(null);
                result.add(new Row(new String[] {s.name(), String.join(", ", types), rule(s, "technology-stack"), rule(s, StatusProperty.accessChannel().propertyName())},
                        Patterns.root(s), type(s.sourceType()), null));
            }
        }
        return result;
    }

    private static String rule(Patterns.Stack stack, String key) {
        List<String> values = new ArrayList<>();
        for(Patterns.Match m : stack.match()) {
            if(m.key() != null && m.key().strip().equalsIgnoreCase(key)) {
                values.add(m.value());
            }
        }
        return String.join(", ", values);
    }

    /** The names of the elements the template adds besides {source} and {target}. */
    private static String adds(IDiagramModelContainer root) {
        List<String> names = new ArrayList<>();
        for(var it = root.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() != null) {
                String name = figure.getArchimateElement().getName() == null ? "" : figure.getArchimateElement().getName().strip();
                if(!name.equals("{source}") && !name.equals("{target}") && !names.contains(name)) {
                    names.add(name);
                }
            }
        }
        return String.join(", ", names);
    }

    private static EClass type(String name) {
        return name == null || name.isBlank() ? null : (EClass)IArchimatePackage.eINSTANCE.getEClassifier(name);
    }

    static String label(EClass type) {
        return type == null ? "" : RuleFixes.type(type);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(kind.title);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));
        Label note = new Label(area, SWT.WRAP);
        note.setText(view == null
                ? "Open a view to import into: Import pastes the selected template onto the open view."
                : "Import pastes the selected template onto \"" + view.getName() + "\", below what it holds, asking which elements are {source}"
                        + (kind == Kind.PATTERNS ? " and {target}." : "."));
        note.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        search = new Text(area, SWT.SEARCH | SWT.ICON_SEARCH | SWT.ICON_CANCEL);
        search.setMessage("Search");
        search.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        search.addModifyListener(e -> fill());
        table = new Table(area, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 760;
        data.heightHint = 320;
        table.setLayoutData(data);
        int[] widths = kind == Kind.PATTERNS ? new int[] {200, 150, 150, 260} : new int[] {220, 200, 160, 160};
        for(int i = 0; i < kind.columns.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(kind.columns[i]);
            column.setWidth(widths[i]);
        }
        table.addListener(SWT.Selection, e -> update());
        table.addListener(SWT.DefaultSelection, e -> importSelected());
        fill();
        return area;
    }

    private void fill() {
        String wanted = search.getText().strip().toLowerCase(Locale.ROOT);
        table.removeAll();
        shown.clear();
        for(Row row : rows) {
            if(!wanted.isEmpty() && !String.join(" ", row.cells()).toLowerCase(Locale.ROOT).contains(wanted)) {
                continue;
            }
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(row.cells());
            shown.add(row);
        }
        update();
    }

    private void update() {
        if(getButton(IMPORT) != null) {
            getButton(IMPORT).setEnabled(view != null && table.getSelectionIndex() >= 0);
        }
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, IMPORT, "Import", false);
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, true);
        update();
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == IMPORT) {
            importSelected();
        }
        else if(buttonId == IDialogConstants.CLOSE_ID) {
            close();
        }
        else {
            super.buttonPressed(buttonId);
        }
    }

    private void importSelected() {
        int index = table.getSelectionIndex();
        if(view == null || index < 0) {
            return;
        }
        Row row = shown.get(index);
        TemplateEndsDialog ends = new TemplateEndsDialog(getShell(), row.cells()[0], view, row.sourceType(), row.targetType());
        if(ends.open() != OK) {
            return;
        }
        try {
            IArchimateElement source = TemplatePaste.end(view.getArchimateModel(), row.sourceType(), ends.sourceName());
            IArchimateElement target = row.targetType() == null ? null
                    : TemplatePaste.end(view.getArchimateModel(), row.targetType(), ends.targetName());
            TemplatePaste.Planned planned = TemplatePaste.plan(row.root(), view, source, target);
            if(view.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(planned.command());
            }
            else {
                planned.command().execute();
            }
            MessageDialog.openInformation(getShell(), kind.title, "\"" + row.cells()[0] + "\" was pasted onto \"" + view.getName() + "\"."
                    + (planned.created().isEmpty() ? "" : "\n\nCreated in the model: " + String.join(", ", planned.created()) + ".")
                    + "\n\nEdit > Undo removes it.");
        }
        catch(RuntimeException ex) {
            ILog.of(TemplateListDialog.class).error("Could not import " + row.cells()[0], ex);
            MessageDialog.openError(getShell(), kind.title, "Could not import \"" + row.cells()[0] + "\":\n" + ex.getMessage());
        }
    }
}
