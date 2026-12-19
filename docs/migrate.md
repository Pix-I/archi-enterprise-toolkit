# Migrate

Moves an application component to another technology stack: for everything attached to it, or only for some of it.

Right-click one application component, on a view or in the model tree > **Migrate...** (also in Quick actions). The
feature can be switched off in Preferences > Features.

## The technology stack

The list offers, without the component's current stack:

1. the technology stack templates of the patterns model (see [patterns.md](patterns.md#technology-stacks)) for the
   component's type and access channel, as `java  (Java anonymous)`;
2. the other `technology-stack` values its model has on application components.

Another stack can also be typed. The window says which properties will be set:

* `technology-stack` (an existing key is kept as it is written, e.g. `Technology stack`);
* for a template, its other matching rules the component doesn't fit yet (the first value of a list), and the
  properties of its `{source}`.

The access channel and the other properties stay. The template's nodes and zones are not drawn: Generate does that.

## What moves

"Attached" means related to the component by a relationship, whatever the type and direction. What is attached always
keeps its own properties and technology stack: only the component it is attached to changes.

* **All attached components**: the component itself changes to the new stack, in place.
* **Only the selected ones**: tick them in the list. A new component is added, with the component's documentation,
  specialization and properties, and the new stack's. The ticked ones' relationships move to it (they are the same
  relationships, with their names and properties). The old component stays as it is, with the others and with its
  relationships to itself.

The new component is named after the old one and the stack, `Payments - java`; the name can be changed in the window, but
not to one the model already has for an application component. Duplicate names doesn't offer to merge the two.

Migrate stays grey, with the reason, until a different stack is chosen and, for only the selected ones, something is
ticked. Edit > Undo reverts it all in one step.

## On the views

On every view showing the old component, the new one is drawn next to it: at the nearest free place to the right, below,
left or above, inside the same group or element, which grows when it has no room.

* The connections of the relationships that move go to the new figure, with their bendpoints where they were and the
  connections drawn onto them.
* The figures of ticked elements directly inside the old figure move inside the new one.
* When the old component is drawn several times on a view, the new one is drawn next to each figure linked to or holding a
  ticked element, or next to the first when there is none.
