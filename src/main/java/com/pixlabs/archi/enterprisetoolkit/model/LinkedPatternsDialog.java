package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Canvas;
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

/**
 * Linked patterns: the technical patterns and technology stacks linked to an application
 * ({<application>} in the patterns model), with a preview of the selected one and its
 * documentation. Apply pattern pastes it onto the view that was active when the window opened,
 * with the application as {source}: for a technical pattern it first asks each target (an
 * element of the model, the source's related ones offered first, or a typed name, created).
 * Each paste is one undo step.
 */
final class LinkedPatternsDialog extends Dialog {

    static final String TITLE = "Linked patterns";
    private static final int APPLY = IDialogConstants.CLIENT_ID + 1;

    private final String application;
    /** The application component in the model, or null (Application referential: an application of the CSV only). */
    private final IArchimateElement element;
    private final List<LinkedPatterns.Linked> linked;
    private final IArchimateDiagramModel view;
    private Table table;
    private Canvas preview;
    private Text documentation;
    private final Map<LinkedPatterns.Linked, Image> previews = new IdentityHashMap<>();

    LinkedPatternsDialog(Shell shell, String application, IArchimateElement element, List<LinkedPatterns.Linked> linked, IArchimateDiagramModel view) {
        super(shell);
        this.application = application;
        this.element = element;
        this.linked = linked;
        this.view = view;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    /**
     * Opens the window for the application, or says there is nothing linked to it. element: the
     * model's application component, or null; view: the active view, or null.
     */
    static void open(Shell shell, String application, IArchimateElement element, IArchimateDiagramModel view) {
        List<LinkedPatterns.Linked> linked;
        try {
            linked = LinkedPatterns.of(LinkedPatterns.names(application));
        }
        catch(Exception ex) {
            ILog.of(LinkedPatternsDialog.class).error("Could not read the patterns model", ex);
            MessageDialog.openError(shell, TITLE, "Could not read the patterns model:\n" + ex.getMessage());
            return;
        }
        if(linked.isEmpty()) {
            List<String> names = LinkedPatterns.names(application);
            String others;
            try {
                java.util.Set<String> linkedTo = LinkedPatterns.applications();
                others = linkedTo.isEmpty() ? "No pattern of the patterns model is linked to an application yet."
                        : "Patterns are linked to: " + String.join(", ", linkedTo) + ".";
            }
            catch(Exception ex) {
                others = "";
            }
            MessageDialog.openInformation(shell, TITLE, "No pattern or technology stack is linked to \"" + application + "\".\n\n"
                    + "A pattern is linked to it when its {source} is named "
                    + String.join(" or ", names.stream().map(n -> "{" + n + "}").toList()) + " in the patterns model.\n\n" + others);
            return;
        }
        new LinkedPatternsDialog(shell, application, element, linked, view).open();
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE + " of " + application);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));
        Label note = new Label(area, SWT.WRAP);
        note.setText(view == null
                ? "The patterns and technology stacks linked to \"" + application + "\". Open a view to apply one: Apply pattern draws it on the active view."
                : "The patterns and technology stacks linked to \"" + application + "\". Apply pattern draws the selected one on \"" + view.getName()
                        + "\" with \"" + application + "\" as {source}, asking each target (pick one, or type a name to create it).");
        GridData noteData = new GridData(SWT.FILL, SWT.TOP, true, false);
        noteData.widthHint = 900;
        note.setLayoutData(noteData);
        SashForm sash = new SashForm(area, SWT.HORIZONTAL);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 1000;
        data.heightHint = 380;
        sash.setLayoutData(data);
        table = new Table(sash, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        String[] columns = {"Name", "Kind", "{source}", "Targets"};
        int[] widths = {200, 130, 140, 200};
        for(int i = 0; i < columns.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(columns[i]);
            column.setWidth(widths[i]);
        }
        for(LinkedPatterns.Linked each : linked) {
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(new String[] {each.name(), each.kind(), TemplateViews.label(each.row().sourceType()), each.targets()});
        }
        Composite right = new Composite(sash, SWT.NONE);
        GridLayout rightLayout = new GridLayout(1, false);
        rightLayout.marginWidth = 0;
        rightLayout.marginHeight = 0;
        right.setLayout(rightLayout);
        preview = new Canvas(right, SWT.BORDER | SWT.DOUBLE_BUFFERED);
        preview.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        preview.setBackground(preview.getDisplay().getSystemColor(SWT.COLOR_WHITE));
        preview.addPaintListener(e -> paintPreview(e.gc));
        preview.addListener(SWT.Resize, e -> preview.redraw());
        preview.addDisposeListener(e -> {
            previews.values().forEach(image -> {
                if(image != null) {
                    image.dispose();
                }
            });
            previews.clear();
        });
        new Label(right, SWT.NONE).setText("Documentation:");
        documentation = new Text(right, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL | SWT.READ_ONLY);
        GridData documentationData = new GridData(SWT.FILL, SWT.FILL, true, false);
        documentationData.heightHint = 110;
        documentationData.widthHint = 200;
        documentation.setLayoutData(documentationData);
        sash.setWeights(new int[] {60, 40});
        table.addListener(SWT.Selection, e -> update());
        table.addListener(SWT.DefaultSelection, e -> apply());
        if(table.getItemCount() > 0) {
            table.select(0);
        }
        return area;
    }

    private void paintPreview(GC gc) {
        int index = table.getSelectionIndex();
        Image image = index < 0 ? null : previews.computeIfAbsent(linked.get(index), l -> TemplateImages.render(preview.getDisplay(), l.row().root()));
        TemplateImages.paint(gc, preview.getClientArea(), image, index < 0 ? "Select a pattern to preview it." : "No preview for this pattern.");
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, APPLY, "Apply pattern", false);
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, true);
        update();
    }

    private void update() {
        if(getButton(APPLY) != null) {
            getButton(APPLY).setEnabled(view != null && table.getSelectionIndex() >= 0);
        }
        if(preview != null) {
            preview.redraw();
        }
        if(documentation != null) {
            int index = table.getSelectionIndex();
            documentation.setText(index < 0 ? "" : TemplateListDialog.documentationOf(linked.get(index).row()));
        }
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == APPLY) {
            apply();
        }
        else if(buttonId == IDialogConstants.CLOSE_ID) {
            close();
        }
        else {
            super.buttonPressed(buttonId);
        }
    }

    private void apply() {
        int index = table.getSelectionIndex();
        if(view != null && index >= 0) {
            apply(getShell(), TITLE, linked.get(index), application, element, view);
        }
    }

    /**
     * Applies a linked template onto the view, the application as {source} (the
     * right-clicked component when it is of {source}'s type and in the view's model, else the
     * model's element of that type and name, else a new one); a technical pattern's targets are
     * asked first.
     */
    static void apply(Shell shell, String title, LinkedPatterns.Linked chosen, String application, IArchimateElement element, IArchimateDiagramModel view) {
        TemplateListDialog.Row row = chosen.row();
        IArchimateElement source = element != null && element.eClass() == row.sourceType() && element.getArchimateModel() == view.getArchimateModel()
                ? element : TemplatePaste.end(view.getArchimateModel(), row.sourceType(), application);
        Map<String, IArchimateElement> targets = new LinkedHashMap<>();
        if(!row.targets().isEmpty()) {
            TemplateEndsDialog ends = new TemplateEndsDialog(shell, chosen.name(), view, row.sourceType(), row.targets(),
                    source.getName(), LinkedPatterns.defaultTargets(source, row.targets(), view), "Apply");
            if(ends.open() != OK) {
                return;
            }
            row.targets().forEach((key, type) -> targets.put(key, TemplatePaste.end(view.getArchimateModel(), type, ends.targetNames().get(key))));
        }
        try {
            TemplatePaste.Planned planned = TemplatePaste.plan(row.root(), view, source, targets);
            if(view.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(planned.command());
            }
            else {
                planned.command().execute();
            }
            MessageDialog.openInformation(shell, title, "\"" + chosen.name() + "\" was applied to \"" + source.getName() + "\" on \""
                    + view.getName() + "\"."
                    + (planned.created().isEmpty() ? "" : "\n\nCreated in the model: " + String.join(", ", planned.created()) + ".")
                    + "\n\nEdit > Undo removes it.");
        }
        catch(java.util.concurrent.CancellationException ex) {
            // cancelled at a technology stack change: nothing applied
        }
        catch(RuntimeException ex) {
            ILog.of(LinkedPatternsDialog.class).error("Could not apply " + chosen.name(), ex);
            MessageDialog.openError(shell, title, "Could not apply \"" + chosen.name() + "\":\n" + ex.getMessage());
        }
    }
}
