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
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/**
 * "Search repository..." in the plugin's top menu: choose one of the connector's entries
 * (config/connectors/repository-connector.json), fill in its parameters (each %...% in
 * its sourceFilter, e.g. %element.name% asked as "name"), run the query and see what
 * the repository returned. The window stays open for further searches.
 */
public final class SearchRepositoryDialog extends Dialog {

    private static final int SEARCH = IDialogConstants.CLIENT_ID + 1;

    private final RepositoryConnector connector;
    private final List<RepositoryConnector.Rule> entries;
    /** Values typed so far, by placeholder: kept when switching entries. */
    private final Map<String, String> values = new HashMap<>();
    private final Map<String, Text> fields = new LinkedHashMap<>();

    private Combo entry;
    private Composite parameters;
    private Label url;
    private Text result;
    private boolean running;

    public SearchRepositoryDialog(Shell parent, RepositoryConnector connector) {
        super(parent);
        this.connector = connector;
        this.entries = connector.rules();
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
        GridDataFactory.fillDefaults().grab(true, false).applyTo(entry);

        parameters = new Composite(area, SWT.NONE);
        GridDataFactory.fillDefaults().span(2, 1).grab(true, false).applyTo(parameters);
        GridLayoutFactory.fillDefaults().numColumns(2).applyTo(parameters);

        new Label(area, SWT.NONE).setText("URL:");
        url = new Label(area, SWT.WRAP);
        GridDataFactory.fillDefaults().grab(true, false).hint(500, SWT.DEFAULT).applyTo(url);

        result = new Text(area, SWT.MULTI | SWT.READ_ONLY | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
        result.setFont(JFaceResources.getTextFont());
        result.setText("Choose an entry, fill in its parameters and press Search.");
        GridDataFactory.fillDefaults().span(2, 1).grab(true, true).hint(640, 360).applyTo(result);

        entry.addListener(SWT.Selection, e -> showParameters());
        if(!entries.isEmpty()) {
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

    private RepositoryConnector.Rule selected() {
        int index = entry.getSelectionIndex();
        return index < 0 ? null : entries.get(index);
    }

    /** One text field per placeholder of the chosen entry. */
    private void showParameters() {
        for(Control child : parameters.getChildren()) {
            child.dispose();
        }
        fields.clear();
        RepositoryConnector.Rule rule = selected();
        if(rule != null) {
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
        url.setText(rule == null ? "" : RepositorySearch.preview(connector, rule, values));
        updateButtons();
    }

    private void updateButtons() {
        if(getButton(SEARCH) != null) {
            boolean filled = fields.values().stream().noneMatch(f -> f.getText().isBlank());
            getButton(SEARCH).setEnabled(!running && selected() != null && filled);
        }
    }

    /** The answer as text; when it holds several items, asks which one to show (cancel shows them all). */
    private String text(RepositoryConnector.Rule rule, RepositoryConnector.Result answer) {
        RepositoryConnector.Items items = RepositorySearch.items(answer, rule);
        if(items != null && items.items().size() > 1) {
            RepositoryConnector.Item item = ItemChooser.choose(getShell(), "Search repository",
                    "The repository returned " + items.items().size() + " items. Choose the one to show (Cancel shows them all):", items.items());
            if(item != null) {
                return RepositorySearch.format(answer, items, item);
            }
        }
        return RepositorySearch.format(answer);
    }

    /** Runs the query in the background so the window stays responsive. */
    private void search() {
        RepositoryConnector.Rule rule = selected();
        if(rule == null || running) {
            return;
        }
        RepositoryConnector.Request request;
        try {
            request = connector.requestFor(rule, values);
        }
        catch(RepositoryConnector.MissingValueException ex) {
            result.setText("Error: " + ex.getMessage());
            return;
        }
        running = true;
        updateButtons();
        result.setText("Searching " + request.uri() + " ...");
        var display = getShell().getDisplay();
        Thread worker = new Thread(() -> {
            RepositoryConnector.Result answer = connector.call(request);
            display.asyncExec(() -> {
                running = false;
                if(result != null && !result.isDisposed()) {
                    result.setText(text(rule, answer));
                    updateButtons();
                }
            });
        }, "Search repository");
        worker.setDaemon(true);
        worker.start();
    }
}
