# Combine diagrams of the same type

**Combine diagrams of the same type...** makes one new view from several views with the same `diagramType`. It is in Quick
actions (right-click > Quick actions, or Ctrl+Shift+A) with a view, a folder or the model selected, and in Search actions
(Alt+Enter). No other menu has it. Search actions finds it through Quick actions, so both need the Quick actions feature.

1. Choose the diagram type. Only types that several views of the model have are listed.
2. Tick the views. All are ticked, unless several views of that type are selected (or are in the selected folder): then only
   those are.
3. Choose the new view's name and folder.

## What the new view has

- **Elements**: figures of the same element become one. Two elements with the same name stay two: merge them first with
  Find duplicates.
- **Nesting**: an element nested in one figure and alone elsewhere is kept nested. One nested in different figures is kept
  in each of them.
- **Relationships**: each relationship drawn on one of the views is drawn. Relationships of the model that none of the views
  draws are not added.
- **Groups** of the same name in the same place become one, except those still named "Group". Notes with the same text are
  there once.

The views combined, the elements and the relationships are not changed.

Prettify diagram then lays the view out, when that feature is on. As on any view, it makes one figure of an element drawn
several times when one of its figures holds others, and nests parts in their whole. Undo once undoes the layout, twice the
new view.
