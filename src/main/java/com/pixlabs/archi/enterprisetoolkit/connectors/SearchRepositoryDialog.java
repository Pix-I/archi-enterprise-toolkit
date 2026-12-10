package com.pixlabs.archi.enterprisetoolkit.connectors;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.pixlabs.archi.enterprisetoolkit.Features;

/**
 * "Search repository..." in the plugin's top menu: choose one of the connector's entries
 * (config/connectors/repository-connector.json, by displayName), fill in its parameters
 * (each %...% in its sourceFilter, e.g. %element.name% asked as "name") and run the query.
 * The results are listed by name (each entry's itemName, metadata.name by default); clicking
 * one shows it below. An answer without a list is shown as it is.
 * <p>
 * "Debug" (switched off by default in "Features...") sends any text after the source and
 * shows the whole answer. The window stays open for further searches.
 */
public final class SearchRepositoryDialog extends Dialog {

    private static final int SEARCH = IDialogConstants.CLIENT_ID + 1;
    /** The placeholder name of Debug's single field. */
    private static final String DEBUG_FIELD = "\u0000debug";

    private final RepositoryConnector connector;
    private final List<RepositoryConnector.Rule> entries;
    private final boolean debug;
    /** Values typed so far, by placeholder: kept when switching entries. */
    private final Map<String, String> values = new HashMap<>();
    private final Map<String, Text> fields = new LinkedHashMap<>();

    private Combo entry;
    private Composite parameters;
    private Label url;
    private Label status;
    private SashForm results;
    private Table list;
    private TableColumn nameColumn;
    private Text result;
    private List<RepositoryConnector.Item> shownItems = List.of();
    private boolean running;

    public SearchRepositoryDialog(Shell parent, RepositoryConnector connector) {
        super(parent);
        this.connector = connector;
        this.entries = connector.rules();
        this.debug = Features.isEnabled(Features.Feature.SEARCH_REPOSITORY_DEBUG);
        setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("Search repository");
    }

