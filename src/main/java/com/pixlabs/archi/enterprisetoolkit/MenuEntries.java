package com.pixlabs.archi.enterprisetoolkit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Shell;

/**
 * Every entry of Archi's menus as they are now: the right-click menu of what has the focus and
 * the menu bar (and macOS's application menu), Archi's own entries and the plugin's alike.
 * <p>
 * The menus are filled as if they were opened, without showing them, so the entries, their
 * names and whether they are greyed out are exactly those the user would see. Running one
 * opens its menu the same way again and picks it.
 */
final class MenuEntries {

    private static final String PLUGIN = "com.pixlabs.archi.enterprisetoolkit.";

    /**
     * An entry of a menu.
     *
     * @param root     the menu bar or right-click menu it was found in
     * @param path     the texts of its submenus and its own, as in the menus
     * @param label    its name; a choice of a submenu has the submenu's name first ("Set status: New")
     * @param where    the menus leading to it, for display
     * @param shortcut its keys, or ""
     * @param toolbox  whether it is the plugin's rather than Archi's
     * @param enabled  whether it can be run now
     */
    record Entry(Menu root, List<String> path, String label, String where, String shortcut, boolean toolbox, boolean enabled) {
    }

    private MenuEntries() {
    }

    /** The entries, those of the right-click menu first; an entry found in several menus is there once. */
    static List<Entry> of(Shell window, Control focus) {
        Map<String, Entry> entries = new LinkedHashMap<>();
        Menu context = contextMenu(focus);
        if(context != null) {
            collect(context, context, "Right-click", List.of(), List.of(), false, entries);
        }
        if(window.getMenuBar() != null) {
            collect(window.getMenuBar(), window.getMenuBar(), "", List.of(), List.of(), false, entries);
        }
        Menu application = window.getDisplay().getSystemMenu(); // macOS: About, Preferences...
        if(application != null) {
            collect(application, application, "Archi", List.of(), List.of(), false, entries);
        }
        return new ArrayList<>(entries.values());
    }

    /** The right-click menu of the control or the closest parent having one. */
    private static Menu contextMenu(Control focus) {
        for(Control control = focus; control != null && !(control instanceof Shell); control = control.getParent()) {
            if(control.getMenu() != null) {
                return control.getMenu();
            }
        }
        return null;
    }

    /**
     * @param names the submenus that say what an entry is (all but the top ones, "Archi Toolbox" and "Properties..."): with its own
     *              name, they tell whether it is the same entry as one of another menu
     */
    private static void collect(Menu root, Menu menu, String where, List<String> path, List<String> names, boolean toolbox,
            Map<String, Entry> entries) {
        send(menu, SWT.Show);
        try {
            for(MenuItem item : menu.getItems()) {
                String label = label(item.getText());
                if((item.getStyle() & SWT.SEPARATOR) != 0 || label.isEmpty()) {
                    continue;
                }
                List<String> itemPath = with(path, label);
                Menu submenu = item.getMenu();
                if(submenu != null) {
                    String id = submenu.getData(MenuManager.MANAGER_KEY) instanceof MenuManager manager ? String.valueOf(manager.getId()) : id(item);
                    if(!item.isEnabled() || id.equals(QuickActionsHandler.MENU)) {
                        continue; // Quick actions only repeats entries of the other menus
                    }
                    boolean own = toolbox || id.startsWith(PLUGIN);
                    boolean top = menu == root && where.isEmpty() || id.startsWith(PLUGIN + "toolbox.") || id.startsWith(PLUGIN + "properties.");
                    collect(root, submenu, where.isEmpty() ? label : where + " > " + label, itemPath, top ? names : with(names, label), own, entries);
                    continue;
                }
                String id = id(item);
                if(id.equals(SearchActionsHandler.COMMAND) || toolbox && label.startsWith("No ")) {
                    continue; // itself, and what an empty submenu of the plugin says: "No patterns (...)"
                }
                if(where.equals("Archi") && path.isEmpty() && !item.isListening(SWT.Selection)) {
                    continue; // Hide, Services...: the system's
                }
                boolean own = toolbox || id.startsWith(PLUGIN);
                // where Archi keeps one of the plugin's entries doesn't make it another entry
                List<String> key = own && !toolbox ? List.of() : names;
                String parent = String.join(" > ", names.stream().map(MenuEntries::plain).toList());
                String name = label.replaceAll("\\s+", " ");
                int tab = item.getText().indexOf('\t');
                Entry entry = new Entry(root, itemPath, parent.isEmpty() || name.startsWith(parent) ? name : parent + ": " + name, where,
                        tab < 0 ? "" : item.getText().substring(tab + 1), own, item.isEnabled());
                entries.merge(own + "\n" + String.join("\n", with(key, label)), entry,
                        (known, other) -> known.enabled() || !other.enabled() ? known : other);
            }
        }
        finally {
            send(menu, SWT.Hide);
        }
    }

    /**
     * Picks the entry in its menu.
     *
     * @return whether it is still there and not greyed out
     */
    static boolean run(Entry entry) {
        List<Menu> opened = new ArrayList<>();
        MenuItem found = null;
        try {
            Menu menu = entry.root();
            for(String label : entry.path()) {
                if(menu == null || menu.isDisposed()) {
                    return false;
                }
                send(menu, SWT.Show);
                opened.add(menu);
                found = null;
                for(MenuItem item : menu.getItems()) {
                    if(label(item.getText()).equals(label) && (found == null || !found.isEnabled())) {
                        found = item;
                    }
                }
                if(found == null || !found.isEnabled()) {
                    return false;
                }
                menu = found.getMenu();
            }
        }
        finally {
            // as when an entry is clicked: the menus close, then the entry runs
            for(int i = opened.size() - 1; i >= 0; i--) {
                send(opened.get(i), SWT.Hide);
            }
        }
        if(found == null || found.isDisposed()) {
            return false;
        }
        if((found.getStyle() & SWT.CHECK) != 0) {
            found.setSelection(!found.getSelection());
        }
        else if((found.getStyle() & SWT.RADIO) != 0) {
            found.setSelection(true);
        }
        Event event = new Event();
        event.widget = found;
        found.notifyListeners(SWT.Selection, event);
        return true;
    }

    private static void send(Menu menu, int type) {
        if(!menu.isDisposed()) {
            Event event = new Event();
            event.widget = menu;
            menu.notifyListeners(type, event);
        }
    }

    private static String id(MenuItem item) {
        return item.getData() instanceof IContributionItem contribution && contribution.getId() != null ? contribution.getId() : "";
    }

    private static List<String> with(List<String> list, String last) {
        List<String> longer = new ArrayList<>(list);
        longer.add(last);
        return longer;
    }

    /** A menu text without its keys and mnemonic. */
    static String label(String text) {
        int tab = text.indexOf('\t');
        return (tab < 0 ? text : text.substring(0, tab)).replaceAll("&(.)", "$1").strip();
    }

    /** A menu's name without the dots at its end. */
    private static String plain(String label) {
        return label.replaceFirst("(\\.\\.\\.|…)$", "");
    }
}
