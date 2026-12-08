package com.pixlabs.archi.enterprisetoolkit.visuals;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.gef.commands.Command;

import com.pixlabs.archi.enterprisetoolkit.visuals.StatusNotes.Change;

/** Adds and removes status notes as one step on Archi's undo stack. */
class StatusNotesCommand extends Command {

    private final List<Change> changes;
    private final List<Integer> removedAt = new ArrayList<>();

    StatusNotesCommand(List<Change> changes) {
        super("Status notes"); // shown in Edit > Undo / Redo
        this.changes = List.copyOf(changes);
    }

    @Override
    public boolean canExecute() {
        return !changes.isEmpty();
    }

    @Override
    public void execute() {
        removedAt.clear();
        for(Change change : changes) {
            if(change.add()) {
                change.parent().getChildren().add(change.note());
            }
            else {
                int index = change.parent().getChildren().indexOf(change.note());
                removedAt.add(index);
                change.parent().getChildren().remove(change.note());
            }
        }
    }

    @Override
    public void undo() {
        int removal = removedAt.size();
        for(int i = changes.size() - 1; i >= 0; i--) {
            Change change = changes.get(i);
            if(change.add()) {
                change.parent().getChildren().remove(change.note());
            }
            else {
                int index = removedAt.get(--removal);
                if(index >= 0) {
                    change.parent().getChildren().add(Math.min(index, change.parent().getChildren().size()), change.note());
                }
            }
        }
    }

    @Override
    public void redo() {
        execute();
    }
}
