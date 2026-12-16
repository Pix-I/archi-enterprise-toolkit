package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.Arrays;
import java.util.function.Supplier;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Text;

/**
 * The "Remember password" checkbox and Forget button of a git sign-in (Load file from git; the
 * patterns repository's sign-in is kept without asking, see {@link GitSignIn}): fills in the username and password remembered for
 * the repository's host, and remembers them in Archi's secure storage once a sign-in worked
 * with the box ticked ({@link GitSecrets}). Not shown when Archi has no secure storage.
 */
public final class RememberPassword {

    private final Supplier<String> url;
    private final Text username;
    private final Text password;
    private Button remember;
    private Button forget;

    /** Adds the row to the parent (spanning span columns of its grid). */
    public RememberPassword(Composite parent, int span, Supplier<String> url, Text username, Text password) {
        this.url = url;
        this.username = username;
        this.password = password;
        if(!GitSecrets.available()) {
            return;
        }
        Composite row = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(2, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        row.setLayout(layout);
        row.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, span, 1));
        remember = new Button(row, SWT.CHECK);
        remember.setText("Remember password (in Archi's secure storage)");
        remember.setToolTipText("Kept encrypted for this host once signing in works; Forget removes it");
        forget = new Button(row, SWT.PUSH);
        forget.setText("Forget");
        forget.addListener(SWT.Selection, e -> forget());
        fill();
    }

    /** Fills in the sign-in remembered for the repository's host (when the password field is empty). */
    public void fill() {
        if(remember == null || remember.isDisposed()) {
            return;
        }
        boolean has = GitSecrets.has(url.get());
        forget.setEnabled(has);
        if(!has || !password.getText().isEmpty()) {
            return;
        }
        GitSecrets.Saved saved = GitSecrets.load(url.get());
        if(saved != null) {
            if(username.getText().isBlank() || username.getText().strip().equals(saved.username())) {
                username.setText(saved.username());
                password.setTextChars(saved.password());
                remember.setSelection(true);
            }
            Arrays.fill(saved.password(), '\0');
        }
    }

    /** After a sign-in worked: remembers it when the box is ticked. Call on the UI thread. */
    public void signedIn() {
        if(remember == null || remember.isDisposed() || !remember.getSelection()) {
            return;
        }
        char[] secret = password.getTextChars();
        try {
            String problem = GitSecrets.save(url.get(), username.getText(), secret);
            if(problem != null) {
                MessageDialog.openWarning(remember.getShell(), "Remember password", problem);
            }
            forget.setEnabled(GitSecrets.has(url.get()));
        }
        finally {
            Arrays.fill(secret, '\0');
        }
    }

    /** Whether the box is ticked (false when not shown). */
    public boolean ticked() {
        return remember != null && !remember.isDisposed() && remember.getSelection();
    }

    private void forget() {
        GitSecrets.forget(url.get());
        password.setText("");
        remember.setSelection(false);
        forget.setEnabled(false);
    }
}
