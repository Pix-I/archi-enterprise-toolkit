package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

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
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeColumn;
import org.eclipse.swt.widgets.TreeItem;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.model.PatternMatcher.Suggestion;
import com.pixlabs.archi.enterprisetoolkit.model.PatternMatcher.TermScore;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.ApplicationPattern;
import com.pixlabs.archi.enterprisetoolkit.model.PatternSuggestions.Service;

/**
 * Archi Toolbox > Suggest application patterns...: for each service typed (or taken from the
 * model), the three application patterns closest in meaning, with their score (0 to 1) and the
 * terms behind it. Nothing changes the model until the architect presses Accept, which links
 * the service to the pattern (one undo step); opened on a view, it lists the view's services,
 * takes new ones typed in, and Accept also draws the pattern on the view; Dismiss hides a suggestion for as long as the
 * window is open. Refresh reads the synonym and stop-word files again and matches anew. The
 * window doesn't block Archi.
 */
final class SuggestPatternsDialog extends Dialog {

    static final String TITLE = "Suggest application patterns";
    private static final int TOP = 3;
    private static final int REFRESH_ID = IDialogConstants.CLIENT_ID + 1;
    private static final int LISTS_ID = IDialogConstants.CLIENT_ID + 2;

    /** One suggestion row: the service, the pattern and how it scored. */
    private record Row(Service service, Suggestion<ApplicationPattern> suggestion) {
    }

    private final IArchimateModel model;
    private final String initial;
    /** The view the window works on (null: services typed or taken from the model), and the services it is limited to (empty: all). */
    private final IArchimateDiagramModel view;
    private final Set<IArchimateElement> only;
    /** New services typed in on a view, until they are drawn on it. */
    private final List<Service> typed = new ArrayList<>();
    private Text newService;
    private Button drawOnView;
    private final Set<String> dismissed = new HashSet<>();
    private final Set<String> accepted = new HashSet<>();
    private Text services;
    private Tree tree;
    private Text details;
    private Label status;
    private Button accept;
    private Button dismiss;

    /** model: where Accept links services to patterns (null: Accept is off). initial: the services' lines. */
    SuggestPatternsDialog(Shell shell, IArchimateModel model, String initial) {
        this(shell, model, initial, null, Set.of());
    }

    /** On a view: its application services (only those of only, when not empty), and new ones typed in. Accept links in its model. */
    SuggestPatternsDialog(Shell shell, IArchimateDiagramModel view, Set<IArchimateElement> only) {
        this(shell, view.getArchimateModel(), "", view, only);
    }

