package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTError;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.LocationAdapter;
import org.eclipse.swt.browser.LocationEvent;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;

/**
 * The Markdown editor: the text on the left, a live preview on the right, a small
 * toolbar for the usual formatting, and "Export .md..." to save the text as a file.
 * <p>
 * "Save" keeps the text (see {@link #text()}); the handler puts it in the model.
 */
public class MarkdownEditorDialog extends Dialog {

    private static final int EXPORT_ID = IDialogConstants.CLIENT_ID + 1;
    private static final int PREVIEW_DELAY = 250; // ms after the last key

    /** The folder of the last export, offered again for the next one. */
    private static String lastFolder;

    private final String title;
    private final String fileName;
    private String text;
    private String saveLabel = "Save";

    private Text editor;
    private Browser preview;
    private Font monospace;
    private boolean previewPending;

    /**
     * @param title    what is edited, e.g. "Documentation of Customer (Business Actor)"
     * @param fileName the name offered for the export, without ".md"
     * @param text     the Markdown to start with
     */
    public MarkdownEditorDialog(Shell parent, String title, String fileName, String text) {
        super(parent);
        this.title = title;
        this.fileName = fileName;
        this.text = text == null ? "" : text;
        setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
    }

    /** Names the Save button otherwise (e.g. "Next" when describing several pattern requests in turn). */
    public MarkdownEditorDialog withSaveLabel(String label) {
        this.saveLabel = label;
        return this;
    }

    /** The Markdown as it was when the dialog closed. */
    public String text() {
        return text;
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Markdown editor");
    }

    @Override
    protected Point getInitialSize() {
        return new Point(1100, 700);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);

        Label heading = new Label(area, SWT.NONE);
        heading.setText(title);
        heading.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        ToolBar toolbar = new ToolBar(area, SWT.FLAT | SWT.WRAP);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        tool(toolbar, "B", "Bold (Ctrl+B)", () -> wrap("**", "**", "bold"));
        tool(toolbar, "I", "Italic (Ctrl+I)", () -> wrap("*", "*", "italic"));
        tool(toolbar, "S", "Strikethrough", () -> wrap("~~", "~~", "text"));
        tool(toolbar, "Code", "Inline code", () -> wrap("`", "`", "code"));
        new ToolItem(toolbar, SWT.SEPARATOR);
        tool(toolbar, "H1", "Heading 1", () -> prefixLines("# "));
        tool(toolbar, "H2", "Heading 2", () -> prefixLines("## "));
        tool(toolbar, "H3", "Heading 3", () -> prefixLines("### "));
        new ToolItem(toolbar, SWT.SEPARATOR);
        tool(toolbar, "• List", "Bullet list", () -> prefixLines("- "));
        tool(toolbar, "1. List", "Numbered list", () -> prefixLines("1. "));
        tool(toolbar, "☐ Task", "Task list", () -> prefixLines("- [ ] "));
        tool(toolbar, "Quote", "Block quote", () -> prefixLines("> "));
        new ToolItem(toolbar, SWT.SEPARATOR);
        tool(toolbar, "Link", "Link (Ctrl+K)", () -> wrap("[", "](https://)", "text"));
        tool(toolbar, "Code block", "Code block", () -> wrap("```\n", "\n```", "code"));
        tool(toolbar, "Table", "Table", () -> insert("\n| Column 1 | Column 2 |\n| --- | --- |\n| Value | Value |\n"));
        tool(toolbar, "Rule", "Horizontal rule", () -> insert("\n---\n"));

        SashForm sash = new SashForm(area, SWT.HORIZONTAL);
        GridData sashData = new GridData(SWT.FILL, SWT.FILL, true, true);
        sashData.heightHint = 450;
        sash.setLayoutData(sashData);

        editor = new Text(sash, SWT.MULTI | SWT.WRAP | SWT.V_SCROLL | SWT.BORDER);
        FontData[] data = editor.getFont().getFontData();
        String face = "win32".equals(SWT.getPlatform()) ? "Consolas" : "cocoa".equals(SWT.getPlatform()) ? "Menlo" : "Monospace";
        monospace = new Font(editor.getDisplay(), face, data.length > 0 ? data[0].getHeight() : 11, SWT.NORMAL);
        editor.setFont(monospace);
        editor.setText(text);
        editor.setTabs(4);
        editor.addModifyListener(e -> schedulePreview());
        editor.addListener(SWT.KeyDown, e -> {
            if((e.stateMask & SWT.MOD1) == 0) {
                return;
            }
            switch(Character.toLowerCase((char)e.keyCode)) {
                case 'b' -> { wrap("**", "**", "bold"); e.doit = false; }
                case 'i' -> { wrap("*", "*", "italic"); e.doit = false; }
                case 'k' -> { wrap("[", "](https://)", "text"); e.doit = false; }
                case 'a' -> { editor.selectAll(); e.doit = false; }
                default -> { }
            }
        });

