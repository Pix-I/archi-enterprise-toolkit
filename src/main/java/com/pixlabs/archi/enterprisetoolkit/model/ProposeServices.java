package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimatePackage;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IFolder;
import com.pixlabs.archi.enterprisetoolkit.EditsCommand;
import com.pixlabs.archi.enterprisetoolkit.model.PatternMatcher.Suggestion;
import com.pixlabs.archi.enterprisetoolkit.model.Patterns.ApplicationPattern;

/**
 * Propose services: what the window starts with, what it proposes and what Apply writes.
 * <ul>
 * <li>The steps are business processes, one per line ("name: documentation"), in order: those
 * of the selected process or view, and the ones typed in.</li>
 * <li>The services are the application patterns of the patterns model. A step gets those
 * closest to its <em>name</em>, ranked as Suggest application patterns ranks them (see
 * {@link PatternMatcher}), when they score at least the minimum (as in Generate,
 * {@link ApplicationPatternApply#MIN_SCORE} unless changed in the window).</li>
 * <li>Apply adds the steps, and for each accepted service the application service named after
 * the pattern, serving the step and following the pattern ({@link PatternSuggestions#accept}).
 * Elements and relationships of the model are reused. One list of edits.</li>
 * </ul>
 */
final class ProposeServices {

    /** How many services a step gets at most. */
    static final int TOP = 3;

    private static final IArchimateFactory F = IArchimateFactory.eINSTANCE;

    /** What the window starts with: the process holding the steps (or null), and the steps, in order. */
    record Start(IArchimateElement process, List<IArchimateElement> steps) {
    }

    /** A step: typed, or a business process of the model (element, else null). */
    record Step(String name, String documentation, IArchimateElement element) {

        String key() {
            return TemplateViews.normalize(name);
        }
    }

    /** The services proposed for a step (none when no pattern scores enough), and the closest pattern of all (or null). */
    record Proposal(Step step, List<Suggestion<ApplicationPattern>> services, Suggestion<ApplicationPattern> closest) {
    }

    /** A step to add, with the services accepted for it. */
    record Choice(Step step, List<ApplicationPattern> services) {
    }

    /** What Apply does, and the edits doing it (empty when the model already has it all). */
    record Applied(String summary, List<EditsCommand.Edit> edits) {
    }

    /** A relationship and its ends: one created here is only connected when the edits run. */
    private record Link(IArchimateRelationship relationship, IArchimateElement from, IArchimateElement to) {
    }

    private ProposeServices() {
    }

    /**
     * The process and steps of the selected business processes: a single one is the process, its
     * steps the business processes it is composed of; of several, the one the others are steps
     * of (if any) is the process. The steps are in the order of their triggering relationships.
     */
    static Start start(Collection<IArchimateElement> processes) {
        List<IArchimateElement> all = new ArrayList<>(new LinkedHashSet<>(processes));
        if(all.size() == 1) {
            return new Start(all.get(0), ordered(parts(all.get(0))));
        }
        for(IArchimateElement process : all) {
            List<IArchimateElement> others = new ArrayList<>(all);
            others.remove(process);
            if(!others.isEmpty() && parts(process).containsAll(others)) {
                return new Start(process, ordered(others));
            }
        }
        return new Start(null, ordered(all));
    }

    /** The business processes the process is made of (composition or aggregation). */
    private static List<IArchimateElement> parts(IArchimateElement process) {
        List<IArchimateElement> result = new ArrayList<>();
        for(IArchimateRelationship r : process.getSourceRelationships()) {
            if(holds(r) && r.getTarget() instanceof IArchimateElement part && part != process && isProcess(part) && !result.contains(part)) {
                result.add(part);
            }
        }
        return result;
    }

    private static boolean holds(IArchimateRelationship r) {
        return r.eContainer() != null && (r.eClass() == IArchimatePackage.Literals.COMPOSITION_RELATIONSHIP
                || r.eClass() == IArchimatePackage.Literals.AGGREGATION_RELATIONSHIP);
    }

    static boolean isProcess(IArchimateElement element) {
        return element != null && element.eClass() == IArchimatePackage.Literals.BUSINESS_PROCESS;
    }

