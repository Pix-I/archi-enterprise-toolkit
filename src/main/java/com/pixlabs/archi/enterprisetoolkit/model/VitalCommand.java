package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.List;

import org.eclipse.gef.commands.Command;

/** Applies the Set vital edits as one step on Archi's undo stack. */
class VitalCommand extends Command {

    private final List<Vital.Edit> edits;

    VitalCommand(String label, List<Vital.Edit> edits) {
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
