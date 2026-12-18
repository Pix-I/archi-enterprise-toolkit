package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.editor.diagram.IDiagramModelEditor;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.PropertyValues;
import com.pixlabs.archi.enterprisetoolkit.connectors.HtmlPublication.Config;
import com.pixlabs.archi.enterprisetoolkit.connectors.HtmlPublication.Page;
import com.pixlabs.archi.enterprisetoolkit.connectors.HtmlPublication.State;
import com.pixlabs.archi.enterprisetoolkit.connectors.HtmlPublication.Target;
import com.pixlabs.archi.enterprisetoolkit.model.BrokenRulesDialog;
import com.pixlabs.archi.enterprisetoolkit.model.CheckRulesHandler;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules;
import com.pixlabs.archi.enterprisetoolkit.model.DiagramTypes;
import com.pixlabs.archi.enterprisetoolkit.model.PatternRequests;
import com.pixlabs.archi.enterprisetoolkit.model.SubmitPatternRequestHandler;
import com.pixlabs.archi.enterprisetoolkit.visuals.ExportHtmlHandler;

/**
 * Publish HTML pages (the selected views, those of the selected folders, or the open view): one
 * of the three steps of {@link HtmlPublication}, named by the step parameter. Nothing is pushed
 * before the user agrees to the repository and branch shown. Each view then gets its state
 * (publicationState) and page (publicationPage), in one undo step per model.
 */
public class PublishHtmlHandler extends AbstractHandler {

    public static final String STEP_PARAMETER = "com.pixlabs.archi.enterprisetoolkit.publishHtml.step";
    static final String CENTRAL = "central";
    static final String VALIDATE = "validate";
    static final String ARCHIVE = "archive";

    /** What a step does on the git server. */
    @FunctionalInterface
    private interface Work {
        void run(IProgressMonitor monitor) throws GitFile.GitFileException, GitSignIn.Cancelled;
    }

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        Config config;
        try {
            config = HtmlPublication.config();
        }
        catch(Exception ex) {
            ILog.of(PublishHtmlHandler.class).error("Could not read " + HtmlPublication.CONFIG, ex);
            MessageDialog.openError(shell, "Publish HTML pages", "Could not read the settings of the HTML pages:\n" + ex.getMessage());
            return null;
        }
        String step = event.getParameter(STEP_PARAMETER);
        String title = ARCHIVE.equals(step) ? config.archiveLabel() : VALIDATE.equals(step) ? config.validateLabel() : config.centralLabel();

