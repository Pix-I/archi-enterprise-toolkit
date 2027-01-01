package com.pixlabs.archi.enterprisetoolkit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.e4.ui.workbench.renderers.swt.HandledContributionItem;
import org.eclipse.jface.action.ActionContributionItem;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.jface.action.SubContributionItem;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.menus.CommandContributionItem;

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

    /** The plugin's submenus with the same choices, in the same order, whatever is selected (from the configuration). */
    private static final Set<String> CHOICES = Set.of("setStatus", "setVital", "setAccessChannel", "setDiagramType", "setTemplate",
            "setTemplateStatus", "validate", "newTypedView", "publishHtml");
    /** The entries of Quick actions that no other menu has (the others only repeat those of the other menus). */
    private static final Set<String> QUICK_ONLY = Set.of(PLUGIN + "combineViews");
    /** What the plugin's submenus put after the current choice. */
    private static final String CURRENT = "✓";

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
                    if(id.equals(QuickActionsHandler.MENU)) {
                        collectQuickOnly(root, submenu, where + " > " + label, itemPath, entries);
                        continue;
                    }
                    if(!item.isEnabled()) {
                        continue;
                    }
                    boolean own = toolbox || id.startsWith(PLUGIN);
                    boolean top = menu == root && where.isEmpty() || only(id);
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
                Entry entry = entry(root, item, itemPath, names, where, own);
                entries.merge(own + "\n" + String.join("\n", with(key, label)), entry,
                        (known, other) -> known.enabled() || !other.enabled() ? known : other);
            }
        }
        finally {
            send(menu, SWT.Hide);
        }
    }

    /** The entries only Quick actions has; its other ones are found in the other menus. */
    private static void collectQuickOnly(Menu root, Menu quick, String where, List<String> path, Map<String, Entry> entries) {
        send(quick, SWT.Show);
        try {
            for(MenuItem item : quick.getItems()) {
                // a learnt suggestion took the place of the entry it runs
                String id = item.getData(QuickSuggestions.RUNS) instanceof String command ? command : id(item);
                if(QUICK_ONLY.contains(id)) {
                    String label = label(item.getText());
                    entries.putIfAbsent(true + "\n" + label, entry(root, item, with(path, label), List.of(), where, true));
                }
            }
        }
        finally {
            send(quick, SWT.Hide);
        }
    }

    private static Entry entry(Menu root, MenuItem item, List<String> path, List<String> names, String where, boolean own) {
        String parent = String.join(" > ", names.stream().map(MenuEntries::plain).toList());
        String name = path.get(path.size() - 1).replaceAll("\\s+", " ");
        int tab = item.getText().indexOf('\t');
        return new Entry(root, path, parent.isEmpty() || name.startsWith(parent) ? name : parent + ": " + name, where,
                tab < 0 ? "" : item.getText().substring(tab + 1), own, item.isEnabled());
    }

    /** A submenu that only groups entries (Archi Toolbox, Properties...): its name says nothing about them. */
    private static boolean only(String id) {
        return id.startsWith(PLUGIN + "toolbox.") || id.startsWith(PLUGIN + "properties.");
    }

    // ---------------------------------------------------------------- which action an entry is

    /**
     * What a menu item does, the same wherever it is: the id of its command or of its action. A
     * choice of one of the plugin's submenus has the submenu's id and its position
     * ("...setStatus#2"), as its text is a property value; a submenu of the plugin has its id.
     *
     * @return null when nothing fixed says what it is (an element type, a viewpoint, a file opened lately...)
     */
    static String action(MenuItem item) {
        Object data = item.getData();
        while(data instanceof SubContributionItem sub) {
            data = sub.getInnerItem();
        }
        if(item.getMenu() != null) {
            String id = item.getMenu().getData(MenuManager.MANAGER_KEY) instanceof MenuManager manager ? String.valueOf(manager.getId()) : "";
            return id.startsWith(PLUGIN) && !only(id) ? PLUGIN + base(id) : null;
        }
        if(data instanceof ActionContributionItem contribution) {
            String command = contribution.getAction().getActionDefinitionId();
            String id = command != null ? command : contribution.getAction().getId();
            return id != null && id.matches("[\\w.-]+") ? id : null; // not a viewpoint's object@hash, nor a file's path
        }
        if(data instanceof HandledContributionItem contribution) {
            var model = contribution.getModel();
            return model == null || model.getCommand() == null || !model.getParameters().isEmpty() ? null : model.getCommand().getElementId();
        }
        if(data instanceof CommandContributionItem contribution) {
            var command = contribution.getCommand();
            return command == null || !command.getParameterMap().isEmpty() ? null : command.getId();
        }
        if(data instanceof IContributionItem contribution && contribution.getId() != null && contribution.getId().startsWith(PLUGIN)) {
            String base = base(contribution.getId());
            return PLUGIN + base + (CHOICES.contains(base) ? "#" + position(item) : "");
        }
        return null;
    }

    /** com.pixlabs.archi.enterprisetoolkit.setStatus.tree.items: setStatus */
    private static String base(String id) {
        return id.substring(PLUGIN.length()).split("\\.")[0];
    }

    /** The item's position among those the same contribution added. */
    private static int position(MenuItem item) {
        int position = 0;
        for(MenuItem other : item.getParent().getItems()) {
            if(other == item) {
                break;
            }
            if(other.getData() == item.getData() && (other.getStyle() & SWT.SEPARATOR) == 0) {
                position++;
            }
        }
        return position;
    }

    /**
     * The entries of a right-click menu doing one of the actions, when there and not greyed out
     * (nor the current choice already). Its submenus are only looked in as long as an action is missing.
     *
     * @param open whether the menu is open: it is filled then, and filling it again would take its entries away
     */
    static Map<String, Entry> find(Menu context, boolean open, Collection<String> actions) {
        Map<String, Entry> found = new HashMap<>();
        if(context != null) {
            if(!open) {
                send(context, SWT.Show);
            }
            try {
                find(context, context, new HashSet<>(actions), List.of(), List.of(), "Right-click", found);
            }
            finally {
                if(!open) {
                    send(context, SWT.Hide);
                }
            }
        }
        return found;
    }

    private static void find(Menu root, Menu menu, Set<String> missing, List<String> path, List<String> names, String where,
            Map<String, Entry> found) {
        List<MenuItem> submenus = new ArrayList<>();
        for(MenuItem item : menu.getItems()) {
            if(item.getMenu() != null) {
                submenus.add(item);
                continue;
            }
            String label = label(item.getText());
            String action = label.isEmpty() || !item.isEnabled() || label.endsWith(CURRENT) ? null : action(item);
            // a choice standing for its whole submenu is none to offer by itself
            boolean choice = item.getData() instanceof IContributionItem contribution && contribution.isDynamic();
            if(action != null && (!choice || action.contains("#")) && missing.remove(action)) {
                found.put(action, entry(root, item, with(path, label), names, where, action.startsWith(PLUGIN)));
            }
        }
        for(MenuItem item : submenus) {
            String id = item.getMenu().getData(MenuManager.MANAGER_KEY) instanceof MenuManager manager ? manager.getId() : null;
            if(missing.isEmpty() || !item.isEnabled() || !mayHold(id, missing)) {
                continue;
            }
            String label = label(item.getText());
            send(item.getMenu(), SWT.Show);
            try {
                find(root, item.getMenu(), missing, with(path, label), only(id) ? names : with(names, label), where + " > " + label, found);
            }
            finally {
                send(item.getMenu(), SWT.Hide);
            }
        }
    }

    /** Whether it is worth looking in a submenu: filling one takes some milliseconds. */
    private static boolean mayHold(String id, Set<String> actions) {
        if(id == null || id.equals(QuickActionsHandler.MENU)) {
            return false; // Set Concept Type, Viewpoint: their entries are no action()
        }
        boolean own = id.startsWith(PLUGIN);
        if(!own || only(id)) {
            return own ? actions.stream().anyMatch(action -> action.startsWith(PLUGIN)) : true;
        }
        return actions.stream().anyMatch(action -> action.startsWith(PLUGIN + base(id) + "#") || !CHOICES.contains(base(id)) && action.startsWith(PLUGIN));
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
