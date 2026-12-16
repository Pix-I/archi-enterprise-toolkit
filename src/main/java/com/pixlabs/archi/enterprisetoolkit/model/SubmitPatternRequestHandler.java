package com.pixlabs.archi.enterprisetoolkit.model;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Platform;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.connectors.GitFile;
import com.pixlabs.archi.enterprisetoolkit.connectors.GitSignIn;

/**
 * Submit pattern request (right-click one or more request views): asks a Markdown description of
 * each request in the Markdown editor, starting from its kind's template (one description per
 * pattern or technology stack, kept as the view's documentation, one undo step each), then pushes
 * them together to a new branch of the repository of config/connectors/pattern-requests.json: each
 * in its own folder, as the view alone (.archimate), its description (.md) and a request.json. The
 * git sign-in is asked once and kept in Archi's secure storage ({@link GitSignIn}). Each view then
 * gets requestBranch = the branch (one undo step).
 */
public class SubmitPatternRequestHandler extends AbstractHandler {

    static final String TITLE = "Submit pattern request";
    static final String BRANCH_KEY = "requestBranch";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        List<IArchimateDiagramModel> views = requestsOf(HandlerUtil.getCurrentSelection(event));
        if(views.isEmpty()) {
            return null;
        }
        if(!hasGit(shell, TITLE)) {
            return null;
        }
        PatternRequests.Config config = PatternRequests.config();
        if(config.repository().isEmpty()) {
            MessageDialog.openInformation(shell, TITLE, "No repository is set for pattern requests. Set \"repository\" in "
                    + "config/connectors/pattern-requests.json (the https:// address of the git repository), then rebuild the plugin.");
            return null;
        }
        List<String> already = new ArrayList<>();
        for(IArchimateDiagramModel view : views) {
            String branch = PatternRequests.value(view, BRANCH_KEY);
            if(branch != null && !branch.isEmpty()) {
                already.add("\"" + view.getName() + "\" (" + branch + ")");
            }
        }
        if(!already.isEmpty() && !MessageDialog.openQuestion(shell, TITLE, "Already submitted: " + String.join(", ", already)
                + ".\n\nSubmit " + (views.size() == 1 ? "it" : "them") + " again, on a new branch?")) {
            return null;
        }

        // one description per request, in turn
        for(int i = 0; i < views.size(); i++) {
            if(!describe(shell, views.get(i), i, views.size())) {
                return null;
            }
        }

