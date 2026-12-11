package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.archimatetool.model.IArchimateConcept;
import com.pixlabs.archi.enterprisetoolkit.model.FindMyProperties.Answer;
import com.pixlabs.archi.enterprisetoolkit.model.FindMyProperties.Change;
import com.pixlabs.archi.enterprisetoolkit.model.FindMyProperties.Question;
import com.pixlabs.archi.enterprisetoolkit.model.FindMyProperties.Questionnaire;

/**
 * Find my properties: asks a questionnaire's questions one at a time (Back and Next), then
 * shows the properties the answers set, with their current values, and sets them on
 * "Set properties". When several questionnaires apply to the selection, the first step
 * asks which one.
 * <p>
 * Each question starts on the answer the (first) selected element already matches, and a
 * typed question starts on its current value, so running it again shows what was chosen.
 */
class FindPropertiesDialog extends Dialog {

    static final String TITLE = "Find my properties";
    private static final int BACK_ID = IDialogConstants.BACK_ID;
    private static final int NEXT_ID = IDialogConstants.NEXT_ID;

    private enum Step { CHOOSE, QUESTION, SUMMARY }

    private final List<IArchimateConcept> concepts;
    private final List<Questionnaire> questionnaires;
    private Questionnaire questionnaire;
    /** The questions asked so far, by number; the last one is on screen. */
    private final List<Integer> path = new ArrayList<>();
    /** Per question number: the chosen Answer, or the typed text. Kept when going back. */
    private final Map<Integer, Object> chosen = new HashMap<>();
    private Step step;
    private Composite page;
    /** What the current page holds (read by Next). */
    private Object choice;
    private Text typed;

    private List<Change> result;

