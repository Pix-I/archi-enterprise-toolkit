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

    /**
     * Hooks a connection up to its ends, undone by unhooking it. On redo the connection
     * still has its ends after disconnect(), where Archi's connect() does nothing, so it is
     * reconnected instead.
     */
    public static Edit connect(com.archimatetool.model.IDiagramModelConnection connection, com.archimatetool.model.IConnectable from,
            com.archimatetool.model.IConnectable to) {
        return new Edit(() -> {
            if(connection.getSource() == from && connection.getTarget() == to) {
                connection.reconnect();
            }
            else {
                connection.connect(from, to);
            }
        }, connection::disconnect);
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