    @Override
    protected boolean isResizable() {
        return true;
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        GridLayoutFactory.swtDefaults().numColumns(2).applyTo(area);

        new Label(area, SWT.NONE).setText("Entry:");
        entry = new Combo(area, SWT.READ_ONLY | SWT.DROP_DOWN);
        for(RepositoryConnector.Rule rule : entries) {
            entry.add(RepositorySearch.entryLabel(rule));
        }
        if(debug) {
            entry.add(RepositorySearch.DEBUG);
        }
        GridDataFactory.fillDefaults().grab(true, false).applyTo(entry);

        parameters = new Composite(area, SWT.NONE);
        GridDataFactory.fillDefaults().span(2, 1).grab(true, false).applyTo(parameters);
        GridLayoutFactory.fillDefaults().numColumns(2).applyTo(parameters);

        new Label(area, SWT.NONE).setText("URL:");
        url = new Label(area, SWT.WRAP);
        GridDataFactory.fillDefaults().grab(true, false).hint(500, SWT.DEFAULT).applyTo(url);

        status = new Label(area, SWT.WRAP);
        GridDataFactory.fillDefaults().span(2, 1).grab(true, false).hint(500, SWT.DEFAULT).applyTo(status);

        // The results to click on top, the clicked one (or the whole answer) below
        results = new SashForm(area, SWT.VERTICAL);
        GridDataFactory.fillDefaults().span(2, 1).grab(true, true).hint(640, 420).applyTo(results);
        list = new Table(results, SWT.SINGLE | SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL);
        list.setHeaderVisible(true);
        list.setLinesVisible(true);
        nameColumn = new TableColumn(list, SWT.NONE);
        nameColumn.setWidth(600);
        list.addListener(SWT.Resize, e -> nameColumn.setWidth(Math.max(100, list.getClientArea().width)));
        list.addListener(SWT.Selection, e -> showItem());
        result = new Text(results, SWT.MULTI | SWT.READ_ONLY | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
        result.setFont(JFaceResources.getTextFont());
        result.setText("Choose an entry, fill in its parameters and press Search.");
        results.setWeights(new int[] {2, 3});
        results.setMaximizedControl(result);

        entry.addListener(SWT.Selection, e -> showParameters());
        if(entry.getItemCount() > 0) {
            entry.select(0);
            showParameters();
        }
        return area;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, SEARCH, "Search", true);
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, false);
        updateButtons();
    }

    @Override
    protected void buttonPressed(int id) {
        if(id == SEARCH) {
            search();
        }
        else if(id == IDialogConstants.CLOSE_ID) {
            close();
        }
        else {
            super.buttonPressed(id);
        }
    }

    /** The chosen entry; null for Debug or nothing. */
    private RepositoryConnector.Rule selected() {
        int index = entry.getSelectionIndex();
        return index < 0 || index >= entries.size() ? null : entries.get(index);
    }

    private boolean debugSelected() {
        return debug && entry.getSelectionIndex() == entries.size();
    }

    /** One text field per placeholder of the chosen entry. */
    private void showParameters() {
        for(Control child : parameters.getChildren()) {
            child.dispose();
        }
        fields.clear();
        RepositoryConnector.Rule rule = selected();
        if(debugSelected()) {
            new Label(parameters, SWT.NONE).setText("After " + connector.source() + ":");
            Text field = new Text(parameters, SWT.BORDER);
            field.setMessage("e.g. kind=component,metadata.name=crm");
            field.setText(values.getOrDefault(DEBUG_FIELD, ""));
            GridDataFactory.fillDefaults().grab(true, false).applyTo(field);
            field.addListener(SWT.Modify, e -> {
                values.put(DEBUG_FIELD, field.getText());
                showUrl();
            });
            field.addListener(SWT.DefaultSelection, e -> search());
            fields.put(DEBUG_FIELD, field);
            field.setFocus();
        }
        else if(rule != null) {
            List<String> names = RepositoryConnector.placeholders(rule);
            if(names.isEmpty()) {
                Label none = new Label(parameters, SWT.NONE);
                none.setText("This entry has no parameters.");
                GridDataFactory.fillDefaults().span(2, 1).applyTo(none);
            }
            for(String name : names) {
                new Label(parameters, SWT.NONE).setText(RepositorySearch.parameterLabel(name) + ":");
                Text field = new Text(parameters, SWT.BORDER);
                field.setMessage("%" + name + "%");
                field.setText(values.getOrDefault(name, ""));
                GridDataFactory.fillDefaults().grab(true, false).applyTo(field);
                field.addListener(SWT.Modify, e -> {
                    values.put(name, field.getText());
                    showUrl();
                });
                fields.put(name, field);
            }
            fields.values().stream().findFirst().ifPresent(Text::setFocus);
        }
        showUrl();
        parameters.getParent().layout(true, true);
    }

    private void showUrl() {
        RepositoryConnector.Rule rule = selected();
        url.setText(debugSelected() ? RepositorySearch.debugUrl(connector, values.get(DEBUG_FIELD))
                : rule == null ? "" : RepositorySearch.preview(connector, rule, values));
        updateButtons();
    }

    private void updateButtons() {
        if(getButton(SEARCH) != null) {
            boolean filled = debugSelected() || fields.values().stream().noneMatch(f -> f.getText().isBlank());
            getButton(SEARCH).setEnabled(!running && (selected() != null || debugSelected()) && filled);
        }
    }

    /** Shows the answer: the whole of it for Debug, else the results to click (or the single result). */
    private void show(RepositoryConnector.Rule rule, RepositoryConnector.Result answer) {
        shownItems = List.of();
        list.removeAll();
        if(rule == null) {
            status.setText(""); // Debug: the whole answer starts with the status
            result.setText(RepositorySearch.format(answer));
            results.setMaximizedControl(result);
            return;
        }
        RepositorySearch.Shown shown = RepositorySearch.shown(answer, rule);
        status.setText(shown.status());
        if(!shown.isList()) {
            result.setText(shown.text());
            results.setMaximizedControl(result);
            return;
        }
        shownItems = shown.items();
        nameColumn.setText("Name (" + rule.itemName() + ")");
        for(RepositoryConnector.Item item : shownItems) {
            new TableItem(list, SWT.NONE).setText(item.label());
        }
        results.setMaximizedControl(null);
        if(shownItems.isEmpty()) {
            result.setText("No results.");
        }
        else {
            result.setText("Click a result to see it.");
        }
    }

    /** The clicked result, below the list. */
    private void showItem() {
        int index = list.getSelectionIndex();
        if(index >= 0 && index < shownItems.size()) {
            result.setText(RepositorySearch.details(shownItems.get(index)));
            result.setTopIndex(0);
        }
    }

    /** Runs the query in the background so the window stays responsive. */
    private void search() {
        RepositoryConnector.Rule rule = selected();
        if((rule == null && !debugSelected()) || running) {
            return;
        }
        RepositoryConnector.Request request;
        try {
            request = rule == null ? connector.requestFor(RepositorySearch.debugUrl(connector, values.get(DEBUG_FIELD)))
                    : connector.requestFor(rule, values);
        }
        catch(RepositoryConnector.MissingValueException ex) {
            status.setText("");
            result.setText("Error: " + ex.getMessage());
            results.setMaximizedControl(result);
            return;
        }
        running = true;
        updateButtons();
        status.setText("");
        list.removeAll();
        results.setMaximizedControl(result);
        result.setText("Searching " + request.uri() + " ...");
        var display = getShell().getDisplay();
        Thread worker = new Thread(() -> {
            RepositoryConnector.Result answer = connector.call(request);
            display.asyncExec(() -> {
                running = false;
                if(result != null && !result.isDisposed()) {
                    show(rule, answer);
                    updateButtons();
                }
            });
        }, "Search repository");
        worker.setDaemon(true);
        worker.start();
    }
}
