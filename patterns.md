# Patterns

A pattern is the standard way one kind of application link is built in the technology
layer. For example, a phone application calling a back-end application goes through the
phone itself, a WAF and a reverse proxy.

Archi Toolbox > **Apply pattern** > *(pattern)* takes the relationships selected on a view
and draws each one's pattern on the view **technological view**.

## The patterns model

The patterns are drawn in an ordinary Archi model. `config/model/patterns.json` names it:

```json
{
  "archimate.model": "patterns.archimate"
}
```

The path is relative to `config/model/` (an absolute path also works). The model is put
into the plugin when it is built, so rebuild and reinstall the plugin after changing it.
The sample is `sampleconfig/model/patterns.archimate`: open it in Archi to see how a
pattern is drawn.

**Each view is a pattern**, named after the view. The Apply pattern menu lists them in
the model's order. On each view:

* One element is named `{source}` and one `{target}`. They stand for the two ends of the
  relationship the pattern is applied to, and their types are the types the pattern is
  for (e.g. two application components).
* Every other element drawn on the view is what the pattern adds. Its name can contain
  `{source}` and `{target}`, which are replaced by the ends' names (e.g.
  `{source} gateway` becomes `phone app gateway`). The same goes for its documentation
  and property values.
* Every relationship drawn on the view is added between the matching elements.
* Groups and notes are drawn too. Images and view references are left out.

Only what is drawn on the view counts. Elements and relationships of the patterns model
that are on no pattern view are ignored.

Keep the patterns model without images. Archi saves a model with images as an archive,
which the build can't read.

The build stops with a message when:

* the file is missing or is not an Archi model;
* the model has no views;
* two views have the same name (case ignored);
* a view doesn't have exactly one `{source}` and one `{target}`, or draws one of them twice.

## Applying a pattern

1. On a view, select one or more relationships (e.g. `phone app` → `demo`).
2. Right-click > Archi Toolbox > Apply pattern > *Phone to back-end*. The menu is shown
   when relationships are selected.

For each relationship:

* Its ends must have the types of `{source}` and `{target}`. Relationships that don't
  are left out, and the summary says so.
* Each element of the pattern is added to the model, unless the model already has an
  element of the same type and name (case and extra spaces ignored). In that case, that
  element is used. So an element with a fixed name (`WAF`) is shared by every
  application that goes through it. An element named after `{source}` or `{target}` is
  one per application.
* Each relationship of the pattern is added, unless the model already has one of the
  same type between the same elements.
* The relationship you selected stays as it is, in the model and on its view.

Everything is drawn on the view **technological view**, found by name (case ignored) or
created in the Views folder when the model has none. Each pattern is laid out as on its
pattern view, below what is already there. An element that is already on the view is not
drawn again: the new connections go to the one that is there.

At the end, the technological view opens and a summary lists what was added and what was
reused. It is one step: Edit > Undo reverts all of it.

## Example

The pattern view *Phone to back-end*:

```
[{source}] --flow--> [WAF (Node)] --flow--> [Reverse proxy (Node)] --flow--> [{target}]
[{source}] --association--> [Phone (Device)]
```

Applied to `phone app` → `demo`, the technological view gets:

```
phone app --flow--> WAF --flow--> Reverse proxy --flow--> demo
phone app --association--> Phone
```

Applied next to `tablet app` → `demo`, it adds only `tablet app`, with its links to the
same Phone and WAF. The WAF → Reverse proxy → demo relationships are already there, so
they are reused.
