package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.eclipse.core.runtime.ILog;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeColumn;
import org.eclipse.swt.widgets.TreeItem;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.PreferencesDialog;
import com.pixlabs.archi.enterprisetoolkit.model.PatternMatcher.Suggestion;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.ApplicationPattern;
import com.pixlabs.archi.enterprisetoolkit.model.ProposeServices.Choice;
import com.pixlabs.archi.enterprisetoolkit.model.ProposeServices.Proposal;
import com.pixlabs.archi.enterprisetoolkit.model.ProposeServices.Step;

/**
 * Propose services...: the steps of a business process, typed or taken from the selection, and
 * under each the services (application patterns) whose name and documentation match its name.
 * The best one is ticked, unless the step has a service already; the architect ticks what to
 * keep. Nothing changes the model until Apply, one undo step. The window doesn't block Archi.
 */
final class ProposeServicesDialog extends Dialog {

    static final String TITLE = "Propose services";
    private static final int REFRESH_ID = IDialogConstants.CLIENT_ID + 1;
    private static final int LISTS_ID = IDialogConstants.CLIENT_ID + 2;
    private static final int APPLY_ID = IDialogConstants.CLIENT_ID + 3;
    /** How long after the last key the steps are matched again, in ms. */
    private static final int DELAY = 400;

    private final IArchimateModel model;
    /** The view Apply draws on, or null. */
    private final IArchimateDiagramModel view;
    private final ProposeServices.Start start;
    /** The ticks the architect changed, by step (and pattern): kept when the steps are matched again. */
    private final Map<String, Boolean> ticks = new HashMap<>();
    private PatternSuggestions.Settings settings;
    private Text process;
    private Text steps;
    private Spinner minScore;
    private Button inOrder;
    private Button drawOnView;
    private Tree tree;
    private Text details;
    private Label status;
    private final Runnable later = () -> {
        if(!tree.isDisposed()) {
            propose();
        }
    };