    private SuggestPatternsDialog(Shell shell, IArchimateModel model, String initial, IArchimateDiagramModel view, Set<IArchimateElement> only) {
        super(shell);
        this.model = model;
        this.initial = initial;
        this.view = view;
        this.only = new java.util.LinkedHashSet<>(only);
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
        intro.setText("Each service is compared with the application patterns of the patterns model by meaning: words are put in lower "
                + "case, stemmed (archiving, archived and archival are one word) and joined by the synonym list, stop words left out, "
                + "then ranked with TF-IDF and cosine similarity. The score (0 to 1) is the sum of the matched terms' parts. "
                + "A pattern for another access channel than the service's (shown in square brackets) is left out. "
                + "Suggestions are only suggestions: Accept links the service to the pattern in "
                + (model == null ? "the model (open or select a model first)" : "\"" + model.getName() + "\"")
                + (view == null ? "" : " and, when \"Draw the pattern on the view\" is ticked, draws the pattern on the view \"" + view.getName()
                        + "\" (a new service is drawn on it first)") + ", Dismiss hides it.");
        GridData introData = new GridData(SWT.FILL, SWT.TOP, true, false);
        introData.widthHint = 1100;
        intro.setLayoutData(introData);

        SashForm sash = new SashForm(area, SWT.VERTICAL);
        GridData sashData = new GridData(SWT.FILL, SWT.FILL, true, true);
        sashData.widthHint = 1150;
        sashData.heightHint = 640;
        sash.setLayoutData(sashData);

        Composite top = new Composite(sash, SWT.NONE);
        if(view != null) {
            viewArea(top);
        }
        else {
            servicesArea(top);
        }

        Composite middle = new Composite(sash, SWT.NONE);
        GridLayout middleLayout = new GridLayout(1, false);
        middleLayout.marginWidth = 0;
        middle.setLayout(middleLayout);
        tree = new Tree(middle, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE | SWT.V_SCROLL | SWT.H_SCROLL);
        tree.setHeaderVisible(true);
        tree.setLinesVisible(true);
        tree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        String[] columns = {"Service / suggested pattern", "Score", "Matched terms (part of the score)"};
        int[] widths = {330, 70, 720};
        for(int i = 0; i < columns.length; i++) {
            TreeColumn column = new TreeColumn(tree, i == 1 ? SWT.RIGHT : SWT.LEFT);
            column.setText(columns[i]);
            column.setWidth(widths[i]);
        }
        tree.addListener(SWT.Selection, e -> showSelected());
        tree.addListener(SWT.DefaultSelection, e -> acceptSelected());

        Composite actions = new Composite(middle, SWT.NONE);
        actions.setLayout(new GridLayout(3, false));
        accept = button(actions, "Accept", "Links the service to the pattern in the model: an association to a grouping named after the pattern"
                + (view == null ? "" : "; with Draw the pattern on the view ticked, also draws the pattern on the view") + " (one undo step)");
        accept.addListener(SWT.Selection, e -> acceptSelected());
        dismiss = button(actions, "Dismiss", "Hides this suggestion while the window is open (the next pattern takes its place)");
        dismiss.addListener(SWT.Selection, e -> dismissSelected());
        Label hint = new Label(actions, SWT.NONE);
        hint.setText(model == null ? "   Open or select a model to accept suggestions." : "   Accept links in \"" + model.getName() + "\""
                + (view == null ? "." : " and draws on the view \"" + view.getName() + "\"."));

        details = new Text(sash, SWT.BORDER | SWT.MULTI | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL);
        sash.setWeights(22, 53, 25);

        status = new Label(area, SWT.WRAP);
        GridData statusData = new GridData(SWT.FILL, SWT.TOP, true, false);
        statusData.widthHint = 1100;
        status.setLayoutData(statusData);

        refresh();
        return area;
    }

    /** The services typed in (or taken from the model), one per line. */
    private void servicesArea(Composite top) {
        GridLayout topLayout = new GridLayout(2, false);
        topLayout.marginWidth = 0;
        top.setLayout(topLayout);
        Label servicesLabel = new Label(top, SWT.NONE);
        servicesLabel.setText("Services, one per line (name: documentation; a service of the model with that name brings its documentation):");
        servicesLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        services = new Text(top, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL);
        services.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        services.setText(initial == null ? "" : initial);
        Composite side = new Composite(top, SWT.NONE);
        side.setLayout(new GridLayout(1, true));
        side.setLayoutData(new GridData(SWT.FILL, SWT.TOP, false, false));
        Button modelServices = button(side, "Model's services", "The application services of " + (model == null ? "the model" : "\"" + model.getName() + "\""));
        modelServices.setEnabled(model != null);
        modelServices.addListener(SWT.Selection, e -> {
            services.setText(String.join("\n", PatternSuggestions.services(model).stream().map(PatternSuggestions::line).toList()));
            refresh();
        });
        Button sample = button(side, "Sample services", "The ten services of the sample model (samples/application-services.archimate)");
        sample.addListener(SWT.Selection, e -> {
            try {
                services.setText(PatternSuggestions.sampleLines());
                refresh();
            }
            catch(Exception ex) {
                MessageDialog.openError(getShell(), TITLE, ex.getMessage());
            }
        });
    }

