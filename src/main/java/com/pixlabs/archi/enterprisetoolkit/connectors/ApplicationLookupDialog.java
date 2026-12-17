package com.pixlabs.archi.enterprisetoolkit.connectors;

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
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.archimatetool.model.IArchimateDiagramModel;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Entity;
import com.pixlabs.archi.enterprisetoolkit.connectors.Backstage.Ref;

/**
 * What Backstage says about an application (Find my application > Look up in Backstage): the
 * address called, the HTTP status, the entities found (name, title, type, lifecycle, owner,
 * system, and the selected one's description, tags, APIs and page), and the raw answer. Open in
 * Backstage opens the selected entity's page; Import into model brings it into the active
 * view's model (drawn on that view), as Backstage catalog... does. Read only: only GET calls.
 */
public final class ApplicationLookupDialog extends Dialog {

    static final String TITLE = "Backstage";
    private static final int OPEN = IDialogConstants.CLIENT_ID + 1;
    private static final int IMPORT = IDialogConstants.CLIENT_ID + 2;
    private static final int AGAIN = IDialogConstants.CLIENT_ID + 3;

    private final Backstage backstage;
    private final RepositoryConnector connector;
    private final ApplicationLookup.Config config;
    private final String application;
    private final String reference;
    private final IArchimateDiagramModel view;
    private ApplicationLookup.Answer answer;
    private Text call;
    private Label status;
    private Table table;
    private Text details;
    private Text raw;