    /** model: what Apply changes (null: Apply is off). view: where it draws, or null. start: the steps it opens with. */
    ProposeServicesDialog(Shell shell, IArchimateModel model, IArchimateDiagramModel view, ProposeServices.Start start) {
        super(shell);
        this.model = model;
        this.view = view;
        this.start = start;
        setShellStyle(SWT.DIALOG_TRIM | SWT.RESIZE | SWT.MAX | SWT.MODELESS);
        setBlockOnOpen(false);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(view == null ? TITLE : TITLE + " - " + view.getName());
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));
        Label intro = new Label(area, SWT.WRAP);
        intro.setText("Type the steps of a business process. Each step's name is compared by meaning with the application patterns, "
                + "and the closest ones are proposed as application services. Tick the ones to keep and press Apply: the steps are added to "
                + (model == null ? "the model (open or select a model first)" : "\"" + model.getName() + "\"")
                + ", each with its services serving it. What the model already has is reused.");
        GridData introData = new GridData(SWT.FILL, SWT.TOP, true, false);
        introData.widthHint = 900;
        intro.setLayoutData(introData);

        SashForm sash = new SashForm(area, SWT.VERTICAL);
        GridData sashData = new GridData(SWT.FILL, SWT.FILL, true, true);
        sashData.widthHint = 950;
        sashData.heightHint = 600;
        sash.setLayoutData(sashData);
        stepsArea(new Composite(sash, SWT.NONE));

        tree = new Tree(sash, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE | SWT.CHECK | SWT.V_SCROLL | SWT.H_SCROLL);
        tree.setHeaderVisible(true);
        tree.setLinesVisible(true);
        String[] columns = {"Step / proposed service", "Score", "Why"};
        int[] widths = {360, 70, 480};
        for(int i = 0; i < columns.length; i++) {
            TreeColumn column = new TreeColumn(tree, i == 1 ? SWT.RIGHT : SWT.LEFT);
            column.setText(columns[i]);
            column.setWidth(widths[i]);
        }
        tree.addListener(SWT.Selection, e -> {
            if(e.detail == SWT.CHECK) {
                ticked((TreeItem)e.item);
            }
            showSelected();
        });

        details = new Text(sash, SWT.BORDER | SWT.MULTI | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL);
        sash.setWeights(35, 48, 17);

        status = new Label(area, SWT.WRAP);
        GridData statusData = new GridData(SWT.FILL, SWT.TOP, true, false);
        statusData.widthHint = 900;
        status.setLayoutData(statusData);
        return area;
    }

    private void stepsArea(Composite top) {
        GridLayout layout = new GridLayout(4, false);
        layout.marginWidth = 0;
        top.setLayout(layout);
        new Label(top, SWT.NONE).setText("Business process:");
        process = new Text(top, SWT.BORDER | SWT.SINGLE);
        process.setMessage("Optional: the process made of these steps, e.g. Claim handling");
        process.setText(start.process() == null || start.process().getName() == null ? "" : start.process().getName());
        process.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        process.addListener(SWT.Modify, e -> proposeLater());
        new Label(top, SWT.NONE).setText("Minimum score:");
        minScore = new Spinner(top, SWT.BORDER);
        minScore.setValues((int)Math.round(ApplicationPatternApply.MIN_SCORE * 100), 1, 100, 2, 5, 10);
        minScore.setToolTipText("From 0.01 to 1: a service scoring less is not proposed");
        minScore.addListener(SWT.Modify, e -> proposeLater());
        Label label = new Label(top, SWT.NONE);
        label.setText("Steps, in order, one per line (name: documentation; the documentation is optional):");
        label.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 4, 1));
        steps = new Text(top, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL);
        steps.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 4, 1));
        steps.setText(String.join("\n", start.steps().stream().filter(s -> s.getName() != null && !s.getName().isBlank())
                .map(ProposeServices::line).toList()));
        steps.addListener(SWT.Modify, e -> proposeLater());
        inOrder = new Button(top, SWT.CHECK);
        inOrder.setText("Link the new steps in order (each step triggers the next; steps that were both in the model are left as they are)");
        inOrder.setSelection(true);
        inOrder.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 4, 1));
        if(view != null) {
            drawOnView = new Button(top, SWT.CHECK);
            drawOnView.setText("Draw on the view \"" + view.getName().replace("&", "&&") + "\" the steps and services it doesn't show yet");
            drawOnView.setSelection(true);
            drawOnView.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 4, 1));
        }
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, LISTS_ID, "Edit lists...", false).setToolTipText("Preferences > Pattern matching: edit the synonym and stop-word lists");
        createButton(parent, REFRESH_ID, "Refresh", false).setToolTipText("Reads the synonym and stop-word files again and matches the steps anew");
        // not the default button: Enter in the process name must not change the model
        createButton(parent, APPLY_ID, "Apply", false).setToolTipText("Adds the ticked steps and services (one undo step)");
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, false);
        refresh();
    }

    @Override
    protected void buttonPressed(int id) {
        if(id == REFRESH_ID) {
            refresh();
        }
        else if(id == LISTS_ID) {
            if(new PreferencesDialog(getShell(), PreferencesDialog.PATTERN_MATCHING).open() == org.eclipse.jface.window.Window.OK) {
                refresh();
            }
        }
        else if(id == APPLY_ID) {
            apply();
        }
        else if(id == IDialogConstants.CLOSE_ID) {
            close();
        }
        else {
            super.buttonPressed(id);
        }
    }

    /** Reads the lists and patterns, then matches. */
    private void refresh() {
        try {
            settings = PatternSuggestions.load();
        }
        catch(Exception ex) {
            ILog.of(ProposeServicesDialog.class).error("Could not read the application patterns", ex);
            settings = null;
            tree.removeAll();
            say("Could not read the application patterns or the lists: " + ex.getMessage());
            updateApply();
            return;
        }
        propose();
    }

    /** Matches again once the typing stops; until then there is nothing reviewed to apply. */
    private void proposeLater() {
        if(tree != null && settings != null) {
            getButton(APPLY_ID).setEnabled(false);
            tree.getDisplay().timerExec(DELAY, later);
        }
    }

    private static String key(Step step, ApplicationPattern pattern) {
        return pattern == null ? step.key() : step.key() + "\n" + pattern.name();
    }

    /** Fills the tree: each step with its proposed services. */
    private void propose() {
        tree.removeAll();
        details.setText("");
        IArchimateElement parent = ProposeServices.process(model, process.getText(), start.process());
        List<Step> list = ProposeServices.parse(steps.getText(), model, parent, start.steps());
        int without = 0;
        for(Step step : list) {
            Proposal proposal = ProposeServices.propose(step, settings, minScore.getSelection() / 100.0);
            List<String> serving = ProposeServices.serving(step.element()).stream().map(IArchimateElement::getName).toList();
            TreeItem item = new TreeItem(tree, SWT.NONE);
            item.setText(0, step.name() + (step.element() == null ? "  (new)" : "  (in the model)"));
            List<String> why = new ArrayList<>();
            if(!serving.isEmpty()) {
                why.add("Already served by " + String.join(", ", serving) + ".");
            }
            if(proposal.services().isEmpty()) {
                without++;
                why.add("No good match" + (proposal.closest() == null ? ": no application pattern shares a term with it."
                        : String.format(Locale.ROOT, " (the closest, %s, scores %.2f).", proposal.closest().document().name(), proposal.closest().score())));
            }
            item.setText(2, String.join(" ", why));
            item.setData(proposal);
            item.setChecked(ticks.getOrDefault(key(step, null), true));
            for(Suggestion<ApplicationPattern> suggestion : proposal.services()) {
                ApplicationPattern pattern = suggestion.document();
                boolean already = ProposeServices.servedBy(step.element(), pattern) != null;
                TreeItem child = new TreeItem(item, SWT.NONE);
                child.setText(0, pattern.name() + (already ? "  (already serves it)" : ""));
                child.setText(1, String.format(Locale.ROOT, "%.2f", suggestion.score()));
                child.setText(2, String.join("; ", suggestion.terms().stream()
                        .map(t -> t.explain() + String.format(Locale.ROOT, " %.2f", t.contribution())).toList()));
                child.setData(suggestion);
                child.setChecked(item.getChecked() && wanted(proposal, suggestion));
            }
            item.setExpanded(true);
        }
        List<String> warnings = settings.matcher().analyzer().warnings();
        say(settings.patterns().isEmpty() ? "The patterns model has no application pattern: a view or grouping with the property template = "
                + "application-pattern is one (Create new template view > Application pattern...)."
                : list.size() + " step" + (list.size() == 1 ? "" : "s") + ", " + without + " without a good match, among " + settings.patterns().size()
                        + " application pattern" + (settings.patterns().size() == 1 ? "" : "s") + "."
                        + (warnings.isEmpty() ? "" : " " + String.join(" ", warnings)));
        updateApply();
    }

    /** Whether a service is ticked: as the architect left it, else when it serves the step already, or is the best one of a step without services. */
    private boolean wanted(Proposal proposal, Suggestion<ApplicationPattern> suggestion) {
        Step step = proposal.step();
        return ticks.getOrDefault(key(step, suggestion.document()), ProposeServices.servedBy(step.element(), suggestion.document()) != null
                || suggestion == proposal.services().get(0) && ProposeServices.serving(step.element()).isEmpty());
    }

    /** A step unticked leaves its services out (ticked again, they come back); a service ticked brings its step. */
    private void ticked(TreeItem item) {
        boolean on = item.getChecked();
        if(item.getData() instanceof Proposal proposal) {
            ticks.put(key(proposal.step(), null), on);
            for(TreeItem child : item.getItems()) {
                child.setChecked(on && wanted(proposal, suggestion(child)));
            }
        }
        else if(item.getParentItem().getData() instanceof Proposal proposal) {
            ticks.put(key(proposal.step(), suggestion(item).document()), on);
            if(on) {
                item.getParentItem().setChecked(true);
                ticks.put(key(proposal.step(), null), true);
            }
        }
        updateApply();
    }

    @SuppressWarnings("unchecked")
    private static Suggestion<ApplicationPattern> suggestion(TreeItem child) {
        return (Suggestion<ApplicationPattern>)child.getData();
    }

    private List<Choice> choices() {
        List<Choice> result = new ArrayList<>();
        for(TreeItem item : tree.getItems()) {
            if(item.getChecked()) {
                List<ApplicationPattern> patterns = new ArrayList<>();
                for(TreeItem child : item.getItems()) {
                    if(child.getChecked()) {
                        patterns.add(suggestion(child).document());
                    }
                }
                result.add(new Choice(((Proposal)item.getData()).step(), patterns));
            }
        }
        return result;
    }

    private void updateApply() {
        getButton(APPLY_ID).setEnabled(model != null && settings != null && !choices().isEmpty());
    }

    /** The selected service's documentation, or the step's. */
    private void showSelected() {
        TreeItem[] items = tree.getSelection();
        if(items.length != 1) {
            details.setText("");
        }
        else if(items[0].getData() instanceof Proposal proposal) {
            Step step = proposal.step();
            String documentation = !step.documentation().isEmpty() || step.element() == null || step.element().getDocumentation() == null
                    ? step.documentation() : step.element().getDocumentation().strip();
            details.setText(step.name() + "\n\n" + (documentation.isEmpty() ? "(no documentation)" : documentation)
                    + "\n\nServices already serving it: " + (ProposeServices.serving(step.element()).isEmpty() ? "none"
                            : String.join(", ", new LinkedHashSet<>(ProposeServices.serving(step.element()).stream().map(IArchimateElement::getName).toList()))));
        }
        else {
            ApplicationPattern pattern = suggestion(items[0]).document();
            details.setText(pattern.name() + "\n\n" + (pattern.documentation().isEmpty() ? "(no documentation)" : pattern.documentation()));
        }
    }

    private void apply() {
        boolean onView = view != null && drawOnView.getSelection();
        if(onView && view.eContainer() == null) {
            MessageDialog.openError(getShell(), TITLE, "The view \"" + view.getName() + "\" is no longer in the model. Untick drawing on it, or open the window again.");
            return;
        }
        ProposeServices.Applied done;
        try {
            done = ProposeServices.apply(model, onView ? view : null, process.getText(), start.process(), choices(), inOrder.getSelection());
        }
        catch(RuntimeException ex) {
            ILog.of(ProposeServicesDialog.class).error("Could not add the steps and services", ex);
            MessageDialog.openError(getShell(), TITLE, "Could not add the steps and services: " + ex.getMessage());
            return;
        }
        if(!done.edits().isEmpty()) {
            EditsCommand command = new EditsCommand(TITLE, done.edits());
            if(model.getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
        }
        propose();
        say(done.summary() + (done.edits().isEmpty() ? "" : " Edit > Undo removes it all."));
    }

    private void say(String text) {
        status.setText(text.replace("&", "&&"));
        status.getParent().layout(true);
    }
}