    /** On a view: what it holds, and a line to type a new service in. */
    private void viewArea(Composite top) {
        GridLayout layout = new GridLayout(3, false);
        layout.marginWidth = 0;
        top.setLayout(layout);
        Label label = new Label(top, SWT.WRAP);
        label.setText("The application services " + (only.isEmpty() ? "drawn on" : "selected on") + " the view \"" + view.getName()
                + "\" are listed below with their suggestions. To find a pattern for a service the view doesn't have yet, type it here "
                + "(name: documentation, the documentation optional) and press Add: accepting one of its suggestions creates the service "
                + "(or takes the model's one of that name) and draws it on the view.");
        GridData labelData = new GridData(SWT.FILL, SWT.TOP, true, false, 3, 1);
        labelData.widthHint = 1100;
        label.setLayoutData(labelData);
        new Label(top, SWT.NONE).setText("New service:");
        newService = new Text(top, SWT.BORDER | SWT.SINGLE);
        newService.setMessage("e.g. Document archiving: keeps signed contracts for ten years");
        newService.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        newService.addListener(SWT.DefaultSelection, e -> addTyped());
        Button add = new Button(top, SWT.PUSH);
        add.setText("Add");
        add.setToolTipText("Adds the service to the list, with its suggestions");
        add.addListener(SWT.Selection, e -> addTyped());
        drawOnView = new Button(top, SWT.CHECK);
        drawOnView.setText("Draw the pattern on the view when accepting (its elements below the service, linked to it; "
                + "a service connected to it gets its applications linked to the pattern's)");
        drawOnView.setSelection(true);
        drawOnView.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1));
    }

    /** Adds the typed service to the list (a service of the model with that name brings its element and documentation). */
    private void addTyped() {
        String line = newService.getText().strip();
        if(line.isEmpty()) {
            return;
        }
        for(Service service : PatternSuggestions.parse(line, model)) {
            typed.removeIf(t -> TemplateViews.normalize(t.name()).equals(TemplateViews.normalize(service.name())));
            typed.add(service);
        }
        newService.setText("");
        refresh();
    }

    /** The services of the view (those of only, when not empty), then the typed ones not drawn on it yet. */
    private List<Service> viewServices() {
        List<Service> result = new ArrayList<>();
        Set<IArchimateElement> seen = new HashSet<>();
        for(var it = view.eAllContents(); it.hasNext();) {
            if(it.next() instanceof IDiagramModelArchimateObject figure && figure.getArchimateElement() instanceof IArchimateElement element
                    && element.eClass() == IArchimatePackage.Literals.APPLICATION_SERVICE && (only.isEmpty() || only.contains(element)) && seen.add(element)) {
                result.add(new Service(element.getName(), element.getDocumentation() == null ? "" : element.getDocumentation().strip(), element));
            }
        }
        typed.removeIf(t -> t.element() != null && seen.contains(t.element()));
        result.addAll(typed);
        return result;
    }

    private static Button button(Composite parent, String text, String tip) {
        Button button = new Button(parent, SWT.PUSH);
        button.setText(text);
        button.setToolTipText(tip);
        button.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        return button;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, LISTS_ID, "Edit lists...", false).setToolTipText("Preferences > Pattern matching: edit the synonym and stop-word lists");
        createButton(parent, REFRESH_ID, "Refresh", false).setToolTipText("Reads the synonym and stop-word files again and matches the services anew");
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, true);
    }

    @Override
    protected void buttonPressed(int id) {
        if(id == REFRESH_ID) {
            refresh();
        }
        else if(id == LISTS_ID) {
            if(new com.pixlabs.archi.enterprisetoolkit.PreferencesDialog(getShell(), com.pixlabs.archi.enterprisetoolkit.PreferencesDialog.PATTERN_MATCHING)
                    .open() == org.eclipse.jface.window.Window.OK) {
                refresh();
            }
        }
        else if(id == IDialogConstants.CLOSE_ID) {
            close();
        }
        else {
            super.buttonPressed(id);
        }
    }

    private static String key(Service service, ApplicationPattern pattern) {
        return TemplateViews.normalize(service.name()) + "\n" + pattern.name();
    }

    /** Reads the lists again, matches every service and fills the tree. */
    private void refresh() {
        tree.removeAll();
        details.setText("");
        PatternSuggestions.Settings settings;
        try {
            settings = PatternSuggestions.load();
        }
        catch(Exception ex) {
            ILog.of(SuggestPatternsDialog.class).error("Could not read the application patterns", ex);
            status.setText("Could not read the application patterns or the lists: " + ex.getMessage());
            updateButtons();
            return;
        }
        long start = System.nanoTime();
        List<Service> list = view != null ? viewServices() : PatternSuggestions.parse(services.getText(), model);
        int rows = 0;
        for(Service service : list) {
            // dismissed suggestions make room for the next ones
            PatternMatcher.Result<ApplicationPattern> result = settings.suggest(service.text(), service.element(), settings.patterns().size());
            int otherChannel = settings.matcher().suggest(service.text(), settings.patterns().size()).suggestions().size() - result.suggestions().size();
            String channel = PatternSuggestions.channelOf(service.element());
            List<Suggestion<ApplicationPattern>> kept = new ArrayList<>();
            for(Suggestion<ApplicationPattern> suggestion : result.suggestions()) {
                if(kept.size() < TOP && !dismissed.contains(key(service, suggestion.document()))) {
                    kept.add(suggestion);
                }
            }
            TreeItem item = new TreeItem(tree, SWT.NONE);
            item.setText(0, service.name() + (view != null ? (typed.contains(service) ? (service.element() == null ? "  (new)" : "  (in the model, not on the view)") : "")
                    : service.element() == null ? "" : "  (in the model)") + (channel.isEmpty() ? "" : "  [" + channel + "]"));
            List<String> remarks = new ArrayList<>();
            if(kept.isEmpty()) {
                remarks.add(otherChannel > 0 ? "No application pattern for its access channel shares a term with it."
                        : "No application pattern shares a term with it.");
            }
            else if(!result.unknownWords().isEmpty()) {
                remarks.add("Words no pattern has: " + String.join(", ", new java.util.LinkedHashSet<>(result.unknownWords())) + ".");
            }
            if(otherChannel > 0) {
                remarks.add(otherChannel + (otherChannel == 1 ? " pattern" : " patterns") + " left out: for another access channel.");
            }
            item.setText(2, String.join(" ", remarks));
            item.setData(service);
            for(Suggestion<ApplicationPattern> suggestion : kept) {
                TreeItem child = new TreeItem(item, SWT.NONE);
                boolean done = accepted.contains(key(service, suggestion.document()));
                String patternChannel = settings.channel(suggestion.document());
                child.setText(0, suggestion.document().name() + (patternChannel.isEmpty() ? "" : "  [" + patternChannel + "]") + (done ? "  (accepted)" : ""));
                child.setText(1, String.format(Locale.ROOT, "%.2f", suggestion.score()));
                child.setText(2, String.join("; ", suggestion.terms().stream()
                        .map(t -> t.explain() + String.format(Locale.ROOT, " %.2f", t.contribution())).toList()));
                child.setData(new Row(service, suggestion));
                rows++;
            }
            item.setExpanded(true);
        }
        long ms = (System.nanoTime() - start) / 1_000_000;
        List<String> warnings = settings.matcher().analyzer().warnings();
        status.setText(list.size() + " service" + (list.size() == 1 ? "" : "s") + ", " + settings.patterns().size() + " application pattern"
                + (settings.patterns().size() == 1 ? "" : "s") + ", " + rows + " suggestion" + (rows == 1 ? "" : "s") + " in " + ms + " ms. "
                + "Synonyms (" + settings.matcher().analyzer().groups() + " groups): " + settings.synonyms().where() + ". Stop words ("
                + settings.matcher().analyzer().stopWords() + "): " + settings.stopWords().where() + "."
                + (settings.patterns().isEmpty() ? " The patterns model has no application pattern: a view or grouping with the property "
                        + "template = application-pattern is one (Create new template view > Application pattern...)." : "")
                + (warnings.isEmpty() ? "" : " " + String.join(" ", warnings)));
        status.getParent().layout(true);
        updateButtons();
    }

    private Row selected() {
        TreeItem[] items = tree.getSelection();
        return items.length == 1 && items[0].getData() instanceof Row row ? row : null;
    }

    private void updateButtons() {
        Row row = selected();
        accept.setEnabled(row != null && model != null && !accepted.contains(key(row.service(), row.suggestion().document())));
        dismiss.setEnabled(row != null);
    }

    /** The selected suggestion, term by term, and the pattern's documentation. */
    private void showSelected() {
        updateButtons();
        Row row = selected();
        if(row == null) {
            TreeItem[] items = tree.getSelection();
            details.setText(items.length == 1 && items[0].getData() instanceof Service service
                    ? service.name() + "\n\n" + (service.documentation().isEmpty() ? "(no documentation)" : service.documentation()) : "");
            return;
        }
        Suggestion<ApplicationPattern> suggestion = row.suggestion();
        StringBuilder text = new StringBuilder();
        text.append(row.service().name()).append(" -> ").append(suggestion.document().name())
                .append(String.format(Locale.ROOT, ": score %.2f, the sum of:%n", suggestion.score()));
        for(TermScore term : suggestion.terms()) {
            text.append(String.format(Locale.ROOT, "  %.3f  %s", term.contribution(), term.label()));
            text.append("   service: ").append(String.join(", ", term.textWords()));
            text.append("   pattern: ").append(String.join(", ", term.documentWords()));
            if(term.synonym()) {
                text.append("   (synonym group \"").append(term.label()).append("\")");
            }
            text.append(System.lineSeparator());
        }
        text.append(System.lineSeparator()).append("The pattern: ").append(suggestion.document().documentation().isEmpty()
                ? "(no documentation)" : suggestion.document().documentation());
        details.setText(text.toString());
    }

    private void dismissSelected() {
        Row row = selected();
        if(row != null) {
            dismissed.add(key(row.service(), row.suggestion().document()));
            refresh();
        }
    }

    private void acceptSelected() {
        Row row = selected();
        if(row == null || model == null) {
            return;
        }
        boolean onView = view != null && drawOnView.getSelection();
        PatternSuggestions.Accepted done;
        try {
            done = onView ? PatternSuggestions.acceptOnView(view, row.service(), row.suggestion().document())
                    : PatternSuggestions.accept(model, row.service(), row.suggestion().document());
        }
        catch(Exception ex) {
            ILog.of(SuggestPatternsDialog.class).error("Could not apply the application pattern", ex);
            MessageDialog.openError(getShell(), TITLE, "Could not apply \"" + row.suggestion().document().name() + "\": " + ex.getMessage());
            return;
        }
        if(!done.edits().isEmpty()) {
            EditsCommand command = new EditsCommand("Accept application pattern", done.edits());
            if(model.getAdapter(CommandStack.class) instanceof CommandStack stack) {
                stack.execute(command);
            }
            else {
                command.execute();
            }
        }
        accepted.add(key(row.service(), row.suggestion().document()));
        if(onView && typed.contains(row.service())) {
            // now drawn on the view: listed with the view's services
            typed.remove(row.service());
            if(!only.isEmpty()) {
                only.add(done.service());
            }
        }
        refresh();
        status.setText(done.summary() + (done.edits().isEmpty() ? "" : " Edit > Undo removes it.") + "  " + status.getText());
    }
}
