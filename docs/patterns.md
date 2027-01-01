# Patterns

There are two kinds of patterns:

* A **technical pattern** (`template` = `technical-pattern`) is the standard way one kind of
  application link is built in the technology layer. For example, a phone application
  calling a back-end application goes through the phone itself, a WAF and a reverse proxy.
  Everything this page calls a pattern, unless it says otherwise, is a technical pattern.
* An **application pattern** (`template` = `application-pattern`) is a standard way of
  building an application service, e.g. *Records retention* or *Event-driven integration*.
  Archi Toolbox > **Suggest application patterns...** compares application services with the
  application patterns' names and documentation, by meaning, and suggests the closest ones
  (see [pattern-suggestions.md](pattern-suggestions.md)).
  **Propose services...** (same menus) proposes them as the services of a business process's
  steps (see [propose-services.md](propose-services.md)).

Before 1.144.0 there was one kind, written `template` = `pattern`. Every build turns each
`template` = `pattern` of the patterns model into `template` = `technical-pattern`, in the
model file itself (the model before is kept as `patterns.archimate.before-pattern-kinds`,
the rest of the file is left as it is). Should the file not be writable, `pattern` is still
read as `technical-pattern`, with a build note.

Archi Toolbox > **Apply pattern** > *(technical pattern)* takes the relationships selected on a view
and draws each one's pattern on the view **technological view**.

