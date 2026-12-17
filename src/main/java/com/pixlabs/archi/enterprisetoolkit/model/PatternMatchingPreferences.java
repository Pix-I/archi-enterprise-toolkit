package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.Text;

/**
 * Preferences > Pattern matching: edits the two lists of Suggest application patterns in
 * sub-tabs, Synonyms (synonyms.txt) and Stop words (stop-words.txt), with a live check of what
 * each list holds and a "Try a text" line showing how a text is read with the lists as
 * edited. {@link #save()} (the window's OK) writes the lists that changed to the config folder
 * of the build (else Archi's workspace, see {@link PatternSuggestions#editableFolder()}); the
 * Suggest application patterns window uses them at its next Refresh.
 */
public final class PatternMatchingPreferences {

    /** One list's sub-tab: its file, the text loaded, and its editor. */
    private final class ListEditor {

        final String file;
        final boolean synonyms;
        String loaded = "";
        Text text;
        Label from;
        Text check;

        ListEditor(String file, boolean synonyms) {
            this.file = file;
            this.synonyms = synonyms;
        }

        Control create(Composite parent, String help) {
            Composite page = new Composite(parent, SWT.NONE);
            page.setLayout(new GridLayout(1, false));
            Label helpLabel = new Label(page, SWT.WRAP);
            helpLabel.setText(help);
            GridData helpData = new GridData(SWT.FILL, SWT.TOP, true, false);
            helpData.widthHint = 700;
            helpLabel.setLayoutData(helpData);
            // the buttons and where the list was read from first, so a long list or a long check never hides them
            Composite buttons = new Composite(page, SWT.NONE);
            GridLayout buttonsLayout = new GridLayout(3, false);
            buttonsLayout.marginWidth = 0;
            buttons.setLayout(buttonsLayout);
            buttons.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
            Button reload = new Button(buttons, SWT.PUSH);
            reload.setText("Reload from file");
            reload.setToolTipText("Drops the changes made here and reads " + file + " again");
            reload.addListener(SWT.Selection, e -> load());
            Button builtIn = new Button(buttons, SWT.PUSH);
            builtIn.setText("Use the plugin's copy");
            builtIn.setToolTipText("Replaces the text with the copy of " + file + " built into the plugin (saved only on OK)");
            builtIn.addListener(SWT.Selection, e -> useBuiltIn());
            from = new Label(buttons, SWT.WRAP);
            GridData fromData = new GridData(SWT.FILL, SWT.CENTER, true, false);
            fromData.widthHint = 400;
            from.setLayoutData(fromData);
            text = new Text(page, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL);
            text.setFont(JFaceResources.getTextFont());
            GridData textData = new GridData(SWT.FILL, SWT.FILL, true, true);
            textData.heightHint = 300;
            textData.widthHint = 700;
            text.setLayoutData(textData);
            text.addModifyListener(e -> changedText());
            // the check keeps its height and scrolls: many groups or warnings don't push the page down
            check = new Text(page, SWT.READ_ONLY | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
            GridData checkData = new GridData(SWT.FILL, SWT.TOP, true, false);
            checkData.widthHint = 700;
            checkData.heightHint = 4 * check.getLineHeight();
            check.setLayoutData(checkData);
            load();
            return page;
        }

        void load() {
            try {
                PatternSuggestions.Source source = PatternSuggestions.read(file);
                loaded = String.join("\n", source.lines());
                text.setText(loaded);
                from.setText("Read from " + source.where() + ".");
            }
            catch(Exception ex) {
                from.setText("Could not read " + file + ": " + ex.getMessage());
            }
            changedText();
        }

        void useBuiltIn() {
            try(InputStream in = PatternSuggestions.class.getResourceAsStream("/" + PatternSuggestions.FOLDER + "/" + file)) {
                if(in == null) {
                    MessageDialog.openInformation(text.getShell(), "Preferences", "The plugin has no copy of " + file + ".");
                    return;
                }
                text.setText(new String(in.readAllBytes(), StandardCharsets.UTF_8).stripTrailing());
            }
            catch(Exception ex) {
                MessageDialog.openError(text.getShell(), "Preferences", "Could not read the plugin's copy of " + file + ":\n" + ex.getMessage());
            }
        }

        /** The editor's text with \\n line ends (SWT gives \\r\\n on Windows). */
        String value() {
            return text.getText().replace("\r\n", "\n").replace('\r', '\n');
        }

        List<String> lines() {
            return Arrays.asList(value().split("\n", -1));
        }

        boolean changed() {
            return text != null && !text.isDisposed() && !value().equals(loaded);
        }

        /** The live check under the editor. */
        void changedText() {
            if(check == null) {
                return;
            }
            String state = changed() ? "  (changed: saved on OK)" : "";
            if(synonyms) {
                List<List<String>> groups = PatternMatcher.parseSynonyms(lines());
                PatternMatcher.Analyzer analyzer = new PatternMatcher.Analyzer(groups, List.of());
                List<String> warnings = analyzer.warnings();
                List<String> single = groups.stream().filter(g -> g.size() < 2).map(g -> g.get(0)).toList();
                check.setText(groups.size() + " group" + (groups.size() == 1 ? "" : "s") + state
                        + (single.isEmpty() ? "" : ". A group needs two terms or more; alone: " + String.join(", ", single) + ".")
                        + (warnings.isEmpty() ? "" : " " + String.join(" ", warnings)));
            }
            else {
                int count = new LinkedHashSet<>(PatternMatcher.parseStopWords(lines())).size();
                check.setText(count + " stop word" + (count == 1 ? "" : "s") + state);
            }
            check.getParent().layout(true);
            preview();
        }
    }