        InputDialog branchDialog = new InputDialog(shell, TITLE, (views.size() == 1 ? "Pushes \"" + views.get(0).getName() + "\""
                : "Pushes the " + views.size() + " requests") + " (each view alone as an .archimate file, with its description) to a new branch of\n"
                + config.repository() + (config.baseBranch().isEmpty() ? "" : " (from " + config.baseBranch() + ")") + ".\n\nBranch:",
                PatternRequests.branchName(config, views), text -> {
                    String chosen = text.strip();
                    return chosen.isEmpty() || chosen.matches(".*[\\s~^:?*\\[\\\\].*") || chosen.contains("..")
                            ? "Give a valid branch name (no spaces, ~ ^ : ? * [ \\ or ..)." : null;
                });
        if(branchDialog.open() != Window.OK) {
            return null;
        }
        String branch = branchDialog.getValue().strip();
        String what = views.size() == 1 ? "\"" + views.get(0).getName() + "\"" : views.size() + " pattern requests";
        try {
            Map<String, byte[]> files = PatternRequests.files(config, branch, views);
            String message = views.size() == 1
                    ? "Pattern request: " + views.get(0).getName() + " (" + PatternRequests.KINDS.getOrDefault(TemplateViews.ownTemplate(views.get(0)), "template") + ")"
                    : "Pattern requests: " + String.join(", ", views.stream().map(v -> String.valueOf(v.getName())).toList());
            new ProgressMonitorDialog(shell).run(true, true, monitor -> {
                monitor.beginTask("Submitting " + what, IProgressMonitor.UNKNOWN);
                try {
                    GitSignIn.run(config.repository(), "Sign in to the patterns repository to submit " + what + ".", false,
                            (username, password) -> GitFile.push(new GitFile.Push(config.repository(), config.baseBranch(), branch, files, message,
                                    System.getProperty("user.name", "Archi"), "", username, password), monitor::subTask, monitor::isCanceled));
                }
                catch(GitFile.GitFileException ex) {
                    throw new InvocationTargetException(ex);
                }
                catch(GitSignIn.Cancelled ex) {
                    throw new InterruptedException();
                }
                finally {
                    monitor.done();
                }
            });
        }
        catch(InvocationTargetException ex) {
            MessageDialog.openError(shell, TITLE, "The request was not submitted:\n\n" + ex.getCause().getMessage()
                    + "\n\nThe descriptions are kept in the views' documentation.");
            return null;
        }
        catch(InterruptedException ex) {
            return null;
        }
        catch(Exception ex) {
            MessageDialog.openError(shell, TITLE, "The request could not be written:\n\n" + ex.getMessage());
            return null;
        }
        for(IArchimateDiagramModel view : views) {
            markSubmitted(view, branch);
        }
        MessageDialog.openInformation(shell, TITLE, what + (views.size() == 1 ? " was" : " were") + " pushed to the branch\n" + branch
                + "\nof " + config.repository() + ".\n\nArchi Pattern Toolbox > Ongoing requests... lists " + (views.size() == 1 ? "it." : "them."));
        return null;
    }

    /** The request views selected (in the model tree, or the backgrounds of views), each once. */
    static List<IArchimateDiagramModel> requestsOf(ISelection selection) {
        List<IArchimateDiagramModel> views = new ArrayList<>();
        if(selection instanceof IStructuredSelection structured) {
            for(Object item : structured.toList()) {
                IArchimateDiagramModel view = PatternRequests.requestOf(item);
                if(view != null && !views.contains(view)) {
                    views.add(view);
                }
            }
        }
        return views;
    }

    /**
     * Opens the Markdown editor on the request's description (its documentation, or its kind's
     * template) and keeps what is saved as the view's documentation (one undo step). False when
     * cancelled.
     */
    static boolean describe(Shell shell, IArchimateDiagramModel view, int index, int count) {
        String start = PatternRequests.startingDescription(view);
        String text = start;
        String kind = PatternRequests.KINDS.getOrDefault(TemplateViews.ownTemplate(view), "template");
        while(true) {
            MarkdownEditorDialog editor = new MarkdownEditorDialog(shell, "Describe the " + kind + " “" + view.getName() + "”"
                    + (count > 1 ? " (" + (index + 1) + " of " + count + ")" : "") + ": what reviewers read before validating it",
                    PatternRequests.slug(view.getName()), text).withSaveLabel(index + 1 < count ? "Next" : "Save and continue");
            if(editor.open() != Window.OK) {
                return false;
            }
            text = editor.text();
            if(!PatternRequests.unchanged(text, start)) {
                break;
            }
            int choice = new MessageDialog(shell, TITLE, null, "The description of \"" + view.getName() + "\" is still the template "
                    + "(or still has its first placeholder). Reviewers need it to validate the request.", MessageDialog.WARNING, 0,
                    "Edit it", "Submit as it is", "Cancel").open();
            if(choice == 1) {
                break;
            }
            if(choice != 0) {
                return false;
            }
        }
        setDocumentation(view, text);
        return true;
    }

    private static void setDocumentation(IArchimateDiagramModel view, String text) {
        String before = view.getDocumentation();
        if(Objects.equals(before, text)) {
            return;
        }
        EditsCommand command = new EditsCommand("Describe pattern request",
                List.of(new EditsCommand.Edit(() -> view.setDocumentation(text), () -> view.setDocumentation(before))));
        if(view.getArchimateModel() != null && view.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(command);
        }
        else {
            command.execute();
        }
    }

    /** requestBranch = the branch on the view (replacing an older one), one undo step. */
    static void markSubmitted(IArchimateDiagramModel view, String branch) {
        List<IProperty> before = List.copyOf(view.getProperties());
        List<IProperty> after = new ArrayList<>(before);
        after.removeIf(p -> BRANCH_KEY.equalsIgnoreCase(String.valueOf(p.getKey()).strip()));
        after.add(IArchimateFactory.eINSTANCE.createProperty(BRANCH_KEY, branch));
        EditsCommand command = new EditsCommand("Submit pattern request", List.of(new EditsCommand.Edit(
                () -> { view.getProperties().clear(); view.getProperties().addAll(after); },
                () -> { view.getProperties().clear(); view.getProperties().addAll(before); })));
        if(view.getArchimateModel() != null && view.getArchimateModel().getAdapter(CommandStack.class) instanceof CommandStack stack) {
            stack.execute(command);
        }
        else {
            command.execute();
        }
    }

    /** Whether Archi has JGit (else says so). */
    static boolean hasGit(Shell shell, String title) {
        if(Platform.getBundle("org.eclipse.jgit") == null) {
            MessageDialog.openInformation(shell, title, "This needs the git library JGit (bundle org.eclipse.jgit, 6.3 or newer), which this Archi does not have.");
            return false;
        }
        return true;
    }
}