    /** The steps with each one after those triggering it (or flowing to it), else in the order given; a loop is cut at its first step. */
    static List<IArchimateElement> ordered(List<IArchimateElement> steps) {
        List<IArchimateElement> left = new ArrayList<>(steps);
        List<IArchimateElement> result = new ArrayList<>();
        while(!left.isEmpty()) {
            IArchimateElement next = left.stream().filter(step -> step.getTargetRelationships().stream()
                    .noneMatch(r -> r.eContainer() != null && r.getSource() != step && left.contains(r.getSource())
                            && (r.eClass() == IArchimatePackage.Literals.TRIGGERING_RELATIONSHIP || r.eClass() == IArchimatePackage.Literals.FLOW_RELATIONSHIP)))
                    .findFirst().orElse(left.get(0));
            left.remove(next);
            result.add(next);
        }
        return result;
    }

    /**
     * The steps of the text: one per line, "name: documentation", a name once. A line naming a
     * business process takes it: one of the start's steps, else a step of the process, else the
     * model's first one of that name.
     */
    static List<Step> parse(String text, IArchimateModel model, IArchimateElement process, List<IArchimateElement> known) {
        Map<String, IArchimateElement> byName = new HashMap<>();
        List<IArchimateElement> candidates = new ArrayList<>(known);
        if(process != null) {
            candidates.addAll(parts(process));
        }
        candidates.addAll(processes(model));
        for(IArchimateElement element : candidates) {
            // one deleted (or undone) since the window opened is no longer in the model
            if(element != process && element.eContainer() != null && element.getArchimateModel() == model) {
                byName.putIfAbsent(TemplateViews.normalize(element.getName()), element);
            }
        }
        Map<String, Step> result = new LinkedHashMap<>();
        for(String line : text.split("\\R")) {
            String row = line.strip();
            int colon = nameEnd(row, byName.keySet());
            String name = (colon < 0 ? row : row.substring(0, colon)).strip();
            if(name.isEmpty()) {
                continue;
            }
            Step step = new Step(name, colon < 0 ? "" : row.substring(colon + 1).strip(), byName.get(TemplateViews.normalize(name)));
            result.putIfAbsent(step.key(), step);
        }
        return new ArrayList<>(result.values());
    }

    /** Where the line's name ends: at its first colon, or a later one when a business process has that longer name ("Step 1: check"); -1: no colon. */
    private static int nameEnd(String row, Set<String> names) {
        if(names.contains(TemplateViews.normalize(row))) {
            return -1;
        }
        for(int colon = row.lastIndexOf(':'); colon > 0; colon = row.lastIndexOf(':', colon - 1)) {
            if(names.contains(TemplateViews.normalize(row.substring(0, colon)))) {
                return colon;
            }
        }
        return row.indexOf(':');
    }

    /** A step of the model as a line of the text, "name: documentation". */
    static String line(IArchimateElement step) {
        return PatternSuggestions.line(step).replaceAll("\\s+", " ");
    }

    /** The business process of the model with the name: the one given when it has that name, else the first; null when none (or no name). */
    static IArchimateElement process(IArchimateModel model, String name, IArchimateElement preferred) {
        String key = TemplateViews.normalize(name);
        if(key.isEmpty()) {
            return null;
        }
        if(preferred != null && preferred.eContainer() != null && preferred.getArchimateModel() == model
                && key.equals(TemplateViews.normalize(preferred.getName()))) {
            return preferred;
        }
        return processes(model).stream().filter(p -> key.equals(TemplateViews.normalize(p.getName()))).findFirst().orElse(null);
    }

    private static List<IArchimateElement> processes(IArchimateModel model) {
        List<IArchimateElement> result = new ArrayList<>();
        if(model != null) {
            for(var it = model.eAllContents(); it.hasNext();) {
                EObject object = it.next();
                if(object instanceof IArchimateElement element && isProcess(element)) {
                    result.add(element);
                }
            }
        }
        return result;
    }

    /** The application patterns closest to the step's name, scoring at least minScore. */
    static Proposal propose(Step step, PatternSuggestions.Settings settings, double minScore) {
        List<Suggestion<ApplicationPattern>> ranked = settings.matcher().<ApplicationPattern>suggest(step.name(), TOP).suggestions();
        return new Proposal(step, ranked.stream().filter(s -> s.score() >= minScore).toList(), ranked.isEmpty() ? null : ranked.get(0));
    }

