package com.pixlabs.archi.enterprisetoolkit.model;

import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTError;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.LocationAdapter;
import org.eclipse.swt.browser.LocationEvent;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Text;

/**
 * A read-only view of Markdown text, rendered as in the Markdown editor's preview (links open in
 * the system browser); plain text when this computer has no embedded browser.
 */
public final class MarkdownView {

    private Browser browser;
    private Text text;

    public MarkdownView(Composite parent) {
        try {
            browser = new Browser(parent, SWT.BORDER);
            browser.addLocationListener(new LocationAdapter() {
                @Override
                public void changing(LocationEvent event) {
                    if(event.location != null && event.location.matches("(?i)(https?|mailto):.*")) {
                        event.doit = false;
                        org.eclipse.swt.program.Program.launch(event.location);
                    }
                }
            });
        }
        catch(SWTError ex) {
            browser = null;
            text = new Text(parent, SWT.BORDER | SWT.MULTI | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL);
        }
        set("");
    }

    /** The widget, to lay it out. */
    public Control control() {
        return browser != null ? browser : text;
    }

    /** Shows the Markdown. */
    public void set(String markdown) {
        String value = markdown == null ? "" : markdown;
        if(browser != null && !browser.isDisposed()) {
            browser.setText(Markdown.page(value), true);
        }
        else if(text != null && !text.isDisposed()) {
            text.setText(value);
        }
    }
}