    FindPropertiesDialog(Shell parent, List<IArchimateConcept> concepts, List<Questionnaire> questionnaires) {
        super(parent);
        this.concepts = concepts;
        this.questionnaires = questionnaires;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    /** After OK: the properties to set (null value: remove), and the concepts they are for. */
    List<Change> changes() {
        return result;
    }

    List<IArchimateConcept> targets() {
        return targets(questionnaire);
    }

    private List<IArchimateConcept> targets(Questionnaire q) {
        return concepts.stream().filter(q::appliesTo).toList();
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(TITLE);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite)super.createDialogArea(parent);
        page = new Composite(area, SWT.NONE);
        GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
        data.widthHint = 560;
        data.heightHint = 300;
        page.setLayoutData(data);
        page.setLayout(new GridLayout(1, false));
        return area;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, BACK_ID, IDialogConstants.BACK_LABEL, false);
        createButton(parent, NEXT_ID, IDialogConstants.NEXT_LABEL, true);
        createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
        if(questionnaires.size() == 1) {
            start(questionnaires.get(0));
        }
        else {
            show(Step.CHOOSE);
        }
    }

    private void start(Questionnaire q) {
        questionnaire = q;
        path.clear();
        chosen.clear();
        path.add(1);
        show(Step.QUESTION);
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if(buttonId == NEXT_ID) {
            next();
        }
        else if(buttonId == BACK_ID) {
            back();
        }
        else {
            super.buttonPressed(buttonId);
        }
    }

    private void next() {
        switch(step) {
            case CHOOSE -> {
                if(choice instanceof Questionnaire q) {
                    start(q);
                }
            }
            case QUESTION -> {
                Question question = current();
                int next;
                if(question.typed()) {
                    chosen.put(question.number(), typed.getText());
                    next = question.next();
                }
                else if(choice instanceof Answer answer) {
                    chosen.put(question.number(), answer);
                    next = answer.next();
                }
                else {
                    return;
                }
                if(next == 0) {
                    show(Step.SUMMARY);
                }
                else {
                    path.add(next);
                    show(Step.QUESTION);
                }
            }
            case SUMMARY -> {
                result = List.copyOf(FindMyProperties.changes(questionnaire, path, chosen).values());
                okPressed();
            }
        }
    }

    private void back() {
        if(step == Step.SUMMARY) {
            show(Step.QUESTION);
        }
        else if(step == Step.QUESTION) {
            if(current().typed()) {
                chosen.put(current().number(), typed.getText());
            }
            else if(choice instanceof Answer answer) {
                chosen.put(current().number(), answer);
            }
            if(path.size() > 1) {
                path.remove(path.size() - 1);
                show(Step.QUESTION);
            }
            else if(questionnaires.size() > 1) {
                show(Step.CHOOSE);
            }
        }
    }

    private Question current() {
        return questionnaire.question(path.get(path.size() - 1));
    }

    private void show(Step step) {
        this.step = step;
        choice = null;
        typed = null;
        for(Control child : page.getChildren()) {
            child.dispose();
        }
        switch(step) {
            case CHOOSE -> showChoose();
            case QUESTION -> showQuestion();
            case SUMMARY -> showSummary();
        }
        getButton(BACK_ID).setEnabled(step != Step.CHOOSE && (step == Step.SUMMARY || path.size() > 1 || questionnaires.size() > 1));
        getButton(NEXT_ID).setText(step == Step.SUMMARY ? "Set properties" : IDialogConstants.NEXT_LABEL);
        updateNext();
        getShell().setText(TITLE + (questionnaire == null || step == Step.CHOOSE ? "" : ": " + questionnaire.name()));
        page.layout(true, true);
        getButton(NEXT_ID).getParent().layout(true);
    }

    private void updateNext() {
        boolean enabled = switch(step) {
            case CHOOSE, QUESTION -> choice != null || typed != null;
            case SUMMARY -> !FindMyProperties.changes(questionnaire, path, chosen).isEmpty();
        };
        getButton(NEXT_ID).setEnabled(enabled);
    }

    private void showChoose() {
        heading("Which questions?");
        for(Questionnaire q : questionnaires) {
            int applies = targets(q).size();
            String label = q.name() + (applies == concepts.size() ? "" : " (" + applies + " of the " + concepts.size() + " selected)");
            Button radio = radio(label, null);
            if(q == questionnaire || (questionnaire == null && q == questionnaires.get(0))) {
                radio.setSelection(true);
                choice = q;
            }
            radio.addListener(SWT.Selection, e -> {
                if(radio.getSelection()) {
                    choice = q;
                    updateNext();
                }
            });
        }
    }

    private void showQuestion() {
        Question question = current();
        Label count = new Label(page, SWT.NONE);
        count.setText("Question " + path.size() + whom());
        heading(question.text());
        IArchimateConcept first = targets().get(0);
        if(question.typed()) {
            Object before = chosen.get(question.number());
            String now = FindMyProperties.valueOf(first, question.property());
            boolean documentation = FindMyProperties.DOCUMENTATION.equals(question.property());
            typed = new Text(page, SWT.BORDER | (documentation ? SWT.MULTI | SWT.WRAP | SWT.V_SCROLL : SWT.SINGLE));
            GridData data = new GridData(SWT.FILL, documentation ? SWT.FILL : SWT.TOP, true, documentation);
            data.heightHint = documentation ? 120 : SWT.DEFAULT;
            typed.setLayoutData(data);
            typed.setText(before instanceof String text ? text : sameForAll(question.property()) && now != null ? now : "");
            typed.setMessage(FindMyProperties.label(question.property()));
            typed.setFocus();
            String what = question.property().startsWith("$") ? "the " + FindMyProperties.label(question.property()).toLowerCase()
                    : "the property \"" + question.property() + "\"";
            note("Sets " + what + ". Leave it empty to keep the current value.");
            return;
        }
        Object before = chosen.containsKey(question.number()) ? chosen.get(question.number()) : FindMyProperties.current(question, first);
        for(Answer answer : question.answers()) {
            Button radio = radio(answer.text(), describe(answer));
            if(answer == before) {
                radio.setSelection(true);
                choice = answer;
            }
            radio.addListener(SWT.Selection, e -> {
                if(radio.getSelection()) {
                    choice = answer;
                    updateNext();
                }
            });
        }
    }

    private void showSummary() {
        Map<String, Change> changes = FindMyProperties.changes(questionnaire, path, chosen);
        List<IArchimateConcept> targets = targets();
        if(changes.isEmpty()) {
            heading("Your answers don't set any properties.");
            return;
        }
        heading("These properties will be set" + whom() + ":");
        Table table = new Table(page, SWT.BORDER | SWT.FULL_SELECTION);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        String[] columns = { "Property", "Now", "New" };
        int[] widths = { 170, 170, 190 };
        for(int i = 0; i < columns.length; i++) {
            TableColumn column = new TableColumn(table, SWT.LEFT);
            column.setText(columns[i]);
            column.setWidth(widths[i]);
        }
        for(Change change : changes.values()) {
            String now = sameForAll(change.key()) ? shown(FindMyProperties.valueOf(targets.get(0), change.key())) : "(differs)";
            String next = change.value() == null ? "(removed)" : change.value();
            TableItem item = new TableItem(table, SWT.NONE);
            item.setText(new String[] { FindMyProperties.label(change.key()), oneLine(now), oneLine(next.equals(now) ? next + " (no change)" : next) });
        }
        note("Set properties applies them; Edit > Undo reverts it.");
    }

    /** " for "phone app"" or " for the 3 selected elements and relationships" */
    private String whom() {
        List<IArchimateConcept> targets = targets();
        if(targets.size() == 1) {
            return " for " + RuleFixes.label(targets.get(0));
        }
        return " for the " + targets.size() + " selected elements and relationships";
    }

    private boolean sameForAll(String key) {
        List<IArchimateConcept> targets = targets();
        String first = FindMyProperties.valueOf(targets.get(0), key);
        return targets.stream().allMatch(c -> Objects.equals(FindMyProperties.valueOf(c, key), first));
    }

    /** Documentation in a table cell: its first line, cut short. */
    private static String oneLine(String text) {
        String line = text.strip().lines().findFirst().orElse("");
        boolean cut = line.length() > 60 || text.strip().contains("\n");
        return (line.length() > 60 ? line.substring(0, 60) : line) + (cut ? "…" : "");
    }

    private static String shown(String value) {
        return value == null ? "(none)" : value.isEmpty() ? "(empty)" : value;
    }

    /** "Sets Hosting = Cloud, removes Cloud provider" */
    static String describe(Answer answer) {
        if(answer.changes().isEmpty()) {
            return "Sets no properties";
        }
        List<String> parts = new ArrayList<>();
        for(Change change : answer.changes()) {
            String key = FindMyProperties.label(change.key());
            parts.add(change.value() == null ? (change.key().startsWith("$") ? "empties " + key : "removes " + key) : key + " = " + oneLine(change.value()));
        }
        return "Sets " + String.join(", ", parts);
    }

    private void heading(String text) {
        Label label = new Label(page, SWT.WRAP);
        label.setText(text);
        label.setFont(JFaceResources.getBannerFont());
        GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
        data.widthHint = 540;
        data.verticalIndent = 4;
        label.setLayoutData(data);
    }

    private void note(String text) {
        Label label = new Label(page, SWT.WRAP);
        label.setText(text);
        GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
        data.widthHint = 540;
        data.verticalIndent = 8;
        label.setLayoutData(data);
    }

    private Button radio(String text, String tooltip) {
        Button radio = new Button(page, SWT.RADIO);
        radio.setText(text.replace("&", "&&"));
        radio.setToolTipText(tooltip);
        GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
        data.horizontalIndent = 8;
        radio.setLayoutData(data);
        return radio;
    }
}
