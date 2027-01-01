package com.pixlabs.archi.enterprisetoolkit;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

import com.pixlabs.archi.enterprisetoolkit.model.PatternMatchingPreferences;

/**
 * The "Preferences" window (Archi Toolbox vX.Y.Z menu), in tabs:
 * <ul>
 * <li>Features: the plugin's Java features with a check box each;</li>
 * <li>Pattern matching: the synonym and stop-word lists of Suggest application patterns,
 * edited in sub-tabs (see {@link PatternMatchingPreferences});</li>
 * <li>Quick actions: what its suggestions are learnt from, and a button to forget it
 * ({@link ActionLearning});</li>
 * <li>Release: where newer versions of the plugin come from, and the Admin flag ({@link Releases}).</li>
 * </ul>
 * OK saves every tab (features apply straight away; the lists count at the next Refresh of
 * Suggest application patterns); Cancel leaves everything as it was.
 */
public final class PreferencesDialog extends Dialog {

    /** The tabs, in order: {@link #PreferencesDialog(Shell, int)} opens on one. */
    public static final int FEATURES = 0;
    public static final int PATTERN_MATCHING = 1;

    private final int startTab;
    private Table table;
    private PatternMatchingPreferences patternMatching;
    private Releases.Release release;
    private Button admin;

    public PreferencesDialog(Shell parent) {
        this(parent, FEATURES);
    }

