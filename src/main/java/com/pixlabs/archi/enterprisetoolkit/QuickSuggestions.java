package com.pixlabs.archi.enterprisetoolkit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.action.ContributionItem;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.IHandlerService;

import com.pixlabs.archi.enterprisetoolkit.MenuEntries.Entry;

/**
 * Puts what the user usually does in this situation ({@link ActionLearning}) at the top of
 * Quick actions, above a separator: up to four actions. One Quick actions already has moves up
 * there; another one is an entry of the selection's right-click menu, Archi's or the plugin's,
 * that is there and not greyed out now. With nothing learnt yet, the menu stays as plugin.xml has it.
 * <p>
 * The item itself is empty: it waits for the menu to be filled, then changes it.
 */
public class QuickSuggestions extends ContributionItem {

    private static final int MOST = 4;
    private static final String MARK = QuickSuggestions.class.getName();
    /** On an entry moved to the top: the command it runs. */
    static final String RUNS = MARK + ".runs";

    @Override
    public boolean isDynamic() {
        return true;
    }

    @Override
    public void fill(Menu menu, int index) {
        if(menu.getData(MARK) == null) {
            menu.setData(MARK, Boolean.TRUE);
            menu.addListener(SWT.Show, e -> {
                try {
                    suggest(menu);
                }
                catch(RuntimeException ex) {
                    ILog.of(QuickSuggestions.class).error("No suggestions in Quick actions", ex);
                }
            });
        }
    }

    /** Whether the menu item is a suggestion: it runs another entry or a command, which is what counts as used. */
    static boolean isOne(MenuItem item) {
        return item.getData(MARK) != null;
    }

    private static void suggest(Menu menu) {
        if(menu.getItemCount() == 0 || isOne(menu.getItem(0))) {
            return; // shown again: already there
        }
        tidySeparators(menu); // this item, though empty, makes JFace keep a separator that comes first
        IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
        List<String> usual = ActionLearning.isOn() ? ActionLearning.suggest(ActionSituations.of(window)) : List.of();
        if(usual.isEmpty()) {
            return;
        }
        Map<String, MenuItem> here = new HashMap<>();
        for(MenuItem item : menu.getItems()) {
            String id = MenuEntries.action(item);
            if(id != null && item.isEnabled()) {
                here.put(id, item);
            }
        }
        List<String> elsewhere = new ArrayList<>(usual);
        elsewhere.removeAll(here.keySet());
        // the right-click menu: the one Quick actions is open in, or, for its shortcut, that of the view or model tree
        Menu open = menu.getParentMenu();
        Control control = ActionSituations.control(window);
        Menu context = open != null ? open : control == null ? null : control.getMenu();
        Map<String, Entry> entries = elsewhere.isEmpty() ? Map.of() : MenuEntries.find(context, open != null, elsewhere);

        Map<String, Runnable> added = new LinkedHashMap<>();
        for(String id : usual) {
            if(added.size() < MOST && (here.containsKey(id) || entries.containsKey(id))) {
                int at = added.size();
                added.put(id, here.containsKey(id) ? () -> moveUp(here.get(id), id, at, window) : () -> add(menu, entries.get(id), at));
            }
        }
        if(!added.isEmpty()) {
            added.values().forEach(Runnable::run);
            new MenuItem(menu, SWT.SEPARATOR, added.size());
            tidySeparators(menu);
        }
    }

    private static MenuItem suggestion(Menu menu, int style, String text, int at) {
        MenuItem item = new MenuItem(menu, style, at);
        item.setText(text);
        item.setToolTipText("You often do this here");
        item.setData(MARK, Boolean.TRUE);
        return item;
    }

    /** SWT items can't be moved: a new one takes over the old one's submenu or command. */
    private static void moveUp(MenuItem old, String command, int at, IWorkbenchWindow window) {
        Menu submenu = old.getMenu();
        MenuItem item = suggestion(old.getParent(), submenu == null ? SWT.PUSH : SWT.CASCADE, old.getText(), at);
        if(submenu != null) {
            old.setMenu(null);
            item.setMenu(submenu);
        }
        else {
            item.setData(RUNS, command);
            item.addListener(SWT.Selection, e -> e.display.asyncExec(() -> {
                try {
                    window.getService(IHandlerService.class).executeCommand(command, null);
                }
                catch(Exception ex) {
                    ILog.of(QuickSuggestions.class).error("Could not run " + command, ex);
                }
            }));
        }
        old.dispose();
    }

    /** An entry of the right-click menu, run there once this menu is closed. */
    private static void add(Menu menu, Entry entry, int at) {
        suggestion(menu, SWT.PUSH, entry.label().replace("&", "&&") + (entry.shortcut().isEmpty() ? "" : "\t" + entry.shortcut()), at)
                .addListener(SWT.Selection, e -> e.display.asyncExec(() -> MenuEntries.run(entry)));
    }

    /** No separator first, last or after another one, as left by this item and the entries moved up. */
    private static void tidySeparators(Menu menu) {
        boolean open = false;
        MenuItem last = null;
        for(MenuItem item : menu.getItems()) {
            boolean separator = (item.getStyle() & SWT.SEPARATOR) != 0;
            if(separator && !open) {
                item.dispose();
                continue;
            }
            open = !separator;
            last = item;
        }
        if(last != null && !open) {
            last.dispose();
        }
    }
}
