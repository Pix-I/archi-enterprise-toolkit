# Quick actions: learnt suggestions

**Quick actions** (right-click a view or the model tree, or Ctrl+Shift+A) shows the few actions that fit what is selected.
It also learns what you usually do: up to four actions you often use in the situation you are in come first, above a
separator. The other entries keep their order, and **Search actions...** stays last. With nothing learnt yet, the menu
is the usual one.

One entry is only there: **Combine diagrams of the same type...** (see `combine-diagrams.md`). Search actions finds it too.

## What it learns from

Every action you run in a view or the model tree counts once, however you run it: right-click menus, Quick actions, the
menu bar, a shortcut, a toolbar button with a command, or Search actions. It counts in the situation you were in:

| | Example |
|---|---|
| where | view, model tree |
| what is selected | element, relationship, view, folder, model, group, note... |
| how many | one, several |
| layer | application (for a folder, the top folder it is in) |
| type | ApplicationComponent |
| the view's diagram type | Application architecture |

A use counts for the precise situation and for the more general ones. So what you do on application components is first
suggested on application components, and after more uses on other elements too, until you show other habits there.

- An action is suggested after about **three uses in the same situation**, or **five in similar ones**.
- Recent uses weigh more: each new use in a situation takes 5% off what was counted there before. A new habit passes an
  old, steady one after about 20 uses.
- The order stays still: an action only passes another one when it is clearly more used (one and a half times).

## What can be suggested

- What Quick actions already has: the entry moves to the top (it is not there twice).
- The other entries of the selection's right-click menu, Archi's (Copy, Delete from View, Rename, Bring To Front, Select in
  Model Tree, Generate View For..., Properties...) and the plugin's, when they are there and not greyed out.
- One choice of Set status, Set vital, Set access channel, Set diagram type, Validate, New view, Template, Template status and
  Publish HTML pages, such as "Set status: Deleted". The choice the selection already has is left out.

Not learnt, so never suggested:

- what deletes from the model: Delete from Model, Delete in the model tree, Remove unused elements, Remove images from
  project and Clean technical properties. A suggestion is easily clicked by habit. Delete from View can be suggested;
- Undo, Save, Close, zoom and the like, which do not depend on what is selected;
- the entries of Set Concept Type, Viewpoint and New, which Archi gives no fixed identity.

Entries only in the menu bar (Fill colour..., Font...) are counted, but not suggested.

## What is stored

One text file, `quick-actions-habits.txt`, in Archi's data folder on this computer
(`<data folder>/.metadata/.plugins/com.pixlabs.archi.enterprisetoolkit/`). Each line is a kind of situation, an action's id
and a count:

```
view|element|one|application|ApplicationComponent|Application architecture	org.eclipse.ui.edit.copy	2.853
```

There are no names of elements, views or models, and no property values, except the diagram type, and only when it is one
of `diagram-types.json` (any other is "other"). A choice such as a status is stored as its position in the menu
(`setStatus#2`), not its text: after changing the order of the values in the configuration, the habit points at another
value until it is learnt again. Nothing is sent anywhere.

The file is written about 20 seconds after an action and when Archi closes. If it is missing or damaged, learning starts
again.

## Switching it off, forgetting

- **Archi Toolbox vX.Y.Z > Preferences... > Features > Learnt suggestions**: switched off, nothing is learnt or suggested.
  What was learnt is kept for when it is switched on again.
- **Preferences... > Quick actions > Forget what was learnt...** deletes it, after asking.
