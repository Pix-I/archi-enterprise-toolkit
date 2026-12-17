package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateModel;
import com.pixlabs.archi.enterprisetoolkit.connectors.ApplicationLookup;
import com.pixlabs.archi.enterprisetoolkit.connectors.ApplicationLookupDialog;
import com.pixlabs.archi.enterprisetoolkit.model.FindMyApplication.Application;
import com.pixlabs.archi.enterprisetoolkit.model.PatternMatcher.Suggestion;
import com.pixlabs.archi.enterprisetoolkit.model.PatternMatcher.TermScore;

/**
 * Find my application: type what an application should do, and the applications of the CSV
 * closest to it in meaning (names and descriptions) are listed as it is typed, best first, with a
 * score from 0 to 1 and the matched terms (as Suggest application patterns). The selected one
 * shows its id, category, status, descriptions, other columns and how it was matched. Look up in Backstage shows what Backstage says
 * about it ({@link ApplicationLookupDialog}); Linked patterns... lists the patterns linked to
 * it. Nothing is changed in the model here.
 */
final class FindApplicationDialog extends Dialog {

    static final String TITLE = "Find my application";
    private static final int BACKSTAGE = IDialogConstants.CLIENT_ID + 1;
    private static final int LINKED = IDialogConstants.CLIENT_ID + 2;
    private static final int REFRESH = IDialogConstants.CLIENT_ID + 3;

    private FindMyApplication.Settings settings;
    private final IArchimateDiagramModel view;
    private final IArchimateModel model;
    private Text query;
    private Table table;
    private Text details;
    private Label status;
    private final List<Suggestion<Application>> shown = new ArrayList<>();
    private List<String> unknown = List.of();

