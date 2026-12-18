# Publish HTML pages

Archi Toolbox > **Publish HTML pages** (in the menu bar, and on right-click on views and folders)
takes the [HTML page](../README.md) of each selected view through three steps, in git:

1. **Promote to central repo**: pushes the page to the central repository. State: `promoted`.
2. **Validate the diagrams**: checks the views against the [validation rules](rules.md) of their
   diagram type. With a broken rule of severity Error, nothing is pushed and the broken rules are
   listed, with their fixes. Otherwise the page is pushed again, as the view is now. State:
   `validated`. Warnings don't block; their number is shown.
3. **Promote to archived repo**: copies the page from the central repository to the archived one,
   exactly as it was validated. State: `archived`, in both repositories.

Select one or more ArchiMate views, or folders; otherwise the open view is used. Each step shows
the views, the repository and the branch, and asks before pushing.

A step runs only when the central repository says the one before is done, for every selected view;
otherwise the views that aren't ready are named and nothing is pushed. Promoting a view to the
central repository again sets it back to `promoted`: it must be validated again before it is archived.

## State

Each page is `<folder>/<model>/<view>-<id>.html`, with a `.json` file of the same name next to it:

```json
{
  "view": "Payments overview",
  "viewId": "id-0123456789abcdef0123456789abcdef",
  "model": "Payments",
  "page": "payments-overview-456789abcdef.html",
  "state": "validated",
  "promoted": "2026-12-18 10:02:11",
  "promotedBy": "alice",
  "validated": "2026-12-18 10:15:40",
  "validatedBy": "bob"
}
```

That file decides what may run next. The view in the model gets the same state in its
`publicationState` property, and its page in `publicationPage` (one undo step; save the model to
keep them). The properties are a copy for reading: changing them by hand doesn't change the state.
A renamed view keeps its page; a copy of a view gets its own.

## Configuration

`config/connectors/html-publication.json`:

```json
{
  "central": {
    "label": "Promote to central repo",
    "repository": "https://github.com/my-org/architecture-pages.git",
    "branch": "html-pages",
    "folder": "pages"
  },
  "validate": {
    "label": "Validate the diagrams"
  },
  "archive": {
    "label": "Promote to archived repo",
    "repository": "https://github.com/my-org/architecture-archive.git",
    "branch": "html-archive",
    "folder": "pages"
  }
}
```

* `label`: the step's text in the menu and its windows.
* `repository`: the https:// address of the git repository. Empty: the patterns repository
  (`repository` of `pattern-requests.json`).
* `branch` (default `html-pages` and `html-archive`): the branch the pages are committed to. It is
  created, with the pages alone, when missing. In the patterns repository it can't be the base or
  release branch, or start with `branchPrefix`.
* `folder` (default `pages`): the folder of the branch.

The two places must differ in repository, branch or folder.

**From the patterns repository.** The build also writes these settings into
`target/patterns-release/html-publication.xml`. Published on the release branch with the patterns
(see [Publishing patterns](patterns.md#publishing-patterns)), they reach every Archi with Sync
patterns and replace those built into the plugin: the texts and repositories can then change
without a new plugin.

The users need the right to push to both branches. Archi commits on top of what is there and never
overwrites what others pushed. The git sign-in is the one of
[Sync patterns](patterns.md#git-sign-in), asked once per host.

On/off: Preferences... > Features > Publish HTML pages.
