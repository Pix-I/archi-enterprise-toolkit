package com.pixlabs.archi.enterprisetoolkit;

import java.util.List;

import org.eclipse.gef.commands.Command;

/**
 * A list of model changes applied as one step on Archi's undo stack.
 * Used by Set vital, the duplicate merge and the Swagger import.
 */
public class EditsCommand extends Command {

    /** One reversible change to the model. */
    public record Edit(Runnable apply, Runnable revert) {
    }

    private final List<Edit> edits;

    public EditsCommand(String label, List<Edit> edits) {
        super(label); // shown in Edit > Undo / Redo
        this.edits = List.copyOf(edits);
    }

    @Override
    public boolean canExecute() {
        return !edits.isEmpty();
    }

    @Override
    public void execute() {
        edits.forEach(edit -> edit.apply().run());
    }

    @Override
    public void undo() {
        for(int i = edits.size() - 1; i >= 0; i--) {
            edits.get(i).revert().run();
        }
    }

    @Override
    public void redo() {
        execute();
    }
}