    FindApplicationDialog(Shell shell, FindMyApplication.Settings settings, IArchimateDiagramModel view, IArchimateModel model) {
        super(shell);
        this.settings = settings;
        this.view = view;
        this.model = model;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));
        new Label(area, SWT.WRAP).setText("What should the application do? (e.g. \"keep customer contracts and sign them online\")");
        query = new Text(area, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
        GridData queryData = new GridData(SWT.FILL, SWT.TOP, true, false);
        queryData.heightHint = 48;
        query.setLayoutData(queryData);
        query.addModifyListener(e -> search());
        SashForm sash = new SashForm(area, SWT.HORIZONTAL);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 1000;
        data.heightHint = 400;
        sash.setLayoutData(data);
        table = new Table(sash, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        String[] columns = {"Application", "Short name", "Category", "Status", "Score", "Matched terms", "In the model"};
        int[] widths = {180, 90, 100, 80, 55, 220, 80};
        for(int i = 0; i < columns.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(columns[i]);
            column.setWidth(widths[i]);
        }
        details = new Text(sash, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL | SWT.READ_ONLY);
        sash.setWeights(new int[] {60, 40});
        table.addListener(SWT.Selection, e -> update());
        table.addListener(SWT.DefaultSelection, e -> lookUp());
        status = new Label(area, SWT.WRAP);
        GridData statusData = new GridData(SWT.FILL, SWT.TOP, true, false);
        statusData.widthHint = 900;
        status.setLayoutData(statusData);
        search();
        return area;
    }

    /** Ranks the applications against what is typed (all of them, by name, when nothing is). */
    private void search() {
        long start = System.nanoTime();
        String text = query.getText().strip();
        shown.clear();
        unknown = List.of();
        if(text.isEmpty()) {
            for(Application application : settings.applications()) {
                shown.add(new Suggestion<>(application, 0, List.of()));
            }
            shown.sort((a, b) -> a.document().name().compareToIgnoreCase(b.document().name()));
        }
        else {
            PatternMatcher.Result<Application> result = FindMyApplication.find(settings, text);
            shown.addAll(result.suggestions());
            unknown = result.unknownWords();
        }
        table.removeAll();
        for(Suggestion<Application> suggestion : shown) {
            TableItem item = new TableItem(table, SWT.NONE);
            Application application = suggestion.document();
            item.setText(new String[] {application.name(), application.shortName(), application.category(), application.status(),
                    text.isEmpty() ? "" : String.format(java.util.Locale.ROOT, "%.2f", suggestion.score()),
                    String.join(", ", suggestion.terms().stream().map(TermScore::explain).toList()),
                    FindMyApplication.inModel(model, application) != null ? "yes" : ""});
        }
        if(table.getItemCount() > 0) {
            table.select(0);
        }
        long ms = (System.nanoTime() - start) / 1_000_000;
        status.setText(text.isEmpty()
                ? settings.applications().size() + " applications (from " + settings.file() + ", " + FindMyApplication.where()
                        + "). Type what the application should do to rank them."
                : shown.size() + " of " + settings.applications().size() + " applications match, in " + ms + " ms."
                        + (unknown.isEmpty() ? "" : " No application has: " + String.join(", ", unknown) + ".")
                        + " Lists: " + settings.synonyms().where() + "; " + settings.stopWords().where() + ".");
        update();
    }

    private Suggestion<Application> selected() {
        int index = table == null ? -1 : table.getSelectionIndex();
        return index < 0 || index >= shown.size() ? null : shown.get(index);
    }

    private void update() {
        Suggestion<Application> suggestion = selected();
        if(details != null) {
            details.setText(suggestion == null ? "" : describe(suggestion));
        }
        for(int id : new int[] {BACKSTAGE, LINKED}) {
            if(getButton(id) != null) {
                getButton(id).setEnabled(suggestion != null);
            }
        }
    }

    private String describe(Suggestion<Application> suggestion) {
        Application application = suggestion.document();
        StringBuilder text = new StringBuilder(application.name());
        if(!application.shortName().isBlank()) {
            text.append(" (").append(application.shortName()).append(")");
        }
        text.append("\n");
        line(text, "Id", application.id());
        line(text, "Category", application.category());
        line(text, "Status", application.status());
        text.append("\n\n").append(application.shortDescription().isBlank() ? "(no short description)" : application.shortDescription());
        if(!application.fullDescription().isBlank()) {
            text.append("\n\n").append(application.fullDescription());
        }
        text.append("\n");
        if(application.backstage() != null) {
            text.append("\nBackstage: ").append(application.backstage());
        }
        for(Map.Entry<String, String> field : application.fields().entrySet()) {
            if(!field.getValue().isBlank()) {
                text.append('\n').append(field.getKey()).append(": ").append(field.getValue());
            }
        }
        IArchimateElement element = FindMyApplication.inModel(model, application);
        text.append("\n\n").append(element != null ? "In the model: " + element.getName() + " (application component)" : "Not in the model.");
        if(!suggestion.terms().isEmpty()) {
            text.append(String.format(java.util.Locale.ROOT, "\n\nScore %.2f, from:", suggestion.score()));
            for(TermScore term : suggestion.terms()) {
                text.append(String.format(java.util.Locale.ROOT, "\n  %s  %.2f", term.explain(), term.contribution()));
            }
        }
        return text.toString();
    }

    private static void line(StringBuilder text, String label, String value) {
        if(value != null && !value.isBlank()) {
            text.append('\n').append(label).append(": ").append(value);
        }
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, REFRESH, "Refresh", false);
        createButton(parent, LINKED, "Linked patterns...", false);
        createButton(parent, BACKSTAGE, "Look up in Backstage", false);
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, true);
        update();
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == BACKSTAGE) {
            lookUp();
        }
        else if(buttonId == LINKED) {
            Suggestion<Application> suggestion = selected();
            if(suggestion != null) {
                Application application = suggestion.document();
                LinkedPatternsDialog.open(getShell(), application.name(), FindMyApplication.inModel(model, application), view);
            }
        }
        else if(buttonId == REFRESH) {
            try {
                settings = FindMyApplication.load();
                search();
            }
            catch(Exception ex) {
                ILog.of(FindApplicationDialog.class).error("Could not read the applications", ex);
                MessageDialog.openError(getShell(), TITLE, "Could not read the applications or the lists:\n" + ex.getMessage());
            }
        }
        else if(buttonId == IDialogConstants.CLOSE_ID) {
            close();
        }
        else {
            super.buttonPressed(buttonId);
        }
    }

    /** Look up in Backstage: what Backstage says about the selected application. */
    private void lookUp() {
        Suggestion<Application> suggestion = selected();
        if(suggestion != null) {
            Application application = suggestion.document();
            ApplicationLookupDialog.show(getShell(), new ApplicationLookup.Target(application.name(), application.shortName(), application.id(),
                    application.backstage()), view);
        }
    }
}