    private final Composite page;
    private final ListEditor synonyms = new ListEditor(PatternSuggestions.SYNONYMS, true);
    private final ListEditor stopWords = new ListEditor(PatternSuggestions.STOP_WORDS, false);
    private Text sample;
    private Text result;

    public PatternMatchingPreferences(Composite parent) {
        page = new Composite(parent, SWT.NONE);
        page.setLayout(new GridLayout(1, false));

        Label intro = new Label(page, SWT.WRAP);
        Path folder = PatternSuggestions.editableFolder();
        intro.setText("The lists Suggest application patterns uses to compare services with application patterns by meaning. "
                + "OK saves them" + (folder == null ? "" : " in " + folder) + "; the Suggest application patterns window uses them "
                + "at its next Refresh, without a rebuild."
                + (PatternSuggestions.configFolder() == null ? " The config folder of the build is not on this computer, so they are "
                        + "saved in Archi's workspace for this computer only." : ""));
        GridData introData = new GridData(SWT.FILL, SWT.TOP, true, false);
        introData.widthHint = 720;
        intro.setLayoutData(introData);

        TabFolder tabs = new TabFolder(page, SWT.TOP);
        tabs.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        TabItem synonymsTab = new TabItem(tabs, SWT.NONE);
        synonymsTab.setText("Synonyms");
        synonymsTab.setControl(synonyms.create(tabs, "One group per line: terms that mean the same here, separated by commas. The first term "
                + "names the group, and every term of the line counts as it. A term can be several words (long-term storage). Terms "
                + "are stemmed like the texts, so \"archive\" already covers archiving and archived. Lines starting with # are comments."));
        TabItem stopTab = new TabItem(tabs, SWT.NONE);
        stopTab.setText("Stop words");
        stopTab.setControl(stopWords.create(tabs, "Words left out because they say nothing about what a service does, one or more per "
                + "line (spaces or commas). Their stems go too: \"service\" also leaves out \"services\". Lines starting with # are comments."));

        Composite tryIt = new Composite(page, SWT.NONE);
        tryIt.setLayout(new GridLayout(2, false));
        tryIt.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        new Label(tryIt, SWT.NONE).setText("Try a text:");
        sample = new Text(tryIt, SWT.BORDER | SWT.SINGLE);
        sample.setMessage("e.g. Archiving service for long-term storage of invoices");
        sample.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        sample.addModifyListener(e -> preview());
        // fixed height, scrolling: a long text's terms don't push the page down
        result = new Text(tryIt, SWT.READ_ONLY | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
        GridData resultData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        resultData.widthHint = 700;
        resultData.heightHint = 3 * result.getLineHeight();
        result.setLayoutData(resultData);
        preview();
    }

    public Control control() {
        return page;
    }

    /** Whether a list was edited since it was read. */
    public boolean changed() {
        return synonyms.changed() || stopWords.changed();
    }

    /** Writes the lists that changed. */
    public void save() throws Exception {
        for(ListEditor editor : List.of(synonyms, stopWords)) {
            if(editor.changed()) {
                PatternSuggestions.write(editor.file, editor.value());
                editor.loaded = editor.value();
            }
        }
    }

    /** How the sample text reads with the lists as edited: each term, and the words left out. */
    private void preview() {
        if(result == null || sample == null || synonyms.text == null || stopWords.text == null) {
            return;
        }
        String text = sample.getText();
        if(text.isBlank()) {
            result.setText("Type a service's name or documentation to see the terms it is matched with.");
            result.getParent().layout(true);
            return;
        }
        PatternMatcher.Analyzer analyzer = new PatternMatcher.Analyzer(PatternMatcher.parseSynonyms(synonyms.lines()),
                PatternMatcher.parseStopWords(stopWords.lines()));
        List<String> terms = new ArrayList<>();
        Set<String> used = new LinkedHashSet<>();
        for(PatternMatcher.Token token : analyzer.analyze(text)) {
            used.addAll(Arrays.asList(token.words().split(" ")));
            terms.add(token.key().startsWith("=") ? token.words() + " → " + token.label() + " (synonym)"
                    : token.words().equals(token.key()) ? token.words() : token.words() + " → " + token.key());
        }
        List<String> dropped = PatternMatcher.Analyzer.words(text).stream().filter(w -> !used.contains(w)).distinct().toList();
        result.setText("Terms: " + (terms.isEmpty() ? "none" : String.join("  ·  ", terms))
                + (dropped.isEmpty() ? "" : "\nLeft out (stop words or numbers): " + String.join(", ", dropped)));
        result.getParent().layout(true);
        page.layout(true, true);
    }
}