    public PreferencesDialog(Shell parent, int startTab) {
        super(parent);
        this.startTab = startTab;
        setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Preferences");
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));

        TabFolder tabs = new TabFolder(area, SWT.TOP);
        tabs.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        TabItem featuresTab = new TabItem(tabs, SWT.NONE);
        featuresTab.setText("Features");
        featuresTab.setControl(features(tabs));

        TabItem patternTab = new TabItem(tabs, SWT.NONE);
        patternTab.setText("Pattern matching");
        patternMatching = new PatternMatchingPreferences(tabs);
        patternTab.setControl(patternMatching.control());

        TabItem quickTab = new TabItem(tabs, SWT.NONE);
        quickTab.setText("Quick actions");
        quickTab.setControl(quickActions(tabs));

        TabItem releaseTab = new TabItem(tabs, SWT.NONE);
        releaseTab.setText("Release");
        releaseTab.setControl(releases(tabs));
        tabs.setSelection(startTab);
        return area;
    }

    /** The Features tab: one check box per feature, and switch all on / off. */
    private Control features(Composite parent) {
        Composite page = new Composite(parent, SWT.NONE);
        page.setLayout(new GridLayout(1, false));

        Label intro = new Label(page, SWT.WRAP);
        GridData introData = new GridData(SWT.FILL, SWT.TOP, true, false);
        introData.widthHint = 620;
        intro.setLayoutData(introData);
        intro.setText("Choose which features of the Archi Enterprise Toolkit are switched on. A feature that is switched off"
                + " disappears from the menus and stops doing anything automatically. The choice is kept when Archi restarts.");

        table = new Table(page, SWT.CHECK | SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        GridData tableData = new GridData(SWT.FILL, SWT.FILL, true, true);
        tableData.heightHint = Math.min(Features.Feature.values().length + 1, 22) * table.getItemHeight() + 8;
        table.setLayoutData(tableData);
        String[] headers = { "Feature", "Area", "What it does" };
        for(String header : headers) {
            new TableColumn(table, SWT.LEFT).setText(header);
        }
        for(Features.Feature feature : Features.Feature.values()) {
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(new String[] { feature.label(), feature.area(), feature.description() });
            item.setChecked(Features.isEnabled(feature));
            item.setData(feature);
        }
        for(TableColumn column : table.getColumns()) {
            column.pack();
        }

        Composite buttons = new Composite(page, SWT.NONE);
        buttons.setLayout(new GridLayout(2, true));
        for(boolean on : new boolean[] { true, false }) {
            Button button = new Button(buttons, SWT.PUSH);
            button.setText(on ? "Switch all on" : "Switch all off");
            button.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            button.addListener(SWT.Selection, e -> {
                for(TableItem item : table.getItems()) {
                    item.setChecked(on);
                }
            });
        }
        return page;
    }

    /** The Quick actions tab: what is learnt, and Forget (done straight away, after asking). */
    private Control quickActions(Composite parent) {
        Composite page = new Composite(parent, SWT.NONE);
        page.setLayout(new GridLayout(1, false));

        Label intro = new Label(page, SWT.WRAP);
        GridData introData = new GridData(SWT.FILL, SWT.TOP, true, false);
        introData.widthHint = 620;
        intro.setLayoutData(introData);
        intro.setText("Quick actions learns what you usually do, Archi's own actions and the plugin's, and puts up to four of them at its top."
                + " It counts which action you run in which kind of situation: in a view or the model tree, on an element, a relationship,"
                + " a view or a folder, its layer and type, and the view's diagram type. After about three uses in the same situation, the action"
                + " is suggested there.\n\nOnly these counts are kept, in Archi's data folder on this computer: no names and, but for the diagram"
                + " type, no property values of your models. Nothing is sent anywhere. To stop learning and suggesting, switch off \"" + Features.Feature.LEARN_ACTIONS.label()
                + "\" in the Features tab.");

        Label state = new Label(page, SWT.WRAP);
        GridData stateData = new GridData(SWT.FILL, SWT.TOP, true, false);
        stateData.verticalIndent = 12;
        state.setLayoutData(stateData);
        Button forget = new Button(page, SWT.PUSH);
        forget.setText("Forget what was learnt...");
        Runnable refresh = () -> {
            int learnt = ActionLearning.learnt();
            state.setText(learnt == 0 ? "Nothing learnt yet." : learnt == 1 ? "Learnt so far: how you use 1 action."
                    : "Learnt so far: how you use " + learnt + " different actions.");
            forget.setEnabled(learnt > 0);
        };
        refresh.run();
        forget.addListener(SWT.Selection, e -> {
            if(MessageDialog.openQuestion(getShell(), "Preferences",
                    "Forget which actions you use? Quick actions goes back to its usual entries, and starts learning again. This can't be undone.")) {
                ActionLearning.forget();
                refresh.run();
            }
        });
        return page;
    }

    /** The Release tab: the build folder, or one of the releases of releases.json. */
    private Control releases(Composite parent) {
        Composite page = new Composite(parent, SWT.NONE);
        page.setLayout(new GridLayout(1, false));

        Label intro = new Label(page, SWT.WRAP);
        GridData introData = new GridData(SWT.FILL, SWT.TOP, true, false);
        introData.widthHint = 620;
        intro.setLayoutData(introData);
        intro.setText("Choose where \"" + Features.Feature.AUTO_UPDATE.label() + "\" finds newer versions of the plugin. With a git release,"
                + " Archi also looks for one each time it starts, and asks before installing it. An older version is never installed.");

        List<Releases.Release> all = Releases.all();
        release = Releases.chosen();
        addRelease(page, null, "Build folder (default): the folder the plugin was built in");
        for(Releases.Release one : all) {
            addRelease(page, one, one.name() + (one.git() ? " (git): " : " (local): ") + one.where());
        }
        if(all.isEmpty()) {
            Label none = new Label(page, SWT.WRAP);
            GridData noneData = new GridData(SWT.FILL, SWT.TOP, true, false);
            noneData.widthHint = 620;
            noneData.verticalIndent = 12;
            none.setLayoutData(noneData);
            none.setText("No other release is set up: give them a \"path\" in config/connectors/releases.json, then build the plugin again.");
        }

        admin = new Button(page, SWT.CHECK);
        admin.setText("Admin: show the entries for managing the patterns (Rules && patterns > Manage patterns...)");
        admin.setSelection(Releases.isAdmin());
        GridData adminData = new GridData(SWT.FILL, SWT.TOP, true, false);
        adminData.verticalIndent = 20;
        admin.setLayoutData(adminData);
        return page;
    }

    private void addRelease(Composite page, Releases.Release one, String text) {
        Button button = new Button(page, SWT.RADIO);
        button.setText(text.replace("&", "&&"));
        button.setSelection(Objects.equals(one, release));
        button.addListener(SWT.Selection, e -> {
            if(button.getSelection()) {
                release = one;
            }
        });
    }

    @Override
    protected void okPressed() {
        try {
            patternMatching.save();
        }
        catch(Exception ex) {
            MessageDialog.openError(getShell(), "Preferences", "Could not save the pattern matching lists:\n" + ex.getMessage());
            return;
        }
        Map<Features.Feature, Boolean> choices = new EnumMap<>(Features.Feature.class);
        for(TableItem item : table.getItems()) {
            choices.put((Features.Feature)item.getData(), item.getChecked());
        }
        Features.setEnabled(choices);
        Releases.choose(release);
        Releases.setAdmin(admin.getSelection());
        super.okPressed();
    }

    @Override
    protected boolean canHandleShellCloseEvent() {
        return !patternMatching.changed() || MessageDialog.openQuestion(getShell(), "Preferences",
                "The pattern matching lists have changes that are not saved. Close without saving them?");
    }

    @Override
    protected void cancelPressed() {
        if(canHandleShellCloseEvent()) {
            super.cancelPressed();
        }
    }
}
