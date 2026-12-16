package com.pixlabs.archi.enterprisetoolkit.model;

import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.handlers.HandlerUtil;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IProperty;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.connectors.GitFile;

/**
 * Submit pattern request (right-click a request view): writes the view alone as an .archimate
 * file, with a request.json, and pushes them to a new branch of the repository of
 * config/connectors/pattern-requests.json, signing in with a username and password (or
 * personal access token), remembered in Archi's secure storage when asked. The view then gets requestBranch = the branch (one undo step).
 */
public class SubmitPatternRequestHandler extends AbstractHandler {

    static final String TITLE = "Submit pattern request";
    static final String BRANCH_KEY = "requestBranch";
    static final String NODE = "com.pixlabs.archi.enterprisetoolkit";
    static final String USERNAME = "patternRequests.username";

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        ISelection selection = HandlerUtil.getCurrentSelection(event);
        IArchimateDiagramModel view = selection instanceof IStructuredSelection structured ? PatternRequests.requestOf(structured.getFirstElement()) : null;
        if(view == null) {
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
        String already = PatternRequests.value(view, BRANCH_KEY);
        if(already != null && !already.isEmpty() && !MessageDialog.openQuestion(shell, TITLE, "\"" + view.getName()
                + "\" was already submitted, on the branch " + already + ". Submit it again, on a new branch?")) {
            return null;
        }
        SignInDialog dialog = new SignInDialog(shell, TITLE, config.repository(), "Pushes \"" + view.getName() + "\" (the view alone, as an .archimate file) to a new branch of\n"
                + config.repository() + (config.baseBranch().isEmpty() ? "" : " (from " + config.baseBranch() + ")") + ".",
                PatternRequests.branchName(config, view));
        if(dialog.open() != Window.OK) {
            return null;
        }
        String branch = dialog.branch;
        AtomicReference<String> commit = new AtomicReference<>();
        try {
            Map<String, byte[]> files = PatternRequests.files(config, branch, view);
            new ProgressMonitorDialog(shell).run(true, true, monitor -> {
                monitor.beginTask("Submitting \"" + view.getName() + "\"", org.eclipse.core.runtime.IProgressMonitor.UNKNOWN);
                try {
                    commit.set(GitFile.push(new GitFile.Push(config.repository(), config.baseBranch(), branch, files,
                            "Pattern request: " + view.getName() + " (" + PatternRequests.KINDS.getOrDefault(TemplateViews.ownTemplate(view), "template") + ")",
                            System.getProperty("user.name", "Archi"), "", dialog.username, dialog.password), monitor::subTask, monitor::isCanceled));
                }
                catch(GitFile.GitFileException ex) {
                    throw new InvocationTargetException(ex);
                }
                finally {
                    monitor.done();
                }
            });
            if(dialog.remember) {
                String problem = com.pixlabs.archi.enterprisetoolkit.connectors.GitSecrets.save(config.repository(), dialog.username, dialog.password);
                if(problem != null) {
                    MessageDialog.openWarning(shell, TITLE, problem);
                }
            }
        }
        catch(InvocationTargetException ex) {
            MessageDialog.openError(shell, TITLE, "The request was not submitted:\n\n" + ex.getCause().getMessage());
            return null;
        }
        catch(InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        }
        catch(Exception ex) {
            MessageDialog.openError(shell, TITLE, "The request could not be written:\n\n" + ex.getMessage());
            return null;
        }
        finally {
            java.util.Arrays.fill(dialog.password, '\0');
        }
        markSubmitted(view, branch);
        MessageDialog.openInformation(shell, TITLE, "\"" + view.getName() + "\" was pushed to the branch\n" + branch + "\nof "
                + config.repository() + ".\n\nArchi Pattern Toolbox > Ongoing requests... lists it.");
        return null;
    }

    /** requestBranch = the branch on the view (replacing an older one), one undo step. */
    static void markSubmitted(IArchimateDiagramModel view, String branch) {
        List<IProperty> before = List.copyOf(view.getProperties());
        List<IProperty> after = new java.util.ArrayList<>(before);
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

    static String rememberedUsername() {
        try {
            return InstanceScope.INSTANCE.getNode(NODE).get(USERNAME, "");
        }
        catch(RuntimeException | LinkageError ex) {
            return "";
        }
    }

    static void rememberUsername(String username) {
        try {
            IEclipsePreferences preferences = InstanceScope.INSTANCE.getNode(NODE);
            preferences.put(USERNAME, username.strip());
            preferences.flush();
        }
        catch(Exception | LinkageError ex) {
            // only a convenience
        }
    }

    /** Asks the branch (when given), username and password; keeps the username for next time. */
    static final class SignInDialog extends Dialog {
        private final String title;
        private final String url;
        private final String info;
        private boolean remember;
        private com.pixlabs.archi.enterprisetoolkit.connectors.RememberPassword rememberPassword;
        private String branch;
        private String username;
        private char[] password = new char[0];
        private Text branchText;
        private Text usernameText;
        private Text passwordText;

        SignInDialog(Shell shell, String title, String url, String info, String branch) {
            super(shell);
            this.title = title;
            this.url = url;
            this.info = info;
            this.branch = branch;
        }

        @Override
        protected void configureShell(Shell shell) {
            super.configureShell(shell);
            shell.setText(title);
        }

        @Override
        protected Control createDialogArea(Composite parent) {
            Composite area = (Composite)super.createDialogArea(parent);
            area.setLayout(new GridLayout(2, false));
            Label label = new Label(area, SWT.WRAP);
            label.setText(info);
            label.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1));
            if(branch != null) {
                branchText = field(area, "Branch:", SWT.BORDER);
                branchText.setText(branch);
            }
            usernameText = field(area, "Username:", SWT.BORDER);
            usernameText.setText(rememberedUsername());
            passwordText = field(area, "Password:", SWT.BORDER | SWT.PASSWORD);
            passwordText.setMessage("password or personal access token");
            rememberPassword = new com.pixlabs.archi.enterprisetoolkit.connectors.RememberPassword(area, 2, () -> url, usernameText, passwordText);
            (usernameText.getText().isBlank() ? usernameText : passwordText).setFocus();
            return area;
        }

        private static Text field(Composite area, String name, int style) {
            new Label(area, SWT.NONE).setText(name);
            Text text = new Text(area, style);
            GridData data = new GridData(SWT.FILL, SWT.CENTER, true, false);
            data.widthHint = 380;
            text.setLayoutData(data);
            return text;
        }

        @Override
        protected void okPressed() {
            if(branchText != null) {
                String chosen = branchText.getText().strip();
                if(chosen.isEmpty() || chosen.matches(".*[\\s~^:?*\\[\\\\].*") || chosen.contains("..")) {
                    MessageDialog.openInformation(getShell(), title, "Give a valid branch name (no spaces, ~ ^ : ? * [ \\ or ..).");
                    return;
                }
                branch = chosen;
            }
            username = usernameText.getText().strip();
            password = passwordText.getTextChars();
            remember = rememberPassword.ticked();
            rememberUsername(username);
            super.okPressed();
        }

        @Override
        protected void createButtonsForButtonBar(Composite parent) {
            createButton(parent, IDialogConstants.OK_ID, branch != null ? "Submit" : "Sign in", true);
            createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
        }

        String username() {
            return username;
        }

        char[] password() {
            return password;
        }
    }
}
