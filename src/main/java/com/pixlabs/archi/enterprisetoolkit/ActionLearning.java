package com.pixlabs.archi.enterprisetoolkit;

import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.commands.IExecutionListener;
import org.eclipse.core.commands.NotHandledException;
import org.eclipse.core.runtime.ICoreRunnable;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchListener;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.commands.ICommandService;

import com.pixlabs.archi.enterprisetoolkit.ActionHabits.Situation;
import com.pixlabs.archi.enterprisetoolkit.Features.Feature;

/**
 * Learns which actions the user runs in which situation ({@link ActionHabits}), for the
 * suggestions of Quick actions ({@link QuickSuggestions}). Two things are watched:
 * <ul>
 * <li>every menu entry picked: menu bar, right-click, Quick actions, and Search actions, which
 * picks the entry in its menu;</li>
 * <li>every command run, for keyboard shortcuts and toolbar buttons. Most menu entries run one
 * too: a command run while an entry is being picked is not counted again.</li>
 * </ul>
 * What is learnt is kept in the plugin's folder of Archi's own data (one small text file),
 * written some time after the last change and when Archi closes.
 */
public final class ActionLearning {

    private static final String PLUGIN = Features.NODE + ".";
    private static final String DELETE = "org.eclipse.ui.edit.delete";

    /** Of Eclipse's own commands, those that act on what is selected. The others (save, undo, close, zoom...) are no suggestion. */
    private static final Set<String> ECLIPSE = Set.of(DELETE, "org.eclipse.ui.edit.cut", "org.eclipse.ui.edit.copy",
            "org.eclipse.ui.edit.paste", "org.eclipse.ui.edit.rename", "org.eclipse.ui.edit.selectAll", "org.eclipse.ui.file.properties");
    /** Never learnt: what deletes from the model (a suggestion could be clicked by habit), and what only leads to other actions. */
    private static final Set<String> NEVER = Set.of("com.archimatetool.editor.action.deleteFromModel", PLUGIN + "removeUnused",
            PLUGIN + "removeImages", PLUGIN + "cleanTechnicalProperties", SearchActionsHandler.COMMAND, QuickActionsHandler.MENU);

    private static final int WRITE_AFTER_MS = 20_000;
    private static final int LARGEST_FILE = 5_000_000;

    private static ActionHabits habits = new ActionHabits();
    private static boolean installed;
    private static volatile boolean changed;

    /** An action is being run: the commands it runs in turn are not the user's. */
    private static boolean busy;
    private static String running;
    private static Situation runningIn;

    private static final Job WRITER = Job.createSystem("Quick actions habits", (ICoreRunnable)monitor -> write());

    private ActionLearning() {
    }

    /** Starts watching; called once when Archi starts, on the UI thread. */
    public static void install() {
        IWorkbench workbench = PlatformUI.getWorkbench();
        ICommandService commands = workbench.getService(ICommandService.class);
        if(installed || commands == null) {
            return;
        }
        installed = true;
        habits = read();
        workbench.getDisplay().addFilter(SWT.Selection, ActionLearning::picked);
        commands.addExecutionListener(new Commands());
        workbench.addWorkbenchListener(new IWorkbenchListener() {
            @Override
            public boolean preShutdown(IWorkbench closing, boolean forced) {
                return true;
            }

            @Override
            public void postShutdown(IWorkbench closed) {
                WRITER.cancel();
                write();
            }
        });
    }

    static boolean isOn() {
        return Features.isEnabled(Feature.LEARN_ACTIONS) && Features.isEnabled(Feature.QUICK_ACTIONS);
    }

    /** What the user usually does in this situation, the best first; empty when learning is off. */
    static List<String> suggest(Situation situation) {
        return situation == null || !isOn() ? List.of() : habits.suggest(situation).stream().filter(id -> allowed(situation, id)).toList();
    }

    /** How many different actions were learnt. */
    static int learnt() {
        return habits.actions().size();
    }

    /** Forgets everything, and deletes the file. */
    static void forget() {
        WRITER.cancel();
        habits.forget();
        changed = true;
        write();
    }