    private ApplicationLookupDialog(Shell shell, Backstage backstage, RepositoryConnector connector, ApplicationLookup.Config config,
            String application, String reference, IArchimateDiagramModel view, ApplicationLookup.Answer answer) {
        super(shell);
        this.backstage = backstage;
        this.connector = connector;
        this.config = config;
        this.application = application;
        this.reference = reference;
        this.view = view;
        this.answer = answer;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    /**
     * Looks the application up in Backstage and shows the answer. reference: its Backstage
     * reference (e.g. component:default/crm), or null to use the configured path; view: the
     * active view (Import into model draws there), or null.
     */
    public static void show(Shell shell, String application, String reference, IArchimateDiagramModel view) {
        Backstage backstage = BackstageRun.open(shell, TITLE);
        if(backstage == null) {
            return;
        }
        RepositoryConnector connector;
        ApplicationLookup.Config config;
        try {
            connector = RepositoryConnector.load();
            config = ApplicationLookup.config();
        }
        catch(Exception ex) {
            ILog.of(ApplicationLookupDialog.class).error("Could not read the Backstage lookup", ex);
            MessageDialog.openError(shell, TITLE, "Could not read config/connectors/application-lookup.json:\n" + ex.getMessage());
            return;
        }
        Object found = BackstageRun.busy(shell, () -> ApplicationLookup.lookUp(backstage, connector, config, application, reference));
        if(found instanceof Exception ex) {
            MessageDialog.openError(shell, TITLE, "Could not call Backstage:\n" + ex.getMessage());
            return;
        }
        new ApplicationLookupDialog(shell, backstage, connector, config, application, reference, view, (ApplicationLookup.Answer)found).open();
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE + ": " + application);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        area.setLayout(new GridLayout(1, false));
        call = new Text(area, SWT.READ_ONLY | SWT.WRAP);
        call.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        status = new Label(area, SWT.WRAP);
        GridData statusData = new GridData(SWT.FILL, SWT.TOP, true, false);
        statusData.widthHint = 860;
        status.setLayoutData(statusData);
        TabFolder tabs = new TabFolder(area, SWT.TOP);
        GridData tabsData = new GridData(SWT.FILL, SWT.FILL, true, true);
        tabsData.widthHint = 900;
        tabsData.heightHint = 420;
        tabs.setLayoutData(tabsData);

        TabItem found = new TabItem(tabs, SWT.NONE);
        found.setText("Entities");
        SashForm sash = new SashForm(tabs, SWT.VERTICAL);
        found.setControl(sash);
        table = new Table(sash, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        String[] columns = {"Name", "Title", "Kind", "Type", "Lifecycle", "Owner", "System"};
        int[] widths = {150, 170, 80, 90, 100, 130, 130};
        for(int i = 0; i < columns.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(columns[i]);
            column.setWidth(widths[i]);
        }
        details = new Text(sash, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL | SWT.READ_ONLY);
        sash.setWeights(new int[] {45, 55});
        table.addListener(SWT.Selection, e -> update());
        table.addListener(SWT.DefaultSelection, e -> openPage());

        TabItem answerTab = new TabItem(tabs, SWT.NONE);
        answerTab.setText("Backstage's answer");
        raw = new Text(tabs, SWT.BORDER | SWT.MULTI | SWT.H_SCROLL | SWT.V_SCROLL | SWT.READ_ONLY);
        raw.setFont(org.eclipse.jface.resource.JFaceResources.getTextFont());
        answerTab.setControl(raw);

        show();
        return area;
    }

    /** Fills the window with the answer. */
    private void show() {
        call.setText("GET " + answer.url());
        StringBuilder text = new StringBuilder();
        if(answer.error() != null) {
            text.append("Backstage could not be read: ").append(answer.error()).append('.');
        }
        else if(answer.entities().isEmpty()) {
            text.append("HTTP ").append(answer.status()).append(": Backstage has no ").append(config.kind())
                .append(config.componentType() == null || config.componentType().isBlank() ? "" : " of type \"" + config.componentType() + "\"")
                .append(" for \"").append(application).append("\" (looked up as \"").append(ApplicationLookup.backstageName(application))
                .append("\"). Check the name, or the path, kind and componentType in config/connectors/application-lookup.json.");
        }
        else {
            text.append("HTTP ").append(answer.status()).append(": ").append(answer.entities().size())
                .append(answer.entities().size() == 1 ? " entity" : " entities").append(" found for \"").append(application).append("\".");
            String wanted = config.componentType() == null ? "" : config.componentType().strip();
            long other = answer.entities().stream().filter(e -> !wanted.isEmpty() && e.type() != null && !e.type().equalsIgnoreCase(wanted)).count();
            if(other > 0) {
                text.append(" ").append(other).append(" of them ").append(other == 1 ? "is" : "are").append(" not of type \"").append(wanted).append("\".");
            }
        }
        status.setText(text.toString());
        table.removeAll();
        for(Entity entity : answer.entities()) {
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(new String[] {nz(entity.name()), nz(entity.title()), nz(entity.ref().kind()), nz(entity.type()), nz(entity.lifecycle()),
                    nz(entity.owner()), nz(entity.system())});
        }
        if(table.getItemCount() > 0) {
            table.select(0);
        }
        String body = answer.body() == null ? "" : answer.body();
        raw.setText(body.isBlank() ? "(empty answer)" : RepositorySearch.prettyOrRaw(body));
        update();
        status.getParent().layout(true, true);
    }

    private Entity selected() {
        int index = table == null ? -1 : table.getSelectionIndex();
        return index < 0 || index >= answer.entities().size() ? null : answer.entities().get(index);
    }

    private void update() {
        Entity entity = selected();
        if(details != null) {
            details.setText(entity == null ? "" : describe(entity));
        }
        if(getButton(OPEN) != null) {
            getButton(OPEN).setEnabled(entity != null && backstage.webPage(entity.ref()) != null);
        }
        if(getButton(IMPORT) != null) {
            getButton(IMPORT).setEnabled(entity != null && view != null);
        }
    }

    /** The selected entity, as text. */
    private String describe(Entity entity) {
        StringBuilder text = new StringBuilder();
        text.append(entity.displayName()).append("  (").append(entity.ref()).append(")\n\n");
        text.append(entity.description() == null || entity.description().isBlank() ? "(no description)" : entity.description().strip()).append("\n");
        line(text, "Type", entity.type());
        line(text, "Lifecycle", entity.lifecycle());
        line(text, "Owner", entity.owner());
        line(text, "System", entity.system());
        line(text, "Tags", String.join(", ", entity.tags()));
        line(text, "Provides APIs", refs(entity.providesApis()));
        line(text, "Consumes APIs", refs(entity.consumesApis()));
        line(text, "Depends on", refs(entity.dependsOn()));
        line(text, "Page", backstage.webPage(entity.ref()));
        return text.toString();
    }

    private static void line(StringBuilder text, String label, String value) {
        if(value != null && !value.isBlank()) {
            text.append('\n').append(label).append(": ").append(value);
        }
    }

    private static String refs(List<Ref> refs) {
        return String.join(", ", refs.stream().map(Ref::toString).toList());
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, AGAIN, "Look up again", false);
        createButton(parent, OPEN, "Open in Backstage", false);
        createButton(parent, IMPORT, "Import into model", false);
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, true);
        update();
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == OPEN) {
            openPage();
        }
        else if(buttonId == IMPORT) {
            importSelected();
        }
        else if(buttonId == AGAIN) {
            Object found = BackstageRun.busy(getShell(), () -> ApplicationLookup.lookUp(backstage, connector, config, application, reference));
            if(found instanceof ApplicationLookup.Answer again) {
                answer = again;
                show();
            }
        }
        else if(buttonId == IDialogConstants.CLOSE_ID) {
            close();
        }
        else {
            super.buttonPressed(buttonId);
        }
    }

    private void openPage() {
        Entity entity = selected();
        String page = entity == null ? null : backstage.webPage(entity.ref());
        if(page != null && !Program.launch(page)) {
            MessageDialog.openInformation(getShell(), TITLE, "Could not open the web browser. The page is:\n" + page);
        }
    }

    /** Import into model: the selected entity (with its owner's and tribe's names) into the view's model, drawn on the view. */
    private void importSelected() {
        Entity entity = selected();
        if(entity == null || view == null) {
            return;
        }
        List<String> notes = new ArrayList<>();
        Object completed = BackstageRun.busy(getShell(), () -> BackstageRun.complete(backstage, List.of(entity), notes));
        if(completed instanceof Exception ex) {
            MessageDialog.openError(getShell(), TITLE, "Could not read the catalog:\n" + ex.getMessage());
            return;
        }
        @SuppressWarnings("unchecked")
        List<Entity> entities = (List<Entity>)completed;
        BackstageRun.importInto(getShell(), TITLE, view.getArchimateModel(), entities, view, Map.of(), backstage, notes);
    }

    private static String nz(String text) {
        return text == null ? "" : text;
    }
}