A **technology stack** is the standard way one kind of application is deployed: e.g. an
anonymous Java application runs on its own server in the DMZ. Generate applies the
technology stacks when it builds the technical view (see
[Technology stacks](#technology-stacks)).

## The patterns model

The patterns are drawn in an ordinary Archi model. `config/model/patterns/patterns.json` names it:

```json
{
  "archimate.model": "patterns.archimate"
}
```

The path is relative to `config/model/` (an absolute path also works). The model is put
into the plugin when it is built, so rebuild and reinstall the plugin after changing it, or
publish it on the patterns repository's release branch so every Archi gets it without a new
plugin (see [Sync patterns](#sync-patterns)).
The sample is `sampleconfig/model/patterns/patterns.archimate`: open it in Archi to see how a
pattern is drawn.

If the model has an unresolved reference (something pointing to an id the model doesn't
have, e.g. after a hand edit or a merge), the build leaves what holds it out of the copy
put into the plugin, with what then points to that, and prints a `Note:` naming each one.
The templates still work; the model file itself is not changed, so fix it in Archi too.

**Each view with a `template` property is a template**, named after the view. The property
(select the view, Properties tab) says which kind:

* `technical-pattern`: a technical pattern, listed in the Apply pattern menu (in the model's
  order);
* `application-pattern`: an application pattern, suggested by Suggest application patterns
  (see [Application patterns](#application-patterns));
* `technology-stack`: a technology stack, applied by Generate (see
  [Technology stacks](#technology-stacks));
* `view`: a view template, the frame of the views New > (diagram type) creates
  (see [View templates](#view-templates));
* `rule`: a validation rule, checked by Archi Toolbox > Validate (see [rules.md](rules.md)).
  A view or grouping can become a rule with right-click > Rule properties....

A view without a `template` property is skipped, so the patterns model can hold drafts and
test views. The build names each view it skips.

**A folder can give its views their kind.** Give a folder of the Views folder the `template`
property (select the folder, Properties tab) and every view inside it, in its subfolders too,
that has no `template` property of its own is a template of that kind: put the application
patterns in a folder with `template` = `application-pattern` and new views drawn there need no
property. The nearest folder with the property counts; a view's own property always wins; a
view holding template groupings counts through its groupings only, as below. The build notes
which views each folder gives its kind to, warns when a folder's value is not one of the five
kinds (its views without their own are then skipped), and puts the property on each such view in the plugin's copy of the model (the model
file is not changed). Keep drafts in a folder without the property.

**The folder's other properties come too.** Such a view also takes every other property of the
folder (a rule folder's `severity` or `diagramType`, a stack folder's matching rules...), and
of each folder between it and that folder, the nearest folder's value winning for a key and the
view's own values always winning. A view with its own `template` of the same kind takes them
too; one with another kind takes none.

**New views and folders get them written in.** In Archi, a view or folder created (or pasted,
or moved) in such a folder, without its own `template`, gets the properties it takes from its
folders added to its Properties tab, each one it doesn't have yet. They are then its own: a
later change of the folder's values doesn't change them (edit them, or remove them to take the
folder's again). On/off: Preferences... > Features > Template kind.

**Right-click > Template.** On a view, a grouping (in the model tree or its figure) or a folder
of the template project, **Template** lists the kinds: Technical pattern, Application pattern,
Technology stack, View template (not for a grouping) and Validation rule. The kind every
selected item has is ticked (✓), or marked "(from folder)" when they take it from their
folder; choosing one sets the `template` property of all the selected items (one undo step),
and **None** removes it.

**Several patterns or stacks on one view: groupings.** Draw each one inside a Grouping
element (Other folder) and give the grouping the `template` property (`technical-pattern`,
`application-pattern` or `technology-stack`; select the grouping, Properties tab). Each such grouping is then a
template of its own:

* named after the grouping (names must differ across all templates, case ignored);
* made of what is inside the grouping, with its own `{source}` (and `{target}` for a
  pattern), checked as for a view;
* when applied, only what is inside is used, laid out as inside the grouping. The grouping
  itself is not added nor drawn, and relationships reaching outside it are ignored.

A view holding at least one such grouping counts only through its groupings: its own
`template` property is ignored, and so is what is outside the groupings. A grouping
without the property is skipped (the build names it). A grouping inside a template
grouping is part of it. View templates (`view`) are whole views only.

**Template properties wizard.** Instead of typing the properties, right-click the grouping
(on a view or in the model tree) > **Template properties...**. Choose Technology stack or
Pattern, and the name and rules:

* Technology stack: the element types it fits (`elementType`) and the properties the
  element must have (one `key = value` per line);
* Pattern (all optional): the relationship types (`connectionType`), what the source and
  the target must have (`source.<key>`, `target.<key>`) and what the relationship must
  have.

It opens with what the grouping has now, and warns when what it holds doesn't fit the
kind (no `{source}`, no `{target}` for a pattern). Save replaces the grouping's
properties (all of them are template properties) and its name, as one undo step.

On each pattern view:

* One element is named `{source}` and one `{target}`. They stand for the two ends of the
  relationship the pattern is applied to, and their types are the types the pattern is
  for (e.g. two application components).
* Every other element drawn on the view is what the pattern adds. Its name can contain
  `{source}` and `{target}`, which are replaced by the ends' names (e.g.
  `{source} gateway` becomes `phone app gateway`). The same goes for its documentation
  and property values.
* Properties on a pattern's `{source}` and `{target}` are **matching rules**: they say
  which source and which target the pattern fits (see Pattern matching rules below). They
  are never copied onto the relationship's ends: applying a pattern doesn't change the
  ends' properties.
* `{source.<property>}` and `{target.<property>}` are replaced by that property's value on
  the end (e.g. `{source.auid} database` becomes `A123 database` when the source has
  `auid = A123`); the key's case is ignored when no property has it exactly. When the end
  has no such property, the placeholder is left as written.
* `{source.cleanName}` and `{target.cleanName}` give the text between the end's name's
  first brackets (`DEMO-a021` for `(DEMO-a021) demo app`), or the whole name when it has
  none.
* Any of these placeholders can end with a **regex**, `:/regex/`: it gives the regex's
  first group, or the whole match when it has no group, and nothing when it doesn't match.
  E.g. `{source:/^\(([A-Za-z]{4})/} gateway` gives `DEMO gateway` for `(DEMO-a021) demo app`.
* Every relationship drawn on the view is added between the matching elements.
* Groups and notes are drawn too. Images and view references are left out.

Only what is drawn on the view counts. Elements and relationships of the patterns model
that are on no pattern view are ignored.

Keep the patterns model without images. Archi saves a model with images as an archive,
which the build can't read: it then prints a CONFIGURATION WARNING and builds the plugin
without patterns, technology stacks and view templates. To fix it, open the patterns model
in Archi, run Archi Toolbox > Remove images from project..., save it and build again.

The build stops with a message when:

* the file is missing or is not an Archi model;
* the model has no views;
* two templates (views or groupings) have the same name (case ignored).

A template with a mistake doesn't stop the build: it prints a CONFIGURATION WARNING naming
the template and the mistake, and leaves it out of the plugin until it is fixed. That is when:

* a pattern view doesn't have exactly one element named `{source}`, has no `{target}` (or
  several), mixes `{target}` with numbered targets, has numbered targets that are not
  `{target1}` to `{targetN}` (N at least 2) each once, or draws a target more than once
  (`{source}` can be drawn several times, see [Several targets, and the source drawn
  twice](#several-targets-and-the-source-drawn-twice));
* a technology stack view doesn't have exactly one element named `{source}` and no
  `{target}`, its `{source}` has no properties, or it has no matching rules (a
  technology stack in a folder with `template` = `technology-stack` still needs its own
  rules, or the folder's);
* a view template has no `diagramType` property, one that is not a diagram type of
  `diagram-types.json`, a `{source}` or `{target}`, or shares its diagram type with
  another view template;
* a validation rule has a mistake (see [rules.md](rules.md)).

### Several targets, and the source drawn twice

**Several targets.** A technical pattern can link one source to several targets at once: name
them `{target1}`, `{target2}`... instead of `{target}` (each its own element, of its own type,
drawn once). It is applied to as many relationships from one source, one to each target, e.g.
an application component's flow to its database (`{target1}`, a Node) and to its message
broker (`{target2}`, System Software), with a WAF in front of the database only.

* `{target1}`, `{target1.cleanName}`, `{target2.<property>}`... work in names, documentation
  and property values, as `{target}` does.
* Matching rules: the properties of `{target1}` are rules for the relationship to `{target1}`;
  on the view (or grouping), `target1.<property>` is a rule for that target only, and
  `target.<property>` one for every target. `connectionType`, `source.<property>` and the
  relationship's own rules (e.g. `protocol`) hold for each of the relationships.
* Generate (`applyPatterns`) tries the patterns with several targets **first**: for each
  source, the one whose every target has a relationship from it on the new view that fits
  (the most targets first; when several with as many targets fit, it asks which, None
  falling back to the others). The relationships a pattern takes are not matched again: the
  **single-target patterns are then tried on the relationships left**, as before. A source
  whose relationships don't cover every target of a pattern gets the single-target patterns
  only.
* Apply pattern by hand: select, for each source, a relationship to each target; they are
  matched by type (the first that fits each target, in order). A relationship left over is
  listed as not used; a source missing a target is skipped, saying which ones the pattern needs.
* Search patterns... lists such a pattern with its targets (`Node ({target1}), System
  Software ({target2})`), and Apply template asks for each of them.

**The source drawn twice.** A pattern (or technology stack) can draw `{source}` more than once:
the same element, shown several times, each figure with **its own label** (Archi's Label tab,
e.g. `${name} (front)` and `${name} (back)`), linked to different parts of the pattern. When it
is applied:

* the **first** `{source}` figure (top-most, then left-most) is the source's own figure: the
  one already on the view (Generate, and Apply pattern when it is drawn there) is used, and
  gets that figure's label unless it has one of its own; for a technology stack, the source's
  figure moves there as before;
* each **other** `{source}` figure is drawn as a new figure of the same element, with its own
  label, and the template's connections from it go to it;
* a relationship whose connection, on the template, starts from another `{source}` figure:
  Generate takes its connection from the source's own figure off the new view (it is drawn
  from the other figure instead), as when the pattern goes another way.

**Patterns linked to an application.** A technical pattern or technology stack made for one
application names its source after the application, in braces: `{CRM}` or `{appl-oppo}` instead
of `{source}`. The name must be an application of the applications CSV, its `appName` or its
`shortAppName` (case and extra spaces ignored; see [find-my-application.md](find-my-application.md));
any other name in braces is an ordinary element, and the template then has no source. The older
`{source="CRM"}` is still read. It is still the source, everywhere `{source}` is (the build, Apply
pattern, Generate, Manage patterns), and the build writes `application="CRM"` on it in
`patterns.xml`. Right-click the application component CRM (case and extra spaces ignored) >
**Linked patterns...** lists the patterns and stacks linked to it, and Apply pattern draws one on
the active view with CRM as its source, asking each target (an element the source is already
related to is offered first; type a name to create one). See
[find-my-application.md](find-my-application.md#linked-patterns).

A view or grouping whose `template` property is not `technical-pattern`,
`application-pattern`, `technology-stack`, `view` (views only) or `rule` (or the older
`pattern`), or that has it twice, doesn't stop the build: it prints a CONFIGURATION WARNING
naming it and its value, and leaves it out of the plugin. The same goes for a folder with such
a value: the views inside it without their own `template` are left out, and the warning names
them.

## Template status

Each template (view or grouping) can have a `status` property, one of: `invalid`, `new`,
`ready for review`, `validated`, `published`. Set it with right-click > **Template status**
(several selected at once), or in Rules & patterns (menu bar) > Manage patterns...
(with Admin ticked in Preferences > Release)

* **invalid** and **new** templates are not built into the plugin: the build notes each one it
  leaves out. Ready for review, validated and published ones are built.
* A template without a status counts as published (the templates made before statuses).
* A new template view starts as `new` (Create new template view, a new view in a folder with
  a `template`, a pattern request): set it to ready for review or published to build it.
* The status is never a matching rule (a technology stack's `Status` property is not a
  condition on elements), and folders don't pass it on to their views.
* An unknown value prints a CONFIGURATION WARNING and leaves the template out.

## The patterns project in the Rules & patterns menu

The **Rules & patterns** menu of Archi's menu bar also views and manages the patterns
project (the model saved as `patterns.archimate`; when it isn't open, the one of the build's
config folder is opened):

* **Sync patterns**: gets the latest patterns from the release branch (see
  [Sync patterns](#sync-patterns)); the same as the toolbar button.
* **Manage patterns...** (only with Admin ticked in Preferences > Release): every template with its kind, status, folder and the problems the
  build would skip it for (no `{source}`, no matching rules, an unknown status...). Filter by
  status (or "Not built"), kind and text. The selected template's picture shows on the right,
  with its properties, those it takes from its folder, the properties of its `{source}` and
  `{target}`, and its documentation shown as Markdown (a pattern request's description, for
  reviewers). **Set status** changes the selected templates (one undo
  step), **Mark problems invalid** sets every template with a problem to `invalid`, **Open
  view** (or a double-click) opens it.
* **Ongoing requests...**: the pattern requests waiting on the server (see below).
* **Request new pattern / technology stack** and **Submit pattern request...**: see below.
* **Patterns repository sign-in...**: replaces the git sign-in kept for the patterns repository
  (see [Git sign-in](#git-sign-in)).

**Open patterns project** is in the **Archi Toolbox vX.Y.Z** menu.

## Pattern requests

Anyone can ask for a new pattern or technology stack from their own model: Rules & patterns
(menu bar), or right-click > Archi Toolbox > **Request new pattern / technology stack** > Technical pattern...,
Application pattern... or Technology stack.... It draws, in Views > Pattern requests, a view
with the template's properties (`template`, `status` = new, its matching rules), the
request's (`patternRequest` = when, `requestedBy`), the starting content of such a template
and short notes saying what to fill in.

Right-click the view (or several request views at once) > **Submit pattern request...**:

1. **Describe each request.** The Markdown editor opens on each request in turn (Next, then Save
   and continue for the last one), with a description to fill in: the kind's template of
   `config/model/patterns/pattern-request-templates/` (`technical-pattern.md`, `application-pattern.md`,
   `technology-stack.md`), where `{name}`, `{kind}`, `{requestedBy}`, `{requested}` and
   `{description}` (the view's documentation so far) are filled in. One description per pattern
   or technology stack. It is saved as the view's documentation (one undo step), so a second
   submit starts from it. A description still as the template asks whether to edit it first.
2. **Choose the branch** (`pattern-request/<name>-<date>`, or `<first name>-and-N-more-<date>`
   for several requests; you can change it, but it must start with `branchPrefix` and be new:
   requests never go to the base or release branch).
3. **Push.** The requests go to a new branch of the git repository of
   `config/connectors/pattern-requests.json`, with the git sign-in kept for it (asked the first
   time, see [Git sign-in](#git-sign-in)):

```json
{
  "repository": "https://github.com/my-org/patterns.git",
  "baseBranch": "main",
  "branchPrefix": "pattern-request/",
  "folder": "pattern-requests",
  "releaseBranch": "release",
  "releaseFolder": "plugin-patterns",
  "checkAtStartup": true
}
```

The same file is the git configuration of [Sync patterns](#sync-patterns) (`releaseBranch`,
`releaseFolder`, `checkAtStartup`): one repository, one sign-in.

**Protected branches.** Archi only reads `baseBranch` and `releaseBranch`, and only pushes new
branches starting with `branchPrefix`, so the base and release branches can be protected on the
git server (only reviewers merge into them): users then need no more than the right to create
branches. Neither may start with `branchPrefix` (the build refuses it). When the server refuses
a request branch (a protection rule, an account without the right to push), Submit says so.

Each request gets its own folder on the branch, `pattern-requests/<branch name>/<name>/`, with
`<name>.archimate` (a model with the view alone, its elements, relationships and notes),
`<name>.md` (its description) and a `request.json` (name, kind, who asked, when, the
description and the names of the two files). Each view then gets `requestBranch` = the branch.
Without a `repository`, requests can be drawn but not submitted.

Rules & patterns > **Ongoing requests...** lists, as soon as it opens, the requests of the
branches starting with the prefix (a branch merged and deleted is no longer listed; a branch
holds one or several requests; those sent before 1.155.0, with their files at the top of the
branch's folder, are listed too), with each request's name, kind, who asked and when. The
selected request's description shows below as Markdown, for the reviewers. **Open in Archi**
downloads its `.archimate` and opens it, to copy the view into the patterns project; **Copy
branch name**; **Refresh**.

### Git sign-in

Sync patterns, Submit pattern request and Ongoing requests sign in to the patterns repository
with a username and password or personal access token, **asked once**: the first time it is
needed (when Archi first starts with the plugin, for Sync patterns). Once the server accepts it,
it is kept, encrypted, in Archi's secure storage (Eclipse Secure Storage: the macOS Keychain,
your Windows account, or a master password on Linux), one per host, and used without asking.

When the server refuses it (the password or token **expired or was changed**), it is forgotten
and the sign-in is asked again, saying why. Rules & patterns > **Patterns repository
sign-in...** replaces it at any time; Archi's Preferences > General > Security > Secure Storage
lists and deletes it. A repository anyone may read is read without asking. Without secure
storage the sign-in is kept until Archi closes.

Load file from git keeps its own **Remember password** box (any repository): it uses the same
storage, so a host signed in once is filled in there too.

## Sync patterns

The patterns can come from git instead of the plugin itself: the plugin downloads those
published on the **release** branch of the patterns repository, keeps them in Archi's settings
(the workspace's `.metadata/.plugins/com.pixlabs.archi.enterprisetoolkit/patterns`), and uses
them in place of those it was built with: technical and application patterns, technology stacks,
view templates and validation rules. They are kept across restarts, and used without a network.

* **When Archi starts**, it looks for newer patterns **in the background**: when the branch has
  a new commit, its patterns are downloaded and used at once; when nothing changed, nothing is
  downloaded. A failure at startup (no network, VPN off) is only noted in the button's tooltip
  and Archi's log.
* The **Sync patterns** button in Archi's toolbar does the same now, and says how it went. A
  small bar next to it shows how far a sync is. Its tooltip says where the patterns in use come
  from (`release @ <commit>`, when they were synced, the plugin version that built them) and how
  the last sync went. Also in Rules & patterns > Sync patterns.
* Downloaded patterns that can't be read (no `patterns.xml`, a broken file) are not used: the
  patterns in use are kept and the sync says why.

They come from the repository of `config/connectors/pattern-requests.json` (see [Pattern
requests](#pattern-requests)), with the same git sign-in:

* `releaseBranch` (default `release`): the branch holding the published patterns. Archi only
  reads it, so it can be protected.
* `releaseFolder` (default `plugin-patterns`): the folder of that branch holding them.
* `checkAtStartup` (default `true`): whether Archi looks for newer patterns when it starts.

Without a `repository`, the plugin uses the patterns it was built with.

On/off: Preferences... > Features > Sync patterns (it hides the button and the menu item and
stops the check at startup).

### Publishing patterns

The release branch holds what the build makes of the patterns model, not the model as drawn:
every build writes it into `target/patterns-release/`:

* `patterns.xml` (the list of templates), `patterns.archimate` (the checked copy of the
  model), `rules.json` (the validation rules);
* `applications.xml` (the applications of Application referential, from the applications CSV: see
  [find-my-application.md](find-my-application.md#syncing-the-applications));
* `html-publication.xml` (the settings of Publish HTML pages: see [html-pages.md](html-pages.md));
* `release.json` (the plugin version that built them, and when).

To publish: build the plugin with the patterns model to publish, then commit those six files
into the `releaseFolder` of the release branch and push. Build with
`-Dpatterns.release.dir=<that folder of a clone of the release branch>` to have the build
write them there directly. Patterns built by a newer plugin than the one running are still used,
with a note to update the plugin.

## Creating a template view

Open the patterns model in Archi (the template project: the menu shows only for a model
saved as `patterns.archimate`) and right-click the model, the Views folder or anything in
it in the Models tree: **Create new template view**.

* **Technical pattern...**: asks the name, the `{source}` type, the `{target}` type and the
  relationship between them (only the ones ArchiMate allows, Flow and Serving first). The
  new view has `template = technical-pattern`, `{source}` and `{target}` side by side and the
  relationship: draw what goes between them. For several targets, rename `{target}` to `{target1}` and
  add `{target2}`...
* **Application pattern...**: asks the name. The new view has `template =
  application-pattern`, a `{source}` application service (the service the pattern is
  suggested for) and documentation to replace with what the pattern is: Suggest application
  patterns matches services against the name and that documentation.
* **Technology stack...**: asks the name, the element types it fits (one or several) and
  the properties those elements must have (`key = value`, one per line, optional). The new
  view has `template = technology-stack` and its matching rules as properties
  (`elementType` and each `key = value`), and `{source}` (of the first type) inside a
  `{source} server` node (which realizes it) inside a `Networking zone`: rename the zone
  (e.g. DMZ) and the node, and add the rest of the stack.
* **View template > (diagram type)**: asks the name (default "<type> frame"). The new view
  has `template = view` and the `diagramType`, and is empty: draw the frame. A diagram type
  that already has a view template offers to open it instead.
* **Validation rule...**: the rule's window: its name, severity, diagram types, what
  breaks it (a connection between two types, an element that lacks something, or too many
  or too few elements on a view), its fix, documentation and links. The new view has
  `template = rule` and the rule's properties, with `{source}` in green and `{target}` and
  the relationship in red. See [rules.md](rules.md).

Names must differ from the other templates (case ignored). The view goes in the selected
views folder (else the Views folder), its documentation says what to do next, it opens,
and it is one undo step. Save the model in `config/model/` and rebuild the plugin to use it.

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
* The relationship you selected stays as it is, in the model and on its view. Except when
  the pattern draws a connection between `{source}` and `{target}`: its properties are copied
  onto the relationship between the two elements (added when missing, the value replaced when
  it differs).

Everything is drawn on the view **technological view**, found by name (case ignored) or
created in the Views folder when the model has none. Each pattern is laid out as on its
pattern view, below what is already there. An element that is already on the view is not
drawn again: the new connections go to the one that is there.

At the end, the technological view opens and a summary lists what was added and what was
reused. It is one step: Edit > Undo reverts all of it.

### Pattern matching rules (Generate)

A generate rule with `"applyPatterns": true` (see `generate.md`) applies patterns by itself,
after the technology stacks, to the relationships drawn on the new view. Only patterns with
matching rules take part, so a pattern without any stays one you apply by hand.

A pattern is two elements linked by a relationship. A relationship on the new view fits a
pattern when its type and its own properties match the rules of the pattern's view (or
grouping), its source matches what `{source}` has, and its target what `{target}` has:

* every property of `{source}` on the pattern is a property the relationship's source must
  have, e.g. `{source}` with `technology-stack = java`;
* every property of `{target}` is one the relationship's target must have, e.g. `{target}`
  with `technology-stack = postgres`;
* the view's (or grouping's) properties, besides `template`:

| Property | Meaning |
|---|---|
| `connectionType` | The relationship types it fits, comma-separated, e.g. `flow, serving`. |
| `source.<property>` | Also a property the source must have (as on `{source}`), e.g. `source.access-channel` = `customer`. |
| `target.<property>` | Also a property the target must have (as on `{target}`), e.g. `target.technology-stack` = `postgres`. |
| any other property | A property the relationship itself must have, e.g. `protocol` = `REST, gRPC` fits a connection whose Protocol is REST. |

A relationship fits when its ends have the `{source}` and `{target}` types and every rule
holds: values ignore case, the technology stack key however it is written (`Technology
stack`, `technology-stack`), a comma list means any of them (`customer, employee`), and
access channel specifications work as in the stacks (`customer` fits `customer.app`).
`default` in a rule's list fits when the property isn't given (missing or empty):
`protocol = REST, default` fits connections over REST and those with no protocol.

When several patterns fit one relationship, Generate asks which one to apply (or None),
the one with the most rules being the default. The pattern's other elements are drawn
below what the view holds and linked to the figures of the source and target already on
the view, which stay where they are (inside their stacks); an element already drawn on the
view is reused. Elements and relationships are reused from the model by type and name, as
when you apply a pattern by hand. When the pattern draws no connection straight between
`{source}` and `{target}` (it goes through a WAF, a gateway...), the pattern replaces the
link: the relationship's connection is taken off the new view (the relationship stays in
the model, and the source view keeps it); the report says so. All of it is part of the
Generate step.

## Search patterns window

Rules & patterns (menu bar) > **Search patterns...** lists the technical patterns, technology
stacks and application patterns the plugin uses: those built into it, or those Sync patterns
downloaded. It never reads an open patterns project (Manage patterns... does).

* Filter by kind, and search in the name, element types and properties.
* The selected pattern's picture, what it is matched on and its documentation show on the
  right (see [What a pattern is matched on](#what-a-pattern-is-matched-on)).
* With an application component selected, **Only linked to (its name)** lists the patterns linked
  to it alone; it is ticked when there are some. Apply template then uses the component as the
  source, as Linked patterns... does.
* Application patterns are only shown: the buttons are for the two other kinds.

Select one, with a view open, and press:

* **Import source element** (Technology stacks only): a new element that fits the stack's
  matching rules, nothing else: its type (asked when the stack fits several) and each rule
  as a property (a rule listing several values, e.g. `access-channel = customer, employee`,
  gets the one picked, the first by default). A small window asks its name; it is added to
  the model and drawn on the open view, below what it holds, and selected.
* **Import template** (Technology stacks only): the template pasted onto the open view as
  it is drawn, below what the view holds, with nothing filled: `{source}`, and every element
  whose name holds a placeholder, is a new element named as in the template (rename it
  afterwards); the other elements are the model's elements of the same type and name, or
  new ones.
* **Apply template** (or double-click): for a technology stack, a small window lists the
  elements drawn on the open view of a type the stack fits and asks which one the stack is
  applied to (it is `{source}`); with none, it says so. For a pattern, a small window asks
  which element is `{source}` and `{target}`: one of the model's elements of that type
  (those on the view first), or a typed name to create one.
* **Close** closes the window.

Apply template then pastes the template onto the open view as it is drawn, below what
the view holds:

* `{source}` and `{target}` are those elements, and get the template's properties on them
  (added, or the value replaced when it differs);
* the other elements are the model's elements of the same type and name, or new ones;
  placeholders (`{source}`, `{source.cleanName}`, `{source.<property>}`, with a regex) are
  filled;
* each relationship is the model's one of that type between the two elements, or a new one.

A message lists what was created; Edit > Undo removes all of it.

### What a pattern is matched on

The box under the picture, in Search patterns and Manage patterns, shows each value as a chip:
violet for an element or relationship type (or an element), green for a property's value,
dashed when nothing is asked for (**any**). A list has one chip per value; `default` is *or not
set*. The tooltip of a label is the property's own name. The **Documentation**
under it has the same look; both follow Archi's light or dark theme.

* **Technology stack**: the types it applies to, then the properties an element must have.
  **Sets ...** are the properties of `{source}`, given to the element the stack is applied to.
* **Technical pattern**: **Source** → **Connection** → **Target** (one box per target), each
  with its type and the properties it must have.
* **Application pattern**: the service it applies to, its access channel, the components
  realizing it and the first sentence of its documentation.
* **View template** or **rule** (Manage patterns only): its properties.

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

## Technology stacks

A technology stack view (`template` = `technology-stack`) is drawn like a pattern, with
one element named `{source}` and none named `{target}`:

* The **matching rules** are the view's own properties (the grouping's, for a stack held
  by a grouping), besides `template`:
  * `elementType`: the element types the stack fits, separated by commas, written as in
    the config files (`application-component, node`; `ApplicationComponent` or
    `Application Component` work too). Without it, the stack fits `{source}`'s type.
  * any other `key = value`: a property the element must have.

  An element fits when it is of one of the types and has every property, the names and
  values compared ignoring case. A value listing several items (`customer, anonymous`)
  fits when one of them matches. A rule's value can be a comma-separated list too, meaning
  any of them: `access-channel = customer, employee` fits an element with customer or
  employee. `default` in the list fits an element that doesn't have the property (missing
  or empty): `technology-stack = java, default` fits Java elements and those with no
  technology stack, so the stack is applied by default; Import source element never sets
  `default` (a rule that is only `default` sets nothing). The element's other properties
  don't matter. At least
  one rule is needed. The rules are only the view's or grouping's properties:
  `{source}`'s own properties are not rules, they are copied (see below).
* `{source}`'s **properties** are copied onto each element the stack is applied to: added
  when the element doesn't have them, the value replaced when it has another one.
  `{source.<property>}` placeholders in the values are filled first.
* Every other element and relationship drawn on the view is what the stack adds, as for a
  pattern: `{source}` in names, documentation and property values is replaced by the
  element's name (and `{source.<property>}` by its property's value), and the model's element of the same type and name is used when there is
  one (so a fixed `DMZ` is shared, a `{source} server` is one per application).
* `{source}` can be drawn inside other elements (a node, a networking zone): the
  element is moved inside them on the generated view.

The sample *Java anonymous*:

```
view properties: template = technology-stack, elementType = application-component,
                 access-channel = anonymous, technology-stack = java
[DMZ (Communication network)
   [{source} server (Node)
      [{source}]
   ]  --realization--> {source}
]
```

### The sample stacks and patterns

The sample patterns model has ten technology stacks (Views > Technology stacks) and ten technical
patterns (Views > Technical patterns). They are made-up examples to adapt.

Each stack draws `{source}` in a micro-segmented zone of its own, `{source} zone`, inside a landing
zone. What is shared (container platform, scheduler...) is in the landing zone, next to the zones.

| `technology-stack` | Fits | Landing zone |
|---|---|---|
| `relational-database`, `no-sql-database`, `redis`, `object-storage` | data object | Data |
| `java-internal-framework`, `python-service`, `batch` | application component | Application |
| `COTS` | application component | Vendor products |
| `kafka` | application component | Integration |
| `single-page-app` | application component | Edge |

| Technical pattern | Fits a relationship with |
|---|---|
| HTTPS with mutual authentication | `Protocol` = `HTTPS/MA` or `mTLS` |
| API gateway at the zone edge | `Protocol` = `REST` |
| gRPC over service mesh | `Protocol` = `gRPC` |
| Managed file transfer | `Protocol` = `SFTP` |
| Browser to back end | `Protocol` = `HTTPS`, from a `single-page-app` |
| Publish to Kafka | `Protocol` = `Kafka`, to `kafka` |
| Consume from Kafka | `Protocol` = `Kafka`, from `kafka` |
| Relational database access | `Protocol` = `JDBC`, to a `relational-database` |
| NoSQL database access | a `no-sql-database` as target |
| Redis cache access | `redis` as target |

The first seven are between two application components, the last three from an application
component to a data object. Patterns draw in the same `{source} zone` and `{target} zone` as the
stacks: run Prettify diagram after Generate to merge them into one figure each.

### When the technical view is generated

A generate rule with `"applyTechnologyStacks": true` (the sample
`Application to technical.json` has it) applies the technology stacks to the elements of
the new view they fit (see `generate.md`):

* Each stack is drawn as a block below the view's figures, laid out as on its view, with
  the element's figure moved to where `{source}` is. Its connections stay.
* When several stacks fit one element, Generate asks which one to apply (or None). The
  one with the most properties is the default button.
* Each stack draws its own networking zone, so a zone shared by several applications is
  drawn several times. When stacks were applied, Generate then offers to run
  **Prettify diagram** (Archi Toolbox > Prettify diagram on any view) on the new view. Any
  element holding others that is drawn more than once (a networking zone, a node, a
  grouping...) becomes one figure holding everything; elements drawn twice with nothing
  inside are left alone. Then the whole view is laid out: linked figures close by, in rows
  following the ArchiMate layers, with as few crossing connections as it can, each element
  sized to show its name (never below Archi's default size), and every figure holding others
  (the zone's grouping, a node) sized to fit what it holds. The layout is kept about the
  screen's shape: each ArchiMate layer gets rows of its own (all the applications above all
  the technology), a row too long for that shape is split into a new row below, and figures
  nested in different networks or nodes (software talking to software in another server)
  are kept close without making a long chain of their containers, so a network holding many
  nodes lays them out as a grid.

What the stacks add to the model is part of the Generate step: Edit > Undo removes it with
the view. Prettify diagram is a step of its own.

## View templates

A view template (`template` = `view`) also has a `diagramType` property: one of the
diagram types of `config/model/views/diagram-types.json` (see `generate.md`). There is at most
one per diagram type. It is drawn as the view should start: e.g. the Internet, the DMZ and
the LAN side by side, a legend note, groups for the layers.

A view New > (diagram type) creates in the Views folder gets the template's figures, at the
same places and with the same look (Generate does not use view templates):

* Each element on the template is the model's element of the same type and name (case and
  extra spaces ignored), or a new one. So a fixed `DMZ` is the model's DMZ.
* An element the new view already shows is not drawn again when the template draws it
  with nothing inside: the template's connections go to the figure already there.
* Each relationship drawn on the template is the model's one of the same type between the
  two elements, or a new one. Groups and notes are copied; images and view references are
  left out.

It is part of the New step: Edit > Undo removes it with the view.

The template also frames views created by hand: in the model tree, right-click the Views
folder (or a folder or view in it) > **New** lists the diagram types after Archi's own
entries. Each creates a view named after the type (its name edited in place, as Archi's
New > ArchiMate View does), with its `diagramType` property and the type's view template
drawn on it, in that folder. A type without a view template gives an empty view with the
property. Edit > Undo removes the view and the elements its frame created.

The sample *Technical frame* (diagram type Technical Architecture Diagram) draws a note and
the Internet, DMZ and LAN networks, linked by associations.

## Application patterns

An application pattern (`template` = `application-pattern`) is a view, or a grouping, of the
patterns model. What counts is its **name**, its **documentation** and, when it
has one, its **access channel**: describe in plain
words what the pattern is for and how it works, with the words architects use for such
services. What is drawn on it (e.g. `{source}`, the application service, realized by the
components of the pattern) is only there for the reader. An `access-channel` property on the
view or grouping (e.g. `access-channel = customer, employee`) keeps the pattern for services of
one of these channels: see
[pattern-suggestions.md](pattern-suggestions.md#access-channel). The build checks nothing else and
notes an application pattern without documentation. The sample patterns model has ten, in
the Views > Application patterns folder.

Suggest application patterns uses them: see [pattern-suggestions.md](pattern-suggestions.md).

They are also **applied**, by Generate (a `connect` entry with `applicationPatterns`, see
[generate.md](generate.md#application-patterns-in-connect)) and by Accept in Suggest
application patterns opened on a view. Then what is drawn counts too: `{source}` is the
application service, and every other element and relationship drawn on the pattern is added
(found by type and name, `{source}` in names, documentation and properties replaced by the
service's name), as for a technology stack. The elements realizing `{source}` are the
pattern's applications: a service connected to the matched one gets its own applications
linked to them. Draw the pattern's applications realizing `{source}`, as the samples do.