        List<IArchimateDiagramModel> views = new ArrayList<>(CheckRulesHandler.views(HandlerUtil.getCurrentSelection(event)));
        if(views.isEmpty() && HandlerUtil.getActiveEditor(event) instanceof IDiagramModelEditor editor
                && editor.getModel() instanceof IArchimateDiagramModel view) {
            views.add(view);
        }
        views.removeIf(view -> view.getArchimateModel() == null);
        if(views.isEmpty()) {
            MessageDialog.openInformation(shell, title, "Select one or more ArchiMate views, or a folder with views, or open a view.");
            return null;
        }
        if(!SubmitPatternRequestHandler.hasGit(shell, title)) {
            return null;
        }
        PatternRequests.Config patterns = PatternRequests.config();
        String problem = config.problem(config.central(), patterns);
        if(problem == null && ARCHIVE.equals(step)) {
            problem = config.problem(config.archive(), patterns);
        }
        if(problem != null) {
            MessageDialog.openInformation(shell, title, problem);
            return null;
        }
        if(ARCHIVE.equals(step)) {
            archive(shell, title, config, views);
        }
        else if(VALIDATE.equals(step)) {
            validate(shell, title, config, views);
        }
        else {
            promote(shell, title, config, views);
        }
        return null;
    }

    private static void promote(Shell shell, String title, Config config, List<IArchimateDiagramModel> views) {
        long further = views.stream().map(view -> PropertyValues.of(view, HtmlPublication.STATE_KEY))
                .filter(state -> State.VALIDATED.id().equals(state) || State.ARCHIVED.id().equals(state)).count();
        if(!MessageDialog.openConfirm(shell, title, "Push " + pages(views.size()) + " to\n" + config.central() + "?\n\n" + names(views)
                + (further == 0 ? "" : "\n\n" + further + " of them already validated or archived: validate again after this."))) {
            return;
        }
        List<Page> pages = render(shell, title, views);
        if(pages != null && run(shell, title, monitor -> signedIn(config.central(), title, (username, password) ->
                HtmlPublication.promote(config, pages, user(), username, password, monitor::subTask, monitor::isCanceled, true)))) {
            mark(title, views, pages, State.PROMOTED);
            MessageDialog.openInformation(shell, title, done(views.size(), "pushed to\n" + config.central())
                    + "\n\nNext step: " + config.validateLabel() + ".");
        }
    }

    private static void validate(Shell shell, String title, Config config, List<IArchimateDiagramModel> views) {
        ConnectionRules rules;
        try {
            rules = ConnectionRules.get();
        }
        catch(Exception ex) {
            ILog.of(PublishHtmlHandler.class).error("Could not read the validation rules", ex);
            MessageDialog.openError(shell, title, "Could not read the validation rules:\n" + ex.getMessage());
            return;
        }
        if(rules.isEmpty()) {
            MessageDialog.openInformation(shell, title, "There are no validation rules, so the diagrams can't be validated.");
            return;
        }
        long errors = BrokenRulesDialog.count(rules, views, ConnectionRules.Severity.ERROR);
        if(errors > 0) {
            MessageDialog.openWarning(shell, title, "Not validated: " + errors + (errors == 1 ? " broken rule" : " broken rules")
                    + " of severity Error. Fix " + (errors == 1 ? "it" : "them") + " in the next window, then run \"" + title + "\" again.");
            BrokenRulesDialog.open(shell, views, rules);
            return;
        }
        long warnings = BrokenRulesDialog.count(rules, views, ConnectionRules.Severity.WARNING);
        long untyped = views.stream().filter(view -> DiagramTypes.typeOf(view) == null).count();
        if(!MessageDialog.openConfirm(shell, title, "No broken rule of severity Error"
                + (warnings == 0 ? "" : " (" + warnings + (warnings == 1 ? " warning" : " warnings") + ": see Validate)") + "."
                + (untyped == 0 ? "" : "\n" + untyped + (untyped == 1 ? " view has" : " views have")
                        + " no diagram type: only the rules for every type were checked.")
                + "\n\nPush " + pages(views.size()) + " as validated to\n" + config.central() + "?\n\n" + names(views))) {
            return;
        }
        List<Page> pages = render(shell, title, views);
        if(pages != null && run(shell, title, monitor -> signedIn(config.central(), title, (username, password) ->
                HtmlPublication.validate(config, pages, user(), username, password, monitor::subTask, monitor::isCanceled, true)))) {
            mark(title, views, pages, State.VALIDATED);
            MessageDialog.openInformation(shell, title, done(views.size(), "validated in\n" + config.central())
                    + "\n\nNext step: " + config.archiveLabel() + ".");
        }
    }

    private static void archive(Shell shell, String title, Config config, List<IArchimateDiagramModel> views) {
        if(!MessageDialog.openConfirm(shell, title, "Copy " + pages(views.size()) + ", as validated in\n" + config.central() + "\n\nto\n"
                + config.archive() + "?\n\n" + names(views) + "\n\nChanges made to the views since they were validated are not included.")) {
            return;
        }
        List<Page> pages = views.stream().map(view -> page(view, null)).toList();
        GitFile.GitFileException[] unmarked = new GitFile.GitFileException[1];
        if(!run(shell, title, monitor -> {
            HtmlPublication.Validated[] validated = new HtmlPublication.Validated[1];
            signedIn(config.central(), title, (username, password) -> validated[0] = HtmlPublication.validated(config, pages, username, password,
                    monitor::subTask, monitor::isCanceled, true));
            signedIn(config.archive(), title, (username, password) -> HtmlPublication.archive(config, pages, validated[0], user(), username, password,
                    monitor::subTask, monitor::isCanceled, true));
            try {
                // the pages are archived: finish, even when Cancel is pressed now
                signedIn(config.central(), title, (username, password) -> HtmlPublication.markArchived(config, pages, validated[0], user(), username,
                        password, monitor::subTask, () -> false, true));
            }
            catch(GitFile.GitFileException ex) {
                unmarked[0] = ex;
            }
            catch(GitSignIn.Cancelled ex) {
                unmarked[0] = new GitFile.GitFileException(ex.getMessage(), ex);
            }
        })) {
            return;
        }
        mark(title, views, pages, State.ARCHIVED);
        String done = done(views.size(), "archived in\n" + config.archive());
        if(unmarked[0] != null) {
            MessageDialog.openWarning(shell, title, done + "\n\nTheir state in the central repository is still \"validated\":\n"
                    + unmarked[0].getMessage() + "\n\nRun this step again to update it.");
        }
        else {
            MessageDialog.openInformation(shell, title, done);
        }
    }

    /** Runs the git work with the repository's sign-in. */
    private static void signedIn(Target target, String title, PublishAction action) throws GitFile.GitFileException, GitSignIn.Cancelled {
        GitSignIn.run(target.repository(), "Sign in to the repository of the HTML pages (" + title + ").", false, (username, password) -> {
            action.run(username, password);
            return null;
        });
    }

    @FunctionalInterface
    private interface PublishAction {
        void run(String username, char[] password) throws GitFile.GitFileException;
    }

    /** Runs the work behind a progress window; false when it failed (the user is told why) or was cancelled. */
    private static boolean run(Shell shell, String title, Work work) {
        try {
            new ProgressMonitorDialog(shell).run(true, true, monitor -> {
                monitor.beginTask(title, IProgressMonitor.UNKNOWN);
                try {
                    work.run(monitor);
                }
                catch(GitFile.GitFileException ex) {
                    if(monitor.isCanceled()) {
                        throw new InterruptedException();
                    }
                    throw new InvocationTargetException(ex);
                }
                catch(GitSignIn.Cancelled ex) {
                    throw new InterruptedException();
                }
                finally {
                    monitor.done();
                }
            });
            return true;
        }
        catch(InvocationTargetException ex) {
            ILog.of(PublishHtmlHandler.class).warn(title + " failed", ex.getCause());
            MessageDialog.openError(shell, title, String.valueOf(ex.getCause().getMessage()));
        }
        catch(InterruptedException ex) {
            // cancelled
        }
        return false;
    }

    /** The views' pages, or null when one can't be drawn (the user is told). Runs on the UI thread, as drawing needs it. */
    private static List<Page> render(Shell shell, String title, List<IArchimateDiagramModel> views) {
        List<Page> pages = new ArrayList<>();
        Exception[] failure = new Exception[1];
        BusyIndicator.showWhile(shell.getDisplay(), () -> {
            try {
                for(IArchimateDiagramModel view : views) {
                    pages.add(page(view, ExportHtmlHandler.page(view).getBytes(StandardCharsets.UTF_8)));
                }
            }
            catch(Exception ex) {
                failure[0] = ex;
            }
        });
        if(failure[0] != null) {
            ILog.of(PublishHtmlHandler.class).error("Could not make the HTML pages", failure[0]);
            MessageDialog.openError(shell, title, "Could not make the HTML pages:\n" + failure[0].getMessage());
            return null;
        }
        return pages;
    }

    private static Page page(IArchimateDiagramModel view, byte[] html) {
        String model = String.valueOf(view.getArchimateModel().getName());
        return new Page(view.getId(), String.valueOf(view.getName()), model, HtmlPublication.fileOf(model, view.getName(), view.getId(),
                PropertyValues.of(view, HtmlPublication.PAGE_KEY)), html);
    }

    /** Sets the views' state and page properties, as one undo step per model. */
    private static void mark(String title, List<IArchimateDiagramModel> views, List<Page> pages, State state) {
        Map<IArchimateModel, List<EditsCommand.Edit>> edits = new LinkedHashMap<>();
        for(int i = 0; i < views.size(); i++) {
            IArchimateDiagramModel view = views.get(i);
            List<IProperty> before = List.copyOf(view.getProperties());
            List<IProperty> after = new ArrayList<>(before);
            after.removeIf(p -> HtmlPublication.STATE_KEY.equalsIgnoreCase(String.valueOf(p.getKey()).strip())
                    || HtmlPublication.PAGE_KEY.equalsIgnoreCase(String.valueOf(p.getKey()).strip()));
            after.add(IArchimateFactory.eINSTANCE.createProperty(HtmlPublication.STATE_KEY, state.id()));
            after.add(IArchimateFactory.eINSTANCE.createProperty(HtmlPublication.PAGE_KEY, pages.get(i).file()));
            edits.computeIfAbsent(view.getArchimateModel(), m -> new ArrayList<>()).add(new EditsCommand.Edit(
                    () -> { view.getProperties().clear(); view.getProperties().addAll(after); },
                    () -> { view.getProperties().clear(); view.getProperties().addAll(before); }));
        }
        edits.forEach((model, changes) -> {
            EditsCommand command = new EditsCommand(title, changes);
            if(model.getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
        });
    }

    private static String user() {
        return System.getProperty("user.name", "Archi");
    }

    private static String pages(int count) {
        return count == 1 ? "the HTML page of 1 view" : "the HTML pages of " + count + " views";
    }

    private static String done(int count, String what) {
        return count + (count == 1 ? " page " : " pages ") + what + ".";
    }

    /** The views' names, at most ten. */
    private static String names(List<IArchimateDiagramModel> views) {
        List<String> names = new ArrayList<>(views.stream().limit(10).map(view -> "- " + view.getName()).toList());
        if(views.size() > 10) {
            names.add("- and " + (views.size() - 10) + " more");
        }
        return String.join("\n", names);
    }
}