    /** The application services serving the step in the model (step: null when it isn't in it). */
    static List<IArchimateElement> serving(IArchimateElement step) {
        List<IArchimateElement> result = new ArrayList<>();
        if(step != null) {
            for(IArchimateRelationship r : step.getTargetRelationships()) {
                if(r.eContainer() != null && r.eClass() == IArchimatePackage.Literals.SERVING_RELATIONSHIP && r.getSource() instanceof IArchimateElement service
                        && service.eClass() == IArchimatePackage.Literals.APPLICATION_SERVICE && !result.contains(service)) {
                    result.add(service);
                }
            }
        }
        return result;
    }

    /** The application service already serving the step for the pattern (named after it, or following it), or null. */
    static IArchimateElement servedBy(IArchimateElement step, ApplicationPattern pattern) {
        return serving(step).stream().filter(service -> TemplateViews.normalize(service.getName()).equals(TemplateViews.normalize(pattern.name()))
                || ApplicationPatternApply.followed(service, List.of(pattern)) != null).findFirst().orElse(null);
    }

    /**
     * The edits adding the steps and their accepted services. processName: the business process
     * composed of the steps (empty: none); process: the one to prefer among those of that name.
     * inOrder: a step added here is triggered by the step before it, and triggers the next one
     * (steps that were both in the model are left as they are). view: where to draw what isn't
     * drawn yet (null: nowhere).
     */
    static Applied apply(IArchimateModel model, IArchimateDiagramModel view, String processName, IArchimateElement process, List<Choice> choices,
            boolean inOrder) {
        ApplicationPatternApply to = new ApplicationPatternApply(model, view);
        List<String> newSteps = new ArrayList<>();
        Set<String> newServices = new LinkedHashSet<>();
        Set<IArchimateElement> services = new LinkedHashSet<>();
        Set<IArchimateElement> added = new HashSet<>();
        Set<IArchimateElement> served = new HashSet<>();

        // the process, its steps, and their order
        IArchimateElement parent = process(model, processName, process);
        if(parent == null && !processName.isBlank()) {
            parent = newProcess(model, processName.strip(), "", to);
            added.add(parent);
        }
        Map<Choice, IArchimateElement> steps = new LinkedHashMap<>();
        for(Choice choice : choices) {
            Step step = choice.step();
            if(parent != null && step.key().equals(TemplateViews.normalize(processName))) {
                to.notes.add("\"" + step.name() + "\" is the process itself, so it was not added as a step.");
                continue;
            }
            // looked up again: the model may have changed since the step was matched (Edit > Undo)
            IArchimateElement element = process(model, step.name(), step.element());
            if(element == null) {
                element = newProcess(model, step.name(), step.documentation(), to);
                added.add(element);
                newSteps.add("\"" + step.name() + "\"");
            }
            steps.put(choice, element);
        }
        List<Link> structure = new ArrayList<>();
        IArchimateElement before = null;
        for(IArchimateElement step : steps.values()) {
            if(parent != null) {
                IArchimateRelationship held = parent.getSourceRelationships().stream().filter(r -> holds(r) && r.getTarget() == step).findFirst().orElse(null);
                structure.add(new Link(held != null ? held : to.link(IArchimatePackage.Literals.COMPOSITION_RELATIONSHIP, parent, step), parent, step));
            }
            if(inOrder && before != null && (added.contains(before) || added.contains(step))) {
                structure.add(new Link(to.link(IArchimatePackage.Literals.TRIGGERING_RELATIONSHIP, before, step), before, step));
            }
            before = step;
        }
        structure.removeIf(link -> link.relationship() == null);

        // the services: each pattern's once, serving every step it was accepted for
        Map<String, IArchimateElement> byPattern = new HashMap<>();
        List<Link> serving = new ArrayList<>();
        for(Map.Entry<Choice, IArchimateElement> entry : steps.entrySet()) {
            for(ApplicationPattern pattern : entry.getKey().services()) {
                IArchimateElement service = servedBy(entry.getValue(), pattern);
                if(service == null) {
                    service = byPattern.computeIfAbsent(TemplateViews.normalize(pattern.name()), key -> {
                        PatternSuggestions.Accepted accepted = PatternSuggestions.accept(model,
                                new PatternSuggestions.Service(pattern.name(), pattern.documentation(), null), pattern);
                        to.edits.addAll(accepted.edits());
                        if(accepted.service().eContainer() == null) {
                            newServices.add("\"" + pattern.name() + "\"");
                        }
                        return accepted.service();
                    });
                }
                IArchimateRelationship relationship = to.link(IArchimatePackage.Literals.SERVING_RELATIONSHIP, service, entry.getValue());
                if(relationship != null) {
                    services.add(service);
                    served.add(entry.getValue());
                    serving.add(new Link(relationship, service, entry.getValue()));
                }
            }
        }
        if(view != null) {
            draw(to, parent, steps.values(), services, structure, serving);
        }

        StringBuilder summary = new StringBuilder();
        if(to.edits.isEmpty()) {
            summary.append("Nothing to add: the model already has these steps and services.");
        }
        else {
            summary.append(count(newSteps.size(), "step")).append(" added").append(newSteps.isEmpty() ? "" : " (" + String.join(", ", newSteps) + ")")
                    .append("; ").append(count(services.size(), "service")).append(" accepted, serving ").append(count(served.size(), "step"));
            if(!newServices.isEmpty()) {
                summary.append("; new in the model: ").append(String.join(", ", newServices));
            }
            summary.append(view == null ? "." : "; drawn on \"" + view.getName() + "\".");
        }
        to.notes.forEach(note -> summary.append(' ').append(note));
        return new Applied(summary.toString(), List.copyOf(to.edits));
    }

