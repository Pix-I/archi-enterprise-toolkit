# Copy to clipboard

**Copy to clipboard** puts views on the clipboard as a section to paste into a Word document: text,
images and tables, which can be edited in Word like any others.

It is in the menu bar's Archi Toolbox, in Archi Toolbox on right-click in a view, on right-click on
views in the model tree, and in Quick actions. It copies the selected views, those in the selected
folders, or the open view; then paste into the document.

## Broken rules first

The views are first checked with the [validation rules](rules.md) of their own diagram type. When no
rule of severity Error or Warning is broken, they are copied at once. Otherwise the Validate window
lists the broken rules:

* **Fix**, on the rows whose rule has one, applies the fix and checks again (Edit > Undo reverts it);
* **Check again** checks again after changes made by hand: the window doesn't block Archi;
* **Copy to clipboard** copies the views as they are now, even with rules still broken;
* **Cancel** copies nothing. Fixes already made are kept.

Info rules are left out, here and in the document; Validate still lists them. A view without a
diagram type is only checked with the rules for every type.

## Templates

The layout comes from the templates in `config/visuals/word-templates/`, one per type of view:

* the file named after the view's `diagramType` property, such as `Application Architecture Diagram.md`
  (upper and lower case don't matter; `_` replaces a character a file name can't have, such as `/`);
* `Default.md` for a view without a type, or whose type has no file.

With several views, each one follows its own template. To add a template, add a file.

Templates are read from the config folder the plugin was built from each time, so a change applies
to the next copy, without a rebuild. When that folder isn't on the computer, the copies built into the
plugin are used.

## Writing a template

```markdown
## {view.name}

{view.documentation}

{view.image}

### Elements

| Name | Type | Status | Description |
| --- | --- | --- | --- |
| {element.name} | {element.type} | {element.Status} | {element.documentation} |
```

A template is made of headings (`#` to `######`, Word's Heading 1 to 6), paragraphs, lists (`-`) and
tables. Other Markdown, such as `**bold**`, is copied as written, in the documentation too.

A table row with `{element...}` is repeated for each element of the view, and one with
`{relationship...}` for each relationship, each listed once however often it is drawn. A row with
`{rule...}` is repeated for each broken rule, errors first: a rule broken in three places gives three rows. When there is
nothing to list, the table and the heading just above it are left out.

| Placeholder | Gives |
| --- | --- |
| `{view.X}` | a field or property of the view, anywhere |
| `{element.X}`, `{relationship.X}` | a field or property, in a table row only |
| `{rule.X}` | a broken rule, in a table row only (see below) |
| `{view.image}` | the view's image, alone on its line |

For the view, elements and relationships, `X` is one of:

* a field: `name`, `cleanName` (the text between the name's first brackets), `type`, `documentation`,
  `id`, and for a relationship `source` and `target`;
* any property: `{element.Status}`, `{element.access-channel}`. Upper and lower case don't matter.
  Without the property the text is empty; with several values, they are separated by commas;
* `properties.` and a property named like a field: `{element.properties.type}`.

For a broken rule, `X` is one of:

| Field | Gives |
| --- | --- |
| `name`, `severity`, `documentation` | the rule's own |
| `kind` | Connection, Element or Whole view |
| `found` | what breaks it: `CRM → Serving relationship → Billing`, the element and what it lacks, or the number of elements and the limit |
| `source`, `relationship`, `target` | the connection's parts; for an element rule, `source` is the element; empty for a whole view |
| `fix` | what its fix would do, or empty |

As in other configuration files, a placeholder can end with a regex that keeps part of the value:
`{element.name:/^(\w+)/}` gives the first word.

With a mistake in a template, such as an unknown placeholder, nothing is copied and a message names
the file and the placeholder. A property name can't be checked: written wrongly, it gives empty text.