    // ---------------------------------------------------------------- watching

    private static void picked(Event event) {
        if(!(event.widget instanceof MenuItem item) || busy || item.getMenu() != null || QuickSuggestions.isOne(item) || !isOn()
                || (item.getStyle() & SWT.RADIO) != 0 && !item.getSelection()) { // the choice that is no longer ticked
            return;
        }
        IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
        if(window == null || item.getParent().getShell() != window.getShell()) {
            return;
        }
        String id = MenuEntries.action(item);
        Situation situation = id == null ? null : ActionSituations.of(window);
        if(situation != null && allowed(situation, id)) {
            learn(situation, id);
            busy();
        }
    }

    /** Until the event being handled is done (or opens a window, where the user can do other things). */
    private static void busy() {
        busy = true;
        Display.getCurrent().asyncExec(() -> busy = false);
    }

    private static final class Commands implements IExecutionListener {

        @Override
        public void preExecute(String id, ExecutionEvent event) {
            if(busy || Display.getCurrent() == null || !event.getParameters().isEmpty() || !isOn()) {
                return;
            }
            IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            Shell active = Display.getCurrent().getActiveShell();
            Control focus = Display.getCurrent().getFocusControl();
            if(window == null || active != null && active != window.getShell()
                    || focus instanceof Text || focus instanceof StyledText || focus instanceof Combo) {
                return; // in a window, or a name being typed
            }
            Situation situation = ActionSituations.of(window);
            if(situation != null && allowed(situation, id)) {
                // the situation before the action changes it; counted once it has run
                running = id;
                runningIn = situation;
                busy();
            }
        }

        @Override
        public void postExecuteSuccess(String id, Object value) {
            if(id.equals(running)) {
                learn(runningIn, id);
                running = null;
            }
        }

        @Override
        public void postExecuteFailure(String id, ExecutionException ex) {
            dropped(id);
        }

        @Override
        public void notHandled(String id, NotHandledException ex) {
            dropped(id);
        }

        private static void dropped(String id) {
            if(id.equals(running)) {
                running = null;
            }
        }
    }

    private static boolean allowed(Situation situation, String id) {
        if(NEVER.contains(id)) {
            return false;
        }
        if(id.equals(DELETE)) {
            return situation.levels().get(0).startsWith(ActionSituations.VIEW); // in the model tree it deletes from the model
        }
        return id.startsWith("org.eclipse.ui.") ? ECLIPSE.contains(id) : !id.startsWith("org.eclipse.gef.zoom");
    }

    private static void learn(Situation situation, String id) {
        habits.learn(situation, id);
        changed = true;
        WRITER.schedule(WRITE_AFTER_MS); // one write for all that is done until then
    }

    // ---------------------------------------------------------------- the file

    static Path file() {
        return Platform.getStateLocation(Platform.getBundle(Features.NODE)).toFile().toPath().resolve("quick-actions-habits.txt");
    }

    /** What was learnt before; nothing when there is no file, or one that can't be read. */
    private static ActionHabits read() {
        try {
            Path file = file();
            return Files.isRegularFile(file) && Files.size(file) <= LARGEST_FILE ? ActionHabits.load(Files.readString(file)) : new ActionHabits();
        }
        catch(Exception ex) {
            ILog.of(ActionLearning.class).warn("Quick actions starts learning afresh: what it had learnt can't be read", ex);
            return new ActionHabits();
        }
    }

    private static synchronized void write() {
        if(!changed) {
            return;
        }
        changed = false;
        try {
            Path file = file();
            if(habits.isEmpty()) {
                Files.deleteIfExists(file);
                return;
            }
            Path written = file.resolveSibling(file.getFileName() + ".new");
            Files.writeString(written, habits.save());
            try {
                Files.move(written, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }
            catch(AtomicMoveNotSupportedException ex) {
                Files.move(written, file, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        catch(Exception ex) {
            ILog.of(ActionLearning.class).warn("Could not keep what Quick actions learnt", ex);
        }
    }
}