    /** Draws what the view lacks: the process, a row of steps, a row of services under their steps, and the relationships between them. */
    private static void draw(ApplicationPatternApply to, IArchimateElement parent, Collection<IArchimateElement> steps, Set<IArchimateElement> services,
            List<Link> structure, List<Link> serving) {
        Set<IArchimateElement> drawn = new HashSet<>();
        if(parent != null && to.figureOf(parent) == null) {
            to.newRow();
            to.place(parent, null, 0, 120, PatternApply.HEIGHT);
            drawn.add(parent);
        }
        to.newRow();
        int n = 0;
        for(IArchimateElement step : steps) {
            if(to.figureOf(step) == null) {
                to.place(step, null, n++, 120, PatternApply.HEIGHT);
                drawn.add(step);
            }
        }
        to.newRow();
        for(IArchimateElement service : services) {
            if(to.figureOf(service) == null) {
                IArchimateElement step = serving.stream().filter(link -> link.from() == service).findFirst().orElseThrow().to();
                to.place(service, to.figureOf(step), 0, 120, PatternApply.HEIGHT);
            }
        }
        // between figures that were both there, a relationship the model already had is left as the view shows it
        for(Link link : structure) {
            if(link.relationship().eContainer() == null || drawn.contains(link.from()) || drawn.contains(link.to())) {
                connect(to, link);
            }
        }
        serving.forEach(link -> connect(to, link));
    }

    private static void connect(ApplicationPatternApply to, Link link) {
        IDiagramModelArchimateObject from = to.figureOf(link.from());
        IDiagramModelArchimateObject target = to.figureOf(link.to());
        for(EObject o = target.eContainer(); o != null; o = o.eContainer()) {
            if(o == from) {
                return; // drawn inside the process: that shows it
            }
        }
        to.drawLink(link.relationship(), from, target);
    }

    private static IArchimateElement newProcess(IArchimateModel model, String name, String documentation, ApplicationPatternApply to) {
        IArchimateElement element = F.createBusinessProcess();
        element.setName(name);
        element.setDocumentation(documentation);
        IFolder folder = model.getDefaultFolderForObject(element);
        to.edits.add(new EditsCommand.Edit(() -> folder.getElements().add(element), () -> folder.getElements().remove(element)));
        return element;
    }

    private static String count(int n, String what) {
        return n + " " + what + (n == 1 ? "" : "s");
    }
}
