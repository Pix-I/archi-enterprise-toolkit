# Application referential

Advanced search (menu bar) > **Application referential...** finds an application by its name
or by what it does. Type a name, even a part of it, such as *CRM* or *Cust*, or a need, such as
*keep customer contracts and sign them online*: it lists the applications with that name, then
those whose name and definition are closest in meaning. For the meaning, it uses the matching of
[Suggest application patterns](pattern-suggestions.md#how-it-matches): stemming, the synonym
and stop-word lists, TF-IDF and cosine similarity. Nothing in the model is changed.

## The applications CSV

The applications are a CSV file:

* `config/model/applications/applications.csv` by default (a sample is in `sampleconfig/model/`);
* or any CSV, with `mvn package -Dapplications.file=<path to the CSV>`.

Its first line names the columns:

```
shortAppName,appName,appId,category,status,shortDescription,fullDescription
CRM,Customer Relationship Management,APP-001,Sales,Live,"Customers, contacts and sales.","Keeps the customers, ..."
```

| Column | What it holds |
| --- | --- |
| `appName` | the application's name, as its application component in the model (needed) |
| `shortAppName` | its short name or acronym (e.g. `CRM`) |
| `appId` | its identifier |
| `category`, `status` | shown in the list and the details |
| `shortDescription` | what it does, in a line |
| `fullDescription` | what it does, in full |

The name, short name and both descriptions are matched against what you type. The CSV needs
`appName` and one of the descriptions; a column it lacks is empty, with a note in the build. A
`backstage` column (e.g. `component:default/crm`) is optional, and any other column is kept and
shown with the application. Values can be quoted (`"..."`, with `""` for a quote) to hold the
separator or line breaks. A UTF-8 file saved by Excel (`;` as separator, with a byte order mark)
works as it is.

`config/model/applications/find-my-application.json` says which column holds what, and how the CSV is read:

```json
{
  "columns": {
    "name": "appName",
    "shortName": "shortAppName",
    "id": "appId",
    "category": "category",
    "status": "status",
    "shortDescription": "shortDescription",
    "fullDescription": "fullDescription"
  },
  "separator": "auto",
  "suggestions": 10,
  "minScore": 0.05
}
```

* `columns`: the CSV's column for each of `name`, `shortName`, `id`, `category`, `status`,
  `shortDescription`, `fullDescription` and `backstage` (case and extra spaces ignored; the
  values above are the defaults);
* `separator`: `","`, `";"`, `"tab"`, or `"auto"` (the most frequent of them in the first
  line);
* `suggestions`: how many applications are listed; `minScore`: the lowest score by meaning
  listed (0 to 1), which applications found by name don't need.

The build stops when the name column, or both description columns, are missing. It warns, and
leaves the row out, when a row has no name or repeats a name (case and extra spaces ignored).
Without a CSV, the plugin is built with no applications, and a note says so. The settings of
1.161.0 (`nameColumn`, `definitionColumn`) stop the build with a message saying what to write.

## Syncing the applications

The build turns the CSV into `applications.xml`. It puts it in the plugin and in
`target/patterns-release/`, next to `rules.json`. Publish it with the patterns: commit it into
the `releaseFolder` of the patterns repository's release branch (see
[patterns.md](patterns.md#publishing-patterns)). Sync patterns then brings it to every Archi, at
start-up and on demand, with the patterns and rules, so a new list of applications needs no new
plugin. Until a release holds it (releases made before 1.163.0 don't), the plugin's own copy is
used. The window's status line says which one it shows.

## The window

* **Type an application's name, or describe what it should do**: the applications are listed as
  you type. First come those whose name, short name or id is what you typed, then those starting
  with it, then those containing it (case, accents and punctuation ignored; part of an id counts
  once it has a digit). **Matched terms** then says *name*, *short name* or *id*.
* After them, the applications are ranked by meaning, best first, with
  a **score** from 0 to 1, the matched terms (as in Suggest application patterns:
  `archive (archiving ~ retention)`), and **In the model** when the open model has an
  application component of that name. When nothing is typed, every application is listed by
  name. The status line names the words no application has.
* The list shows each application's name, short name, category and status. The pane on the
  right shows the selected one as a card, in Archi's light or dark colours:
  * its name, short name and id, and its category, status and whether it is in the model as
    chips. The status is green when live, amber when planned or being phased out (e.g.
    *Decommissioning*), and grey when retired or anything else;
  * its descriptions, then **Details**: its Backstage reference and other columns, with web
    addresses as links;
  * **Why it matches**: the score, and each matched term's part of it, as bars.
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
  * `{name}`: the application's `appName` as a Backstage name, so `Customer Portal` becomes
    `customer-portal`;
  * `{shortName}`: its `shortAppName` the same way (`CRM` becomes `crm`), or `{name}` when it has
    none;
  * `{id}`: its `appId`, as written;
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
patterns model, is named after the application in braces, `{<application>}`. For example, a
pattern whose source is `{CRM}` (or `{appl-oppo}`) is a pattern for the application component CRM
(or appl-oppo). The name must be an `appName` or `shortAppName` of the applications CSV (case and
extra spaces ignored): the build and Archi check it against the CSV (the synced one after Sync
patterns), and any other name in braces is not a source. The older `{source="CRM"}` is still read. It is still the pattern's source everywhere (see
[patterns.md](patterns.md)).

Right-click an application component (on a view or in the model tree) > **Linked
patterns...** lists the patterns and stacks linked to it, by name (case and extra spaces
ignored). When the CSV has the application, by `appName` or `shortAppName`, both names count, so
`{CRM}` and `{Customer Relationship Management}` are both linked to it. For each one the window shows its kind, its source's type, its targets, a preview and
its documentation. When nothing is linked, it says which applications have linked patterns.
Application referential's **Linked patterns...** opens the same window for the selected
application.

**Apply pattern** (or double-click) draws the selected one on the view that was active when the
window opened, with the application as `{source}`:

* a technical pattern first asks for each target, `{target}` or `{target1}`, `{target2}`...
  Each list holds the model's elements of the target's type, those on the view first. An element
  the application already has a relationship to is filled in. Type a name that isn't there to
  create the element;
* a technology stack is drawn around the application;
* the application is the right-clicked component. From Application referential, it is the model's
  application component named as its `appName`, else its `shortAppName`, or a new one when
  there is none;
* the pattern's other elements and relationships are the model's own when they exist, otherwise
  they are created, as in Apply template. It is one Edit > Undo step, and a message lists what
  was created.

Both features can be switched off in Preferences > Features (Application referential, Linked
patterns).
