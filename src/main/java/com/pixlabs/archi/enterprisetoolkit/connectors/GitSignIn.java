package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

/**
 * The git sign-in of the patterns repository (and of the pattern requests' one): asked once,
 * then kept, encrypted, in Archi's secure storage ({@link GitSecrets}, one per host) and used
 * without asking. When the server refuses it (the password or token expired or was changed),
 * it is forgotten and asked again, saying why. A repository open to everyone is read without
 * asking. Without secure storage the sign-in is kept for this session only.
 */
public final class GitSignIn {

    /** Something done with a sign-in (username and password may be empty: anonymous). */
    @FunctionalInterface
    public interface Action<T> {
        T run(String username, char[] password) throws GitFile.GitFileException;
    }

    /** The user closed the sign-in window. */
    public static final class Cancelled extends Exception {
        private static final long serialVersionUID = 1L;

        Cancelled() {
            super("Sign-in cancelled.");
        }
    }

    private record Credentials(String username, char[] password) {
        Credentials copy() {
            return new Credentials(username, Arrays.copyOf(password, password.length));
        }
    }

    private static final String NODE = "com.pixlabs.archi.enterprisetoolkit";
    private static final String USERNAME = "patternRequests.username";

    /** Sign-ins that worked in this session, by host (also those kept in secure storage, so it is read once). */
    private static final Map<String, Credentials> SESSION = new ConcurrentHashMap<>();

    private GitSignIn() {
    }

    /** Whether a sign-in is known for the repository's host (kept, or used in this session). */
    public static boolean known(String url) {
        String host = GitSecrets.host(url);
        return host != null && (SESSION.containsKey(host) || GitSecrets.has(url));
    }

    /** The username kept or last typed for the repository's host ("" when none). */
    public static String username(String url) {
        String host = GitSecrets.host(url);
        Credentials session = host == null ? null : SESSION.get(host);
        if(session != null) {
            return session.username();
        }
        return lastUsername();
    }

    /**
     * Runs the action with the repository host's sign-in: the one kept, else anonymously first
     * (when anonymous is true), else asked. When the server refuses it, it is forgotten and asked
     * again, with why. A sign-in that worked is kept in secure storage. Callable from any thread:
     * the sign-in window opens on the UI thread (why says what it is for).
     */
    public static <T> T run(String url, String why, boolean anonymous, Action<T> action) throws GitFile.GitFileException, Cancelled {
        Credentials credentials = load(url);
        boolean kept = credentials != null;
        boolean tryAnonymous = !kept && anonymous;
        String problem = null;
        while(true) {
            if(credentials == null && !tryAnonymous) {
                credentials = ask(url, why, problem);
                if(credentials == null) {
                    throw new Cancelled();
                }
            }
            Credentials used = tryAnonymous ? new Credentials("", new char[0]) : credentials;
            try {
                T result = action.run(used.username(), used.password());
                if(!tryAnonymous && !kept) {
                    keep(url, credentials);
                }
                return result;
            }
            catch(GitFile.GitFileException ex) {
                if(!ex.authentication()) {
                    throw ex;
                }
                if(tryAnonymous) {
                    tryAnonymous = false;
                    problem = null;
                }
                else {
                    problem = kept ? "The server refused the password kept for " + GitSecrets.host(url)
                            + ": it may have expired or been changed. Sign in again." : ex.getMessage();
                    if(kept) {
                        forget(url);
                    }
                    kept = false;
                    Arrays.fill(credentials.password(), '\0');
                    credentials = null;
                }
            }
        }
    }

    /**
     * Asks for a new sign-in for the repository's host (forgetting the one kept) and checks it
     * with check; returns false when cancelled. Call on the UI thread or any other.
     */
    public static <T> boolean change(String url, String why, Action<T> check) throws GitFile.GitFileException {
        forget(url);
        try {
            run(url, why, false, check);
            return true;
        }
        catch(Cancelled ex) {
            return false;
        }
    }

    /** Forgets the sign-in of the repository's host, in this session and in secure storage. */
    public static void forget(String url) {
        String host = GitSecrets.host(url);
        if(host != null) {
            Credentials old = SESSION.remove(host);
            if(old != null) {
                Arrays.fill(old.password(), '\0');
            }
        }
        GitSecrets.forget(url);
    }

    /** A copy of the sign-in known for the host, or null. */
    private static Credentials load(String url) {
        String host = GitSecrets.host(url);
        if(host == null) {
            return null;
        }
        Credentials session = SESSION.get(host);
        if(session != null) {
            return session.copy();
        }
        GitSecrets.Saved saved = GitSecrets.load(url);
        if(saved == null) {
            return null;
        }
        Credentials credentials = new Credentials(saved.username(), saved.password());
        SESSION.put(host, credentials.copy());
        return credentials;
    }