        try {
            preview = new Browser(sash, SWT.BORDER);
            // Links open nothing inside the preview
            preview.addLocationListener(new LocationAdapter() {
                @Override
                public void changing(LocationEvent event) {
                    if(!"about:blank".equals(event.location) && !event.location.startsWith("data:")) {
                        event.doit = false;
                    }
                }
            });
        }
        catch(SWTError e) {
            preview = null;
            Label none = new Label(sash, SWT.WRAP);
            none.setText("The preview is not available on this system (" + e.getMessage() + ").");
        }
        sash.setWeights(new int[] {1, 1});
        updatePreview();
        editor.setFocus();
        return area;
    }

    private void tool(ToolBar toolbar, String label, String tip, Runnable action) {
        ToolItem item = new ToolItem(toolbar, SWT.PUSH);
        item.setText(label);
        item.setToolTipText(tip);
        item.addListener(SWT.Selection, e -> {
            action.run();
            editor.setFocus();
        });
    }

    /** Puts the selection between before and after (or a placeholder when nothing is selected). */
    private void wrap(String before, String after, String placeholder) {
        Point selection = editor.getSelection();
        String selected = editor.getSelectionText();
        String inner = selected.isEmpty() ? placeholder : selected;
        editor.insert(before + inner + after);
        editor.setSelection(selection.x + before.length(), selection.x + before.length() + inner.length());
    }

    /** Starts each selected line (or the current line) with the prefix. */
    private void prefixLines(String prefix) {
        String all = editor.getText();
        Point selection = editor.getSelection();
        int start = all.lastIndexOf('\n', Math.max(0, selection.x - 1)) + 1;
        if(selection.x == 0) {
            start = 0;
        }
        int end = all.indexOf('\n', Math.max(selection.y - (selection.y > selection.x ? 1 : 0), start));
        if(end < 0) {
            end = all.length();
        }
        String[] lines = all.substring(start, end).split("\n", -1);
        StringBuilder out = new StringBuilder();
        for(int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String p = prefix.startsWith("1. ") ? (i + 1) + ". " : prefix;
            out.append(line.startsWith(p) ? line.substring(p.length()) : p + line); // a second click removes it
            if(i < lines.length - 1) {
                out.append('\n');
            }
        }
        editor.setSelection(start, end);
        editor.insert(out.toString());
        editor.setSelection(start + out.length());
    }

    private void insert(String snippet) {
        editor.insert(snippet);
    }

    private void schedulePreview() {
        if(previewPending) {
            return;
        }
        previewPending = true;
        editor.getDisplay().timerExec(PREVIEW_DELAY, () -> {
            previewPending = false;
            if(!editor.isDisposed()) {
                updatePreview();
            }
        });
    }

    private void updatePreview() {
        if(preview != null && !preview.isDisposed()) {
            preview.setText(Markdown.page(editor.getText()), true);
        }
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, EXPORT_ID, "Export .md...", false);
        // Keep the export button apart from Save and Cancel
        ((GridLayout)parent.getLayout()).numColumns++;
        new Label(parent, SWT.NONE).setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        createButton(parent, IDialogConstants.OK_ID, saveLabel, true);
        createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
        parent.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == EXPORT_ID) {
            export();
            return;
        }
        if(buttonId == IDialogConstants.OK_ID) {
            text = editor.getText();
        }
        super.buttonPressed(buttonId);
    }

    /** Saves the editor's text (saved in the model or not) as a .md file. */
    private void export() {
        FileDialog dialog = new FileDialog(getShell(), SWT.SAVE);
        dialog.setText("Export Markdown");
        dialog.setFilterExtensions(new String[] {"*.md", "*.*"});
        dialog.setFilterNames(new String[] {"Markdown (*.md)", "All files"});
        dialog.setFileName(fileName(fileName) + ".md");
        if(lastFolder != null) {
            dialog.setFilterPath(lastFolder);
        }
        dialog.setOverwrite(true);
        String chosen = dialog.open();
        if(chosen == null) {
            return;
        }
        Path path = Path.of(chosen);
        if(!path.getFileName().toString().contains(".")) {
            path = path.resolveSibling(path.getFileName() + ".md");
        }
        try {
            Files.writeString(path, export(editor.getText()), StandardCharsets.UTF_8);
            lastFolder = path.getParent() == null ? null : path.getParent().toString();
            MessageDialog.openInformation(getShell(), "Export Markdown", "Saved " + path + ".");
        }
        catch(IOException e) {
            MessageDialog.openError(getShell(), "Export Markdown", "Could not save " + path + ":\n" + e.getMessage());
        }
    }

    /** The file's text: the Markdown, ending with one line break, with the system's line breaks kept as \n. */
    static String export(String markdown) {
        String text = markdown.replace("\r\n", "\n").replace('\r', '\n');
        return text.isEmpty() || text.endsWith("\n") ? text : text + "\n";
    }

    /** A file name from an object's name: characters files can't have become "_". */
    static String fileName(String name) {
        String clean = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").strip();
        clean = clean.replaceAll("[. ]+$", "");
        return clean.isEmpty() ? "documentation" : clean;
    }

    @Override
    public boolean close() {
        boolean closed = super.close();
        if(closed && monospace != null) {
            monospace.dispose();
        }
        return closed;
    }
}
