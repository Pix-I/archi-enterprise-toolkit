package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;

import com.archimatetool.editor.ui.ArchiLabelProvider;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IFolder;

/**
 * Asks whether to merge an element into one of its possible duplicates, and whether
 * relationships the other element already has are combined with its own ("Merge and
 * combine relationships") or kept side by side ("Merge").
 */
class MergeDialog extends Dialog {

    /** The element to merge into, and whether to combine the relationships it already has. */
    record Choice(IArchimateElement keep, boolean combineRelationships) {
    }

    private static final int KEEP_BOTH = IDialogConstants.CLIENT_ID + 1;
    private static final int COMBINE = IDialogConstants.CLIENT_ID + 2;

    private final IArchimateElement element;
    private final List<IArchimateElement> duplicates;
    private org.eclipse.swt.widgets.List list;
    private Label same;
    private Choice chosen;

    private MergeDialog(Shell parent, IArchimateElement element, List<IArchimateElement> duplicates) {
        super(parent);
        this.element = element;
        this.duplicates = duplicates;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    /** The element to merge into and how, or null to keep both. */
    static Choice ask(Shell parent, IArchimateElement element, List<IArchimateElement> duplicates) {
        MergeDialog dialog = new MergeDialog(parent, element, duplicates);
        return dialog.open() == OK ? dialog.chosen : null;
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Possible duplicate");
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));
        String type = ArchiLabelProvider.INSTANCE.getDefaultName(element.eClass());

        Label intro = new Label(area, SWT.WRAP);
        GridData introData = new GridData(SWT.FILL, SWT.TOP, true, false);
        introData.widthHint = 520;
        intro.setLayoutData(introData);
        intro.setText("\"" + element.getName() + "\" looks like " + (duplicates.size() == 1 ? "an existing " + type : duplicates.size() + " existing elements of type " + type)
                + ". Merge it into " + (duplicates.size() == 1 ? "it?" : "the one selected below?")
                + "\n\nMerging moves its relationships, its places on views, the properties the other element does not have and its documentation"
                + " to the other element, then deletes \"" + element.getName() + "\". You can undo it.");

        list = new org.eclipse.swt.widgets.List(area, SWT.SINGLE | SWT.BORDER | SWT.V_SCROLL);
        GridData listData = new GridData(SWT.FILL, SWT.FILL, true, true);
        listData.heightHint = Math.min(8, duplicates.size()) * list.getItemHeight() + 6;
        list.setLayoutData(listData);
        for(IArchimateElement duplicate : duplicates) {
            list.add(duplicate.getName() + "    (" + path(duplicate) + ")");
        }
        list.select(0);
        list.addListener(SWT.Selection, e -> updateSame());

        same = new Label(area, SWT.WRAP);
        GridData sameData = new GridData(SWT.FILL, SWT.TOP, true, false);
        sameData.widthHint = 520;
        same.setLayoutData(sameData);
        return area;
    }

    /** "Application / Sales" for an element in the Sales folder under Application. */
    private static String path(IArchimateElement element) {
        List<String> names = new ArrayList<>();
        for(Object parent = element.eContainer(); parent instanceof IFolder folder; parent = folder.eContainer()) {
            names.add(0, folder.getName());
        }
        return String.join(" / ", names);
    }

    /** Says how many relationships the selected element already has, and enables "combine" when there are some. */
    private void updateSame() {
        IArchimateElement keep = duplicates.get(Math.max(0, list.getSelectionIndex()));
        int count = DuplicateNames.sameRelationships(element, keep);
        same.setText(count == 0 ? "\"" + keep.getName() + "\" has none of the same relationships."
                : "\"" + keep.getName() + "\" already has " + (count == 1 ? "1 of the same relationships" : count + " of the same relationships")
                        + " (same type, same other end, same or no name). \"Merge and combine relationships\" keeps one of each,"
                        + " with the lines on views, properties and documentation of both; \"Merge\" keeps both.");
        Button combine = getButton(COMBINE);
        if(combine != null) {
            combine.setEnabled(count > 0);
            getShell().setDefaultButton(count > 0 ? combine : getButton(IDialogConstants.OK_ID));
        }
        same.getParent().layout(true, true);
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, COMBINE, "Merge and combine relationships", false);
        createButton(parent, IDialogConstants.OK_ID, "Merge", true);
        createButton(parent, KEEP_BOTH, "Keep both", false);
        updateSame();
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == IDialogConstants.OK_ID || buttonId == COMBINE) {
            chosen = new Choice(duplicates.get(Math.max(0, list.getSelectionIndex())), buttonId == COMBINE);
            okPressed();
        }
        else {
            cancelPressed();
        }
    }
}