    /** Keeps a sign-in that worked: in this session, and in secure storage when Archi has it. */
    private static void keep(String url, Credentials credentials) {
        String host = GitSecrets.host(url);
        if(host == null) {
            return;
        }
        SESSION.put(host, credentials.copy());
        rememberUsername(credentials.username());
        if(GitSecrets.available()) {
            String problem = GitSecrets.save(url, credentials.username(), credentials.password());
            if(problem != null) {
                org.eclipse.core.runtime.ILog.of(GitSignIn.class).warn("The git sign-in is kept for this session only: " + problem);
            }
        }
    }

    static String lastUsername() {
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
            preferences.put(USERNAME, username == null ? "" : username.strip());
            preferences.flush();
        }
        catch(Exception | LinkageError ex) {
            // only a convenience
        }
    }

    /** Opens the sign-in window on the UI thread; null when cancelled. */
    private static Credentials ask(String url, String why, String problem) {
        Display display = PlatformUI.isWorkbenchRunning() ? PlatformUI.getWorkbench().getDisplay() : Display.getDefault();
        AtomicReference<Credentials> result = new AtomicReference<>();
        Runnable open = () -> {
            SignInDialog dialog = new SignInDialog(shell(display), url, why, problem);
            if(dialog.open() == Dialog.OK) {
                result.set(new Credentials(dialog.username, dialog.password));
            }
        };
        if(Display.getCurrent() == display) {
            open.run();
        }
        else {
            display.syncExec(open);
        }
        return result.get();
    }

    private static Shell shell(Display display) {
        if(PlatformUI.isWorkbenchRunning()) {
            IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            if(window == null && PlatformUI.getWorkbench().getWorkbenchWindowCount() > 0) {
                window = PlatformUI.getWorkbench().getWorkbenchWindows()[0];
            }
            if(window != null) {
                return window.getShell();
            }
        }
        return display.getActiveShell();
    }

    /** Username and password (or personal access token) for a host, with what it is for. */
    private static final class SignInDialog extends Dialog {
        private final String url;
        private final String why;
        private final String problem;
        private Text usernameText;
        private Text passwordText;
        private String username;
        private char[] password;

        SignInDialog(Shell shell, String url, String why, String problem) {
            super(shell);
            this.url = url;
            this.why = why;
            this.problem = problem;
        }

        @Override
        protected void configureShell(Shell shell) {
            super.configureShell(shell);
            shell.setText("Git sign-in: " + GitSecrets.host(url));
        }

        @Override
        protected Control createDialogArea(Composite parent) {
            Composite area = (Composite)super.createDialogArea(parent);
            area.setLayout(new GridLayout(2, false));
            if(problem != null && !problem.isBlank()) {
                Label refused = new Label(area, SWT.WRAP);
                refused.setText(problem);
                refused.setForeground(area.getDisplay().getSystemColor(SWT.COLOR_DARK_RED));
                GridData data = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
                data.widthHint = 460;
                refused.setLayoutData(data);
            }
            Label info = new Label(area, SWT.WRAP);
            info.setText((why == null || why.isBlank() ? "" : why + "\n\n") + "Repository: " + url);
            GridData infoData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
            infoData.widthHint = 460;
            info.setLayoutData(infoData);
            new Label(area, SWT.NONE).setText("Username:");
            usernameText = new Text(area, SWT.BORDER);
            usernameText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            usernameText.setText(lastUsername());
            new Label(area, SWT.NONE).setText("Password:");
            passwordText = new Text(area, SWT.BORDER | SWT.PASSWORD);
            passwordText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            passwordText.setMessage("password or personal access token");
            Label kept = new Label(area, SWT.WRAP);
            kept.setText(GitSecrets.available()
                    ? "Asked once: it is kept, encrypted, in Archi's secure storage, and asked again only if the server refuses it (expired or changed)."
                    : "Archi has no secure storage here: the password is kept until Archi closes.");
            GridData keptData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
            keptData.widthHint = 460;
            kept.setLayoutData(keptData);
            (usernameText.getText().isBlank() ? usernameText : passwordText).setFocus();
            return area;
        }

        @Override
        protected void createButtonsForButtonBar(Composite parent) {
            createButton(parent, IDialogConstants.OK_ID, "Sign in", true);
            createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
        }

        @Override
        protected void okPressed() {
            if(passwordText.getText().isEmpty()) {
                MessageDialog.openInformation(getShell(), "Git sign-in", "Type the password or personal access token.");
                return;
            }
            username = usernameText.getText().strip();
            password = passwordText.getTextChars();
            super.okPressed();
        }
    }
}
