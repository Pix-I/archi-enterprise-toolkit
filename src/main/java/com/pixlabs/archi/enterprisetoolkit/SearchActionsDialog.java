package com.pixlabs.archi.enterprisetoolkit;

import java.util.List;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.resource.FontDescriptor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.pixlabs.archi.enterprisetoolkit.MenuEntries.Entry;

/**
 * The Search actions window: a text box, and under it the menu entries matching what is typed
 * (see {@link ActionMatcher}), each marked "native" (Archi's) or "toolbox" (the plugin's). The
 * best one is selected: Enter runs it, the arrow keys choose another one.
 */
final class SearchActionsDialog extends Dialog {

    static final String TITLE = "Search actions";

    private static final int MOST = 60;

    private final ActionMatcher matcher;
    private Text text;
    private Table table;
    private Label about;
    private Font small;
    private Entry chosen;

    SearchActionsDialog(Shell parent, List<Entry> entries) {
        super(parent);
        this.matcher = new ActionMatcher(entries);
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    /** The entry to run, once the window is closed with Enter or a double-click. */
    Entry chosen() {
        return chosen;
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE);
    }

    @Override
    protected Point getInitialSize() {
        return new Point(760, 460);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        text = new Text(area, SWT.SEARCH | SWT.ICON_SEARCH | SWT.ICON_CANCEL);
        text.setMessage("What do you want to do?");
        text.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        table = new Table(area, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION | SWT.V_SCROLL);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        for(int width : new int[] { 310, 64, 250, 80 }) {
            new TableColumn(table, SWT.LEFT).setWidth(width);
        }
        small = FontDescriptor.createFrom(table.getFont()).increaseHeight(-2).createFont(table.getDisplay());
        table.addDisposeListener(e -> small.dispose());

        about = new Label(area, SWT.WRAP);
        GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
        data.heightHint = 2 * about.computeSize(SWT.DEFAULT, SWT.DEFAULT).y;
        data.widthHint = 400;
        about.setLayoutData(data);

        text.addListener(SWT.Modify, e -> refresh());
        text.addListener(SWT.KeyDown, this::arrows);
        // Enter: the search field's own event on some systems, the traversal on others
        text.addListener(SWT.Traverse, e -> {
            if(e.detail == SWT.TRAVERSE_RETURN) {
                e.doit = false;
                okPressed();
            }
        });
        table.addListener(SWT.Selection, e -> describe());
        table.addListener(SWT.DefaultSelection, e -> okPressed());
        refresh();
        return area;
    }

    /** No buttons: Enter runs, Escape closes. */
    @Override
    protected Control createButtonBar(Composite parent) {
        return new Label(parent, SWT.NONE);
    }

    /** The arrow keys move in the list while the text box keeps the focus. */
    private void arrows(Event event) {
        int by = switch(event.keyCode) {
            case SWT.ARROW_DOWN -> 1;
            case SWT.ARROW_UP -> -1;
            case SWT.PAGE_DOWN -> 10;
            case SWT.PAGE_UP -> -10;
            default -> 0;
        };
        if(by != 0 && table.getItemCount() > 0) {
            event.doit = false;
            table.setSelection(Math.clamp(table.getSelectionIndex() + by, 0, table.getItemCount() - 1));
            table.showSelection();
            describe();
        }
    }

    private void refresh() {
        List<Entry> found = matcher.find(text.getText());
        Color quiet = table.getDisplay().getSystemColor(SWT.COLOR_WIDGET_DISABLED_FOREGROUND);
        Color own = table.getDisplay().getSystemColor(SWT.COLOR_LINK_FOREGROUND);
        table.setRedraw(false);
        table.removeAll();
        for(Entry entry : found.subList(0, Math.min(MOST, found.size()))) {
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(new String[] { entry.label(), entry.toolbox() ? "toolbox" : "native", entry.where(), entry.shortcut() });
            item.setFont(1, small);
            item.setFont(2, small);
            if(!entry.enabled()) {
                item.setForeground(quiet);
            }
            else if(entry.toolbox()) {
                item.setForeground(1, own);
            }
            item.setData(entry);
        }
        if(table.getItemCount() > 0) {
            table.setSelection(0);
        }
        table.setRedraw(true);
        describe();
    }

    private Entry selected() {
        TableItem[] items = table.getSelection();
        return items.length == 0 ? null : (Entry)items[0].getData();
    }

    private void describe() {
        Entry entry = selected();
        about.setText(entry == null ? "Nothing matches. Try other words, or select something else first: some entries only show on what they apply to."
                : !entry.enabled() ? "Greyed out in the menus: it doesn't apply to what is selected."
                        : ActionMatcher.about(entry).replace("&", "&&"));
    }

    @Override
    protected void okPressed() {
        Entry entry = selected();
        if(entry != null && entry.enabled()) {
            chosen = entry;
            super.okPressed();
        }
    }
}
