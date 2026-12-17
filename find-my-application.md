# Find my application

Archi Toolbox (menu bar) > **Find my application...** finds an application by what it does.
You type a need, such as *keep customer contracts and sign them online*, and it lists the
applications whose name and definition are closest in meaning. It uses the matching of
[Suggest application patterns](pattern-suggestions.md#how-it-matches): stemming, the synonym
and stop-word lists, TF-IDF and cosine similarity. Nothing in the model is changed.

## The applications CSV

The applications are a CSV file built into the plugin:

* `config/model/applications.csv` by default (a sample is in `sampleconfig/model/`);
* or any CSV, with `mvn package -Dapplications.file=<path to the CSV>`.

Its first line names the columns. Two columns are needed, and one more is optional:

| Column | What it holds |
| --- | --- |
| `name` | the application's name, as in the model (e.g. `CRM`) |
| `definition` | what the application does, matched with the name |
| `backstage` (optional) | its Backstage reference, e.g. `component:default/crm` |

Any other column (`owner`, `domain`...) is kept and shown with the application. Values can
be quoted (`"..."`, with `""` for a quote) to hold the separator or line breaks. A UTF-8 file
saved by Excel (`;` as separator, with a byte order mark) works as it is.

`config/model/find-my-application.json` sets how the CSV is read:

```json
{
  "nameColumn": "name",
  "definitionColumn": "definition",
  "backstageColumn": "backstage",
  "separator": "auto",
  "suggestions": 10,
  "minScore": 0.05
}
```

* `nameColumn`, `definitionColumn`, `backstageColumn`: the columns' names (case and extra spaces
  ignored);
* `separator`: `","`, `";"`, `"tab"`, or `"auto"` (the most frequent of them in the first
  line);
* `suggestions`: how many applications are listed; `minScore`: the lowest score listed (0 to 1).

The build stops when the name or definition column is missing. It warns, and leaves the row
out, when a row has no name or repeats a name (case and extra spaces ignored). Without a CSV,
the plugin is built with no applications, and a note says so.

## The window

* **What should the application do?**: the applications are ranked as you type, best first, with
  a **score** from 0 to 1, the **matched terms** (as in Suggest application patterns:
  `archive (archiving ~ retention)`), and **In the model** when the open model has an
  application component of that name. When nothing is typed, every application is listed by
  name. The status line names the words no application has.
* The pane on the right shows the selected application's definition, its other columns, its
  Backstage reference, and how the score was made.
* **Look up in Backstage** (or double-click): see [below](#look-up-in-backstage).
* **Linked patterns...**: the patterns linked to the application (see
  [Linked patterns](#linked-patterns)).
* **Refresh** reads the synonym and stop-word lists again (Preferences > Pattern matching edits
  them).

## Look up in Backstage

This button calls the Backstage of the repository connector. The Backstage's address and its
headers come from `config/connectors/repository-connector.json`. It shows the answer:

* the address called and the HTTP status;
* **Entities**: each entity found (name, title, kind, type, lifecycle, owner, system), and for
  the selected one its description, tags, APIs, dependencies and Backstage page;
* **Backstage's answer**: the raw answer, with its JSON indented.

**Open in Backstage** opens the entity's page. **Import into model** brings it into the active
view's model and draws it on that view, as Backstage catalog... does (one Edit > Undo step).
**Look up again** calls Backstage again. Only GET calls are made.

Where to look is set in `config/connectors/application-lookup.json`:

```json
{
  "path": "api/catalog/entities/by-query?filter=kind={kind},spec.type={componentType},metadata.name={name}",
  "kind": "component",
  "componentType": "service"
}
```

* `path`: the address after the Backstage's URL. Its placeholders are filled in, URL-encoded:
  * `{kind}` and `{componentType}`: the two settings below;
  * `{name}`: the application as a Backstage name, so `Customer Portal` becomes
    `customer-portal`;
  * `{title}`: the name as written;
  * `{namespace}`: `default`.

  A filter left without a value is dropped. For example, `spec.type=` is dropped when
  `componentType` is empty.
* `kind`: the entity kind, `component` by default.
* `componentType`: the Component's `spec.type`, e.g. `service`, `website` or `library`. Leave it
  empty for any type. Entities of another type are still shown, and the status line counts them.

An application with a `backstage` reference in the CSV is read by that reference instead
(`api/catalog/entities/by-name/<kind>/<namespace>/<name>`).

## Linked patterns

A technical pattern or technology stack is **linked to an application** when its source, on the
patterns model, is named `{source="<application>"}`. For example, `{source="CRM"}` is a pattern
for the application component CRM. It is still the pattern's source everywhere (see
[patterns.md](patterns.md)).

Right-click an application component (on a view or in the model tree) > **Linked
patterns...** lists the patterns and stacks linked to it, by name (case and extra spaces
ignored). For each one the window shows its kind, its source's type, its targets, a preview and
its documentation. When nothing is linked, it says which applications have linked patterns.
Find my application's **Linked patterns...** opens the same window for the selected
application.

**Apply pattern** (or double-click) draws the selected one on the view that was active when the
window opened, with the application as `{source}`:

* a technical pattern first asks for each target, `{target}` or `{target1}`, `{target2}`...
  Each list holds the model's elements of the target's type, those on the view first. An element
  the application already has a relationship to is filled in. Type a name that isn't there to
  create the element;
* a technology stack is drawn around the application;
* the application is the right-clicked component. From Find my application, it is the model's
  application component of that name, or a new one when there is none;
* the pattern's other elements and relationships are the model's own when they exist, otherwise
  they are created, as in Apply template. It is one Edit > Undo step, and a message lists what
  was created.

Both features can be switched off in Preferences > Features (Find my application, Linked
patterns).
