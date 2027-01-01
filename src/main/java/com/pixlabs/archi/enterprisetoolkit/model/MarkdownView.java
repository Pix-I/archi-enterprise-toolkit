package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.function.Function;

import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTError;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.LocationAdapter;
import org.eclipse.swt.browser.LocationEvent;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/**
 * A read-only view of Markdown text, in the light or dark colours of its window (links open in
 * the system browser); plain text when this computer has no embedded browser. Also shows a
 * {@link PatternOverview} and an {@link ApplicationCard}.
 */
public final class MarkdownView {

    private Browser browser;
    private Text text;
    /** The page shown, given whether it is for a dark window, and how it was last drawn. */
    private Function<Boolean, String> shown;
    private boolean dark;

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
            Listener recolour = e -> recolour();
            Shell shell = parent.getShell();
            shell.addListener(SWT.Activate, recolour);
            browser.addDisposeListener(e -> {
                if(!shell.isDisposed()) {
                    shell.removeListener(SWT.Activate, recolour);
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

    /** Shows the Markdown, in the light or dark colours of the window. */
    public void set(String markdown) {
        set("", markdown);
    }

    /** Shows the Markdown under a title (nothing at all when there is no Markdown). */
    void set(String title, String markdown) {
        String value = markdown == null ? "" : markdown;
        String heading = value.isBlank() ? "" : title;
        show(dark -> Markdown.page(value, heading, dark), heading.isEmpty() ? value : heading + "\n\n" + value);
    }

    /** Shows what a template is matched on, in the light or dark colours of the window. */
    void set(PatternOverview overview) {
        if(overview == null) {
            set("");
        }
        else {
            show(overview::html, overview.text());
        }
    }

    /** Shows an application of the referential, in the light or dark colours of the window. */
    void set(ApplicationCard card) {
        if(card == null) {
            set("");
        }
        else {
            show(card::html, card.text());
        }
    }

    private void show(Function<Boolean, String> page, String plain) {
        if(browser != null && !browser.isDisposed()) {
            shown = page;
            dark = isDark(browser.getParent().getBackground().getRGB());
            browser.setText(page.apply(dark), true);
        }
        else if(text != null && !text.isDisposed()) {
            text.setText(plain);
        }
    }

    /** Draws the page again when the window's colours changed (Archi colours a window after it is built). */
    private void recolour() {
        if(!browser.isDisposed() && shown != null && dark != isDark(browser.getParent().getBackground().getRGB())) {
            dark = !dark;
            browser.setText(shown.apply(dark), true);
        }
    }

    private static boolean isDark(org.eclipse.swt.graphics.RGB colour) {
        return 0.299 * colour.red + 0.587 * colour.green + 0.114 * colour.blue < 128;
    }
}
