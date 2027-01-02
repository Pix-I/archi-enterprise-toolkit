### Archimate plugin for enterprises

This tool is to enhance the usage of Archi within enterprise ecosystems.
Use the associated configuration files to apply your rules and properties.

### Archi version

* Built against Archi 5.12 (`5.12.0`). The built-in viewpoints in `src/archi/viewpoints.xml` are copied from this version.
* Installs on Archi 5.x running on Java 21 or newer. Archi 6 is not supported yet.

Configuration files are in `config/`, grouped by specialisation:

* `config/model/`: rules for model content
* `config/visuals/`: how views look and what they show
* `config/connectors/`: links to other tools

`config/` is not in git: it holds one client's own configuration. `sampleconfig/` has the same layout and holds
the sample configuration, which is in git. When the plugin is built, any file of `sampleconfig/` that `config/` does
not have yet is copied into `config/` (the build lists them), so a first build starts from the samples and new
configuration files reach every client; files already in `config/` are never changed. To build with a
configuration kept elsewhere, use `-Dconfig.dir=<folder>`.

### Features

* Version: Shows the version of the plugin
* Useful links: A "Useful links" submenu that opens configured links. The entries
  (each with a `name` and a `link`) are read from `config/connectors/useful-links.json` when the plugin is built
* Viewpoints: Adds enterprise viewpoints to Archi, read from `config/visuals/enterprise-viewpoints.json` when the
  plugin is built. Each viewpoint is named `prefix` + `name`, and the elements in its `hiddenElements`
  (Archi element names such as `BusinessActor`, or groups such as `$TechnologyElements$`) are greyed out
* Default properties (model): New elements get the properties listed in `config/model/properties/defaultProperties.json`,
  read when the plugin is built. Each entry has an `elementType` (an Archi element name such as
  `ApplicationComponent`, or a group such as `$ApplicationElements$`), a `propertyName` and a `defaultValue`.
  Properties an element already has are left unchanged
* Status notes (visuals): Right-click elements on a view, a view's background, or elements and views in the
  model tree, and choose "Archi Toolbox > Status notes". Each element gets a small coloured note with a letter in its top-left
  corner, based on its `Status` property: N (green) New, D (red) Deleted, O (blue) Out of scope,
  M (orange) Modified. Running it again updates notes whose status changed. Statuses, letters and colours
  are set in `config/visuals/statusNotes.json`, read when the plugin is built
* Export to HTML (visuals): "Export to HTML..." in File > Export, and under "Archi Toolbox" in the right-click
  menus of views and the model tree. Saves the open view, or the selected views and folders, as one self-contained HTML page:
  each view's documentation above its diagram (SVG), and a folder tree on the left to switch between views
  when several are exported. Hovering an element highlights it and shows its type, documentation and
  properties; clicking keeps the details open
* Sync (connectors): "Archi Toolbox > Sync" in the right-click menus looks up the selected elements (or the
  elements on a view or in a folder) in the repository configured in `config/connectors/repository-connector.json`,
  read when the plugin is built. `sourceConfig.source` is the base URL and every other `sourceConfig` entry is
  sent as a header (Authorization, Accept, Content-Type). Each `sync` entry gives an `elementType` and the
  `sourceType` and `sourceFilter` to add to the URL, in that order; `%element.name%` or `%PropertyName%` in the
  filter is replaced by the element's value. The results are shown in a dialog; the model is not changed.
* Set vital (model): "Archi Toolbox > Set vital" in the right-click menus, shown only for the element types listed
  in `config/model/set-values/vital.json` (read when the plugin is built), sets the vital property to one of the configured
  values or clears it. A value can have a marker: "global" puts a red heart in the top-right corner of the element
  on every view, "scope" has none. The marker is the element's image (Archi's image setting, top-right), so it
  stays in the corner however the element is resized, and Archi hides the small ArchiMate icon while it is shown.
  An element that already has its own image on a view keeps it there (Set vital says so). Hearts added as notes by
  earlier versions are replaced when Set vital is run again. Undo works as usual.
* Check rules (model): "Archi Toolbox > Check rules" in the right-click menus checks the connections on a view (or
  on every view in a folder) against the rules for the view's viewpoint in `config/model/rules.json`, read when
  the plugin is built. A rule gives the source element type and properties, the connection type, the target
  element type and properties, whether it is `allowed` (`yes`, `no` or `exception`) and a `reason`. The first
  matching rule decides; connections no rule covers are allowed and listed as not covered. The results are shown
  in a dialog; the model is not changed.
* Duplicate names (model): When an element is renamed, the plugin looks for another element of the same type with
  the same name (ignoring case and extra spaces). If the name has text in brackets, e.g. "Customer Relationship
  Management (CRM)", elements whose name contains that text as a whole word (e.g. "CRM") also count, and so do
  elements whose bracketed text is the new name. If one is found, it asks whether to merge: relationships, places
  on views, missing properties and documentation move to the existing element and the renamed one is deleted
  (undoable). "Archi Toolbox > Find duplicates" runs the same check on the selected elements, a view or a folder;
  when two or more elements are selected, they are only compared with each other.
* Windows support: The plugin runs on Archi for Windows, macOS and Linux, and builds on each of them. The build
  searches Archi's usual folder (`C:\Program Files\Archimate Tool` on Windows, `/Applications/Archi.app` on
  macOS, `~/Archi` on Linux) and uses the newest Archi version it finds there. To search another folder, build
  with `-Darchi.home=<folder>`; to use one install directly, build with `-Darchi.plugins=<Archi's plugins folder>`.
* Import Swagger (connectors): "Archi Toolbox > Import Swagger" on an application interface reads the Swagger
  (Swagger 2.0 or OpenAPI 3.0, 3.1 or 3.2, in JSON or YAML) named in its `swagger` property: an http(s) URL, a file
  path, or a sample bundled from `config/connectors/swagger/` (`demo-api`, `deco-api`, and `pond-api` for
  OpenAPI 3.1). OpenAPI 3.2's `query` method and `additionalOperations` are imported, path items kept elsewhere in
  the file with `$ref` are followed, and a relative server URL (or none) is made absolute against the address the
  file was read from. Webhooks are listed in the report but not imported, as they are calls the API makes.
* Swagger not found details: when Import Swagger finds no usable spec, its message says where the configured
  path stops (e.g. `items[0].metadata has no "spec". It has: name, title`) and shows the start of the value the
  repository sent back; the whole value is written to Archi's log, whose location the message gives. Each endpoint becomes an application service, named after
  its operation id (else its summary), with `http-method` and `path` properties and an assignment from the
  interface; the API's base URL is written to the interface's `base-url` property. Run from a view, the services
  are laid out in a grid below the interface, coloured by HTTP method and labelled with method and path.
  Importing again updates names and adds new endpoints; removed ones are kept and reported. Property names and
  colours are set in `config/connectors/swagger-import.json`. Undo works as usual. An interface without a `swagger`
  property gets its Swagger from the repository instead: the repository connector's application-interface entry is
  called with the interface's name, and its `paths` say where the Swagger is in the answer (`"attribute": "swagger"`,
  `"path": "items.metadata.spec.definition"`). The Swagger found there can be JSON, YAML or a URL.
* Features: "Features..." in the plugin's top menu opens a window listing the plugin's Java features (default
  properties, Set vital, Set status, Check rules, Apply frameworks, duplicate names, Import into other
  model, Markdown editor, Status notes, Export to
  HTML, Sync, Search repository, Search repository Debug (off by default), Import Swagger) with a check box each. A switched-off feature disappears from the
  menus and stops acting automatically; the choice applies straight away and is kept in Archi's preferences.
  Everything is on by default.
* Apply frameworks (model): "Archi Toolbox > Apply frameworks" in the right-click menus looks at the selected
  elements (or those on a view or in a folder) of the type set in `config/model/views/frameworks.json` that have a
  `framework` property, e.g. an application component with framework Java. Each configured framework names a zone
  element (e.g. the node "K8-cluster"), which is reused if it exists (case ignored) or created, and a relationship
  from the zone to the element (e.g. serving), added unless it is there already. On every view showing the element,
  the element is put inside the zone, which is drawn around it when the view does not show it yet, or grown to fit.
  The build checks that Archi allows each relationship. Undo works as usual.
* Search repository (connectors): "Search repository..." in the plugin's top menu opens a window to query the
  repository connector (`config/connectors/repository-connector.json`). Choose one of its entries, fill in the
  entry's parameters (each `%...%` in its sourceFilter; `%element.name%` is asked as "name") and press Search. The
  window shows the URL being built, sends it with the configured headers, and shows the HTTP status and the answer,
  with JSON indented and the number of results. It stays open for further searches.
* YAML Swaggers (connectors): Import Swagger also reads Swaggers written in YAML, whether from a URL, a file or the
  repository; text that starts with `{` or `[` is read as JSON, anything else as YAML. YAML is read by SnakeYAML
  (Apache License 2.0), bundled inside the plugin in `lib/`; only plain data is read, so YAML tags that would create
  Java objects are refused.
* Client configuration: the build reads the git-ignored `config/` folder, so each client sees only their own
  configuration, and copies into it any new file from the sample configuration in `sampleconfig/`.
* Choosing among repository items (connectors): a repository connector entry can have a `differentiator`, the path
  inside each item of the value that tells items apart (e.g. `"differentiator": "metadata.name"` for
  application interfaces). When the repository answers with a list (e.g. `"items": [...]`), the answer is split into
  its items, and if there are several, a pop-up lists them by that value (with a filter) and asks which one to use:
  Import Swagger imports the chosen item's Swagger, and Search repository shows only the chosen item (Cancel shows
  the whole answer). A single item is used without asking.
* Swagger paths read within each item (connectors): when the repository answers with a list of objects, Import
  Swagger reads the `paths` from within each object, so `items.metadata.spec.definition` and
  `metadata.spec.definition` both find the chosen item's `metadata.spec.definition`. This works whether the list
  is under a name (`"items": [...]`, even deeper down) or is the answer itself, with or without a differentiator,
  and never takes a Swagger from an item other than the one used.
* Import into other model (model): "Archi Toolbox > Import into other model..." on a view, several views or a folder
  of views (in the model tree), or on an open view, copies the views into another open model. A window asks which
  model, and lists the elements that look like elements already there (same type, and the same name or a match on
  the text in brackets, as in Find duplicates, or the same element by id). Ticked ones are merged: the imported view
  uses the existing element, which gets the properties it does not have and the documentation if it has none.
  Same name and same element are ticked by default, bracket matches are not, and an element with several matches
  has a list to pick from. The other elements are copied. A relationship that already exists between the same two
  elements is reused; the others are copied. Copies keep their folders (created by name if missing),
  specializations (reused by name and type, or copied) and images. Links to views that are not imported are left
  out and reported. The import is one step in the other model's Edit > Undo, and the imported views are opened.
* Set status (model): "Set status" in the right-click menus of the model tree and of views, next to Archi's "Set
  Concept Type" (not in the Archi Toolbox), sets the `Status` property of the selected elements to one of the values
  in `config/model/set-values/status.json` (`propertyName`, `values`, and optionally `elementTypes`, as in vital.json; without
  it every element type gets the menu). The selection's current value has a check mark, "Clear" removes the
  property, a second property with the same name is removed, and Edit > Undo reverts it.
* Markdown editor (model): "Archi Toolbox > Edit as Markdown..." in the menu bar
  opens the documentation of the selected element, relationship, view, folder or group (or the model's purpose) in a
  Markdown editor, with a live preview beside it and buttons for bold, italic, headings, lists, task lists, quotes,
  links, code, tables and rules (Ctrl+B, Ctrl+I, Ctrl+K). "Save" puts the text back in the model (Edit > Undo
  reverts it) and "Export .md..." saves it as a `.md` file, named after the selected object
* Merge and combine relationships (model): The merge question (after a rename, or from "Find duplicates") has a
  "Merge and combine relationships" button next to "Merge" and "Keep both". It is available when the element kept
  already has some of the same relationships (same type, same other end, same access type, strength or direction,
  and the same name or no name on one side), and says how many. Instead of keeping both, each pair becomes one
  relationship: the lines on views move to it, and it gets the properties it does not have, the documentation and,
  if it has none, the name. "Merge" still keeps both relationships. Undo works as usual
* Search repository names and results (connectors): each repository connector entry can have a `displayName`, its
  name in the Search repository list (otherwise its element type and filter), and an `itemName`, where each result's
  name is found inside it (`metadata.name` by default; e.g. `"itemName": "metadata.title"`). Search repository no
  longer shows the whole answer: it lists the results by that name (the column header shows the path), and clicking
  one shows it below the list. An answer that holds no list is shown as the single result. This replaces the pop-up
  that asked which item to show
* Search repository Debug (connectors): a "Debug" entry at the end of the Search repository list, switched off by
  default (turn it on in "Features..."). It sends any text typed after the source (e.g.
  `kind=component,metadata.name=crm`) with the configured headers, and shows the HTTP status and the whole answer
  in the window under it
* Status notes with Set status (model): Set status now adds the status note itself: every place the elements
  appear on a view gets the note for the new status, an old note is replaced, and "Clear" (or a status without a
  note) removes it, all in the same Edit > Undo step. It follows the "Status notes" switch in "Features...". The two
  configurations are merged into `config/model/set-values/status.json`: each of its `values` is a name, or an object
  `{ "name": "New", "letter": "N", "colour": "#1F8A4C" }` whose letter and colour make its note (both or neither).
  `config/visuals/statusNotes.json` is no longer read; the build stops and explains how to move its notes if it is
  still there. "Archi Toolbox > Status notes" still refreshes notes from the same file
* Sync writes properties (connectors): in `config/connectors/repository-connector.json`, an entry's `paths` is now
  called `properties` (the build stops and says so if `paths` is still there), and each property can have
  `"sync": true` (false by default), e.g. `{ "attribute": "Owner", "path": "items.spec.owner", "sync": true }`.
  "Archi Toolbox > Sync" then writes the value found at that path onto the element, as a property named after the
  attribute (updated if the element has it, added if not), in one Edit > Undo step. When the answer holds several
  items, the one named like the element is used (by the `differentiator`, else the `itemName`); if none or several
  are, Sync asks which one. Several values are joined with ", ". The results window lists each property written,
  with its old value, and the ones not found
* Filters in paths (connectors): a name written `key_value` in a path of
  `config/connectors/repository-connector.json` keeps only the objects whose `key` is `value`, so
  `metadata.relations.type_apiProvided.target` reads the `target` of the relations whose `type` is `apiProvided`
  (several matches are joined with ", " by Sync). It works in `properties`, `itemName` and `differentiator`, in lists
  and on single objects, and matches a number, true/false, or one of a list's values. A name the object really has
  (such as `api_version`) is always read as a plain name. The value can't contain a dot.
* Match on properties (connectors): a property in `config/connectors/repository-connector.json` can have a
  `"match"`, a regular expression (Java syntax) applied to each value found, keeping only the matched part, or the
  part in its first brackets when it has some. `"match": "[^/]+$"` turns `group:something/default/value` into
  `value`; `"^[^:]+:([^/]+)"` gives `something`. Values it doesn't match are left out (Sync then lists the property
  as not found, with what was there). It is used by Sync and Import Swagger, and an invalid expression stops the build.
* Search repository Curl (connectors): a "Curl" entry at the end of the Search repository list, switched off by
  default (turn on "Search repository: Curl" in Features...). It is a simple HTTP client: choose or type a method
  (GET, POST, PUT, PATCH, DELETE, HEAD, OPTIONS...), any URL (the source to start with), headers as "Name: value"
  lines (the configured headers to start with) and a body (sent when not empty), then press Send. The window shows
  the status, the time taken, the response headers and the body (JSON indented).
* Menu layout: the top menu is now called "Archi Toolbox vX.Y.Z" and holds what isn't about a selection (plugin
  version, Features..., Search repository..., Useful links). On right-click, Set vital and Edit as Markdown... now
  sit next to Set status (beside Archi's Set Concept Type), and the "Archi Toolbox" submenu is grouped: repository
  (Sync, Import Swagger), checks (Check rules, Find duplicates), updates (Status notes, Apply
  frameworks), then Import into other model.... Export to HTML is only in File > Export now.
* Export to HTML on views: right-clicking one or more views in the model tree shows "Export to HTML..." just above
  the Archi Toolbox submenu; it exports the selected views as one HTML page (File > Export still works too).
* Windows sign-in (connectors): `"authentication": "windows"` in the `sourceConfig` of
  `config/connectors/repository-connector.json` (`"none"` by default) signs every repository call in as the Windows
  user when the server asks for it (`WWW-Authenticate: Negotiate`): Kerberos with the logon tickets, or NTLM for hosts
  in Windows' Local intranet zone, with no password asked. It is used by Sync, Search repository (Curl included) and
  Import Swagger (Swagger URLs too); a configured `Authorization` header is then not sent. When the server still
  refuses, the answer says why it may be. PATCH can't be sent with it (Java's own client doesn't know it).
* Curl authentication (connectors): the Curl entry of Search repository has an "Authentication" choice, None or
  Windows sign-in (Negotiate), starting from `"authentication"` in `repository-connector.json`, so each request can be
  tried with or without the sign-in. Its headers start from all the configured ones, `Authorization` included (not
  sent with Windows sign-in).
* Validate by diagram type (model): "Check rules" is now "Archi Toolbox > Validate", with one submenu item per diagram
  type in `config/model/rules.json`. Each entry's `"diagramType"` (formerly `"viewPointName"`) is a free name, no
  longer tied to an Archi viewpoint: the item chosen decides which rules the selected views (or the views in a
  folder) are checked against. `connectionType` also takes an array of relationships or `"any"`; the sample has an
  "Application Integration Diagram" that only allows serving, triggering and flow between two application components.
* Archi 3 migration on import (model): "Import into other model" migrates relationships to the current ArchiMate
  rules. Archi renames the old types when it opens an Archi 3 (ArchiMate 2) model, such as Used by becoming Serving,
  but keeps relationships ArchiMate 3 no longer allows between their ends. Each of those is copied as the closest
  allowed type (e.g. Assignment → Realization or Aggregation), or else as an Association, keeping its name,
  documentation and properties; the import report lists them. Undo removes the whole import as before.
* Broken rules and fixes (model): Validate lists every broken rule in a window (severity, rule and reason, the
  connection, the views it is on), errors first. In `config/model/rules.json`, each rule now describes a broken
  connection with a `severity` (`info`, `warning` or `error`) instead of `allowed`; element types also take `"any"`
  and connection types `{ "except": [...] }`. A rule can have a `fix`, applied with its Fix button (Edit > Undo
  reverts it): remove the relationship, update a property (the value is asked), update the relationship type, or
  create an object between the two elements and move the relationship to it. See `rules.md`.
* Rule descriptions (model): a rule in `config/model/rules.json` can have a `"description"`, a note for whoever
  writes the rules (what the rule is for, why it exists). It is checked when the plugin is built but never shown in
  Archi. See `rules.md`.
* Rules folder (model): the connection rules are now in `config/model/rules/`, one file per diagram type. The file
  name, without `.json`, is the diagram type shown in the Validate menu, and the file holds that type's array of
  rules (no more `"diagramType"`). The sample rules are copied only on the first build, so a deleted diagram type
  doesn't come back. The build stops with a message if the old `config/model/rules.json` is still there. See
  `rules.md`.
* Business rules (model): a "Business rules" diagram type (`config/model/rules/Business rules.json`): the business
  layer can't interact with the technology (or physical) layer, and interacts with the application layer only
  through application services. A connection between business and an application component has a fix that
  connects it to the component's service instead (created or reused, realized by the component). Element types in
  rules can now be an array. With create-object, the new relationship that keeps the original's type now takes its
  name, documentation and properties.
* Patterns (model): "Archi Toolbox > Apply pattern > (pattern)" on the selected relationships of a view draws each
  one's standard pattern on the view "technological view" (created when the model has none). The patterns are
  views of an Archi model named by `"archimate.model"` in `config/model/patterns/patterns.json`, one pattern per view, named
  after it; `{source}` and `{target}` on a pattern view stand for the relationship's two ends. The other elements
  are added (or reused when the model has one of the same type and name) and the pattern's relationships are added
  between them; the relationship itself stays. See `patterns.md`.
* View rules (model): a rule in `config/model/rules/` with `"count"` checks the whole view instead of a connection:
  how many elements of some types (optionally with given properties) it may hold, with `"max"` and/or `"min"`,
  e.g. at most 9 application components or the view becomes too complex. Broken view rules are listed in the
  Validate window with the count and the limit. See `rules.md`.
* Folder structures (model): right-click one or more folders in the model tree, then "Archi Toolbox > Init folder
  structure > (structure)" creates the structure's folders inside them. The structures are defined in
  `config/model/folders/folder-structures.json` (a name, and folders that can hold folders). Folders already there (same
  name, case ignored) are kept and filled in, so a structure can be applied again. See `folder-structures.md`.
* Find my properties (model): right-click elements or relationships (on a view or in the model tree) > "Find my
  properties..." asks questions one at a time, with Back and Next, and sets the properties that follow from the
  answers. The questionnaires are in `config/model/properties/find-my-properties.json`: the element or relationship types each
  one is for, and questions whose answers set (or remove) properties, the name (`$name`) or the documentation
  (`$documentation`) and can jump to another question, or ask for a value to type. A summary shows each property's
  current and new value before anything is set; Edit > Undo reverts it. See `find-my-properties.md`.
* Required properties and links (model): a rule in `config/model/rules/` can check what is missing. An element rule
  (`"requiredProperties"` and/or `"requiredLink"`) checks each element of a type drawn on the view: the properties it
  must have (an empty value counts as missing), and a connection it must have on the view to or from an element of a
  given type. On a connection rule, `"requiredProperties"` matches relationships missing a property, and
  `"connectionProperties"` matches on the relationship's own properties. Property keys now ignore upper and lower
  case. See `rules.md`.
* Default names (model): an element rule with `"realName": true` lists the elements drawn on a view that have no name
  or Archi's default name for a new element (e.g. "Application Component"), also with " (copy)" appended by copy and
  paste, so they get renamed. It is added to every sample rule file. See `rules.md`.
* Relationship status (model): Set status now works on relationships too, on a view or in the model tree. The
  relationship gets the `Status` property, and its connections on the active view only take the status's colour from
  `config/model/set-values/status.json` (other views keep their colours). Clear, or a status without a colour, puts back the
  default line colour, but only where a status had set it. `elementTypes` in status.json can now list relationships
  (`flow`, `flow-relationship`). It follows the Status notes switch in Features.
* Rule property values (model): in `config/model/rules/`, a property's `"value"` can be `null` (the element has no
  value) or an array of values, any of which matches, e.g. `["Existing", null]`. The Update property fix can set
  `"element": "both"`, and a fix that sets the status updates the status notes. See `rules.md`.
* Propagate properties (model): "Archi Toolbox > Propagate properties..." on elements, views or folders passes a
  property (e.g. `access-channel`) from the selected elements down the chain of elements they call, following the
  relationships and directions in `config/model/properties/property-propagation.json` (flow and triggering forwards, serving
  backwards, access to data objects). Values combine (`customer, employee`) and none are removed. A summary lists
  every change before anything is set; Edit > Undo reverts it. See `property-propagation.md`.
* Change type fix (model): a rule's fix can change an element to another type (e.g. a business role to a business
  actor), keeping its id, name, documentation, properties, folder, relationships (changed to the closest type
  ArchiMate allows when needed) and figures on every view. An element rule with only this fix lists every element of
  its type on the view. Edit > Undo reverts it. See `rules.md`.
* Rule property matching (model): a rule property can use `"match": "contains"` to match one item of a list such as
  `customer, employee` (case ignored), and `"realizedBy"` to read the property from the elements that realize the
  element (e.g. a service judged by its component). See `rules.md`.
* Init folder (model): right-click folders > Archi Toolbox > Init folder creates the folders of
  `config/model/folders/init-folder.json` (e.g. Context, Business support, Application architecture, Technical Architecture)
  inside them, keeping and filling in folders already there. Edit > Undo reverts it. See `folder-structures.md`.
* Curly brackets in duplicate names (model): text in `{ }` is left out when names are compared for the merge question
  and Find duplicates, so `Payments {v2}` is the same name as `Payments`.
* Diagram types (model): `config/model/views/diagram-types.json` lists the diagram types, each with a name, a description
  and the diagram types it connects to. Each validation rule now names its diagram types with `"diagramType"` (a list),
  and Validate groups the rules of every file by diagram type. See `rules.md`.
* Generate (model): Archi Toolbox > Generate creates a view of a diagram type in a folder you choose, with its
  `diagramType` property. From a selected view it offers only the connected diagram types, and builds the new view
  from the selected one by the rules of `config/model/views/generate/` (e.g. leaving out business elements); otherwise the
  view is empty. Edit > Undo removes it. See `generate.md`.
* Generate selected figures (model): with figures selected on the open view, Archi Toolbox > Generate copies only
  those (and only when the generate rule keeps them), with the connections between them. See `generate.md`.
* Generate connect (model): a generate rule can link elements of the new view to elements of another type, e.g. each
  application service to the application components that realize it, reusing existing relationships and creating
  a `<service> component` when there is none. See `generate.md`.
* Set access channel (model): right-click application services > Set access channel (just under Set status) sets
  their `access-channel` to one of the values of `config/model/set-values/access-channel.json` (same format as `status.json`),
  or clears it. One undo step.
* Generate required properties and specializations (model): a generate rule can require properties on the elements it
  copies (`requiredProperties`, e.g. `access-channel` on application services: Generate stops and lists those
  missing it) and give them an Archi specialization (`specialize`, e.g. "Business support service"). See
  `generate.md`.
* Generate places the next layer at the bottom (model): the elements a generate rule's `connect` adds (e.g. the
  application components) go in one row at the bottom of the new view, each under the element it links to.
* Generate required connection properties (model): a generate rule can require properties on the relationships it
  copies between two element types (`requiredConnectionProperties`, e.g. `access-channel` and `Protocol` on the flows
  between application components): Generate stops and lists those missing them. See `generate.md`.
* Rationalize networking zones (visuals): right-click a view (or views in the model tree) > Archi Toolbox >
  Rationalize networking zones. A networking zone drawn more than once on the view becomes one figure: what the others
  hold moves into it, laid out in rows, the zone grows to fit, and their connections move to it. Only the view
  changes.
* Set diagram type (model): right-click views in the model tree, or the background of an open view > Set diagram type
  > (type) sets their `diagramType` property, read by Validate and Generate, to a type of
  `config/model/views/diagram-types.json`, ticking the current one. Clear removes it.
* Generate add elements (model): a generate rule's `addElements` adds an element when one on the new view has a
  property value (e.g. a customer portal when a service has access-channel customer), linked to an actor and
  triggering the components of the matching services; `copyProperties` on `connect` gives created elements their
  source's properties. See `generate.md`.
* Rules ignoring case (model): a rule property can say `"match": "ignoreCase"` to compare its value ignoring upper and
  lower case (`REST`, `Rest`, `rest`). See `rules.md`.
* Generate set on linked elements (model): a generate rule's `setOnLinked` gives both ends of every relationship it
  creates properties they don't have yet, e.g. Status Modified on new elements and on existing elements a new
  relationship joins. See `generate.md`.
* Technology stacks (model): a view of the patterns model with the property `template` = `technology-stack` describes
  how an application whose `{source}` properties it matches is deployed (e.g. its server in the DMZ); Generate applies
  the stacks to the technical view (`applyTechnologyStacks`), asks which one when several fit, then offers to run
  Rationalize networking zones. Every pattern view now needs `template` = `pattern`. See `patterns.md`.
* Backstage (connectors): read the Backstage software catalog through the repository connector (its source and
  headers, plus a `backstage` section in `config/connectors/repository-connector.json`: `catalogPath`, `webUrl`,
  `refProperty`). "Backstage catalog..." in the top menu searches Components and APIs (name or title, kind, system,
  owner) and imports the ticked ones; "Archi Toolbox > Backstage > Load from Backstage" refreshes the selected
  application components and interfaces (or those of a view or folder) and brings in what they are linked to; "Open
  in Backstage" opens an element's catalog page. Components become application components and APIs application
  interfaces (found by their `backstage-ref` property, else by name), with owner, lifecycle, type, system and
  description; providesApis is a composition, consumesApis and dependsOn are serving, and a system is a grouping
  aggregating its elements. The APIs' definitions can be imported as endpoints (application services, as Import
  Swagger). New elements are drawn on the open view, by system. Read only: only GET calls; one Edit > Undo step.
* View templates (model): a view of the patterns model with `template` = `view` and a `diagramType` property is the
  frame of every view Generate builds for that diagram type (empty or copied): its figures (e.g. the Internet, DMZ
  and LAN zones, a legend) are drawn first, reusing the model's elements and relationships by type and name, and the
  generated content goes below them. See `patterns.md`.
* Untemplated views skipped (model): a view of the patterns model without a `template` property is now skipped (the
  build names it) instead of stopping the build, so the model can hold drafts and test views.
* Grouping templates (model): in the patterns model, a Grouping element with the property `template` = `pattern` or
  `technology-stack` is a template of its own, named after it and made of what is inside it, so one view can hold
  several patterns and stacks. A view holding such groupings counts only through them; groupings without the
  property are skipped. When applied, only the grouping's contents are used (the grouping isn't drawn).
* Backstage connector config (connectors): `config/connectors/repository-connector.json` has no `backstage` section
  any more: its `source` is the Backstage (API and web pages), `catalogPath` (default `api/catalog/`) and
  `refProperty` (default `catalogRef`, the element property holding the catalog reference such as
  `component:default/crm`) sit in `sourceConfig`, and every key is in camelCase, header names included
  (`authorization`, `accept`, `contentType` are sent as `Authorization`, `Accept`, `Content-Type`). The sample `sync`
  entries are real catalog queries (`api/catalog/entities/by-query?filter=kind=component,...`), with the API's swagger
  at `items.spec.definition`.
* API status from lifecycle (connectors): `lifecycleStatus` in the `sourceConfig` of
  `config/connectors/repository-connector.json` maps a catalog API's lifecycle to the status it gets when imported or
  loaded from Backstage, e.g. `{ "candidate": "New", "defined": "New", "decommissioned": "Deleted" }` (lifecycles
  ignore case, spaces, `-` and `_`; each status must be one of `model/set-values/status.json`'s, checked at build time). A
  lifecycle without an entry leaves the status as it is; components are not affected. In the Backstage catalog
  window, Enter and the default button now run Search instead of Close.
* Create new template view (model): in the template project (a model saved as `patterns.archimate`), right-click in
  the model tree > Create new template view > Pattern... (name, `{source}` and `{target}` types and the relationship
  between them), Technology stack... (name, `{source}` type and the properties it must have; drawn inside a node
  inside a networking zone) or View template > (diagram type). The view gets its `template` property and a starting
  content, goes in the selected views folder and opens, as one undo step; names must differ from the other templates.
* Backstage relations (connectors): an API's `apiProvidedBy` relation brings in the component it names (one more GET
  call per component not yet read, also when linked entities are not asked for), imported or reused as the application
  component holding the interface (composition). The `hasTribe` and `ownedBy` relations of components and APIs set the
  `tribe` and `owner` properties to the group's display name (`spec.profile.displayName`, else its title, else its
  name; one GET per group, the name in the reference when the group can't be read); without `ownedBy`, `owner` still
  comes from `spec.owner`.
* Backstage nesting (connectors): importing from Backstage no longer creates a grouping per system (the `system`
  property stays) nor its aggregations. On the view, each application component holds the application interfaces it
  provides (composition, shown by the nesting), and each interface holds its endpoints (application services, shown
  by the nesting instead of assignment lines), sized to fit; a new interface of a component already on the view goes
  inside its figure, which grows (with the figures holding it) to fit. Import Swagger on its own still draws the
  endpoints below the interface.
* Property placeholders (model): in patterns and technology stacks, `{source.<property>}` and `{target.<property>}` in
  names, documentation and property values are replaced by that property's value on the source or target element
  (e.g. `{source.auid} database` gives `A123 database`; key case ignored when no exact match), and left as written
  when the element has no such property.
* Stack matching rules on the view (model): a technology stack's matching rules are now the properties of its view
  (or grouping) besides `template`, not of `{source}`: `elementType` lists the element types it fits
  (`application-component, node`, checked at build time; default `{source}`'s type) and every other `key = value` is a
  property the element must have. Properties left on `{source}` stop the build with what to move; the sample and
  Create new template view (several types, optional properties) follow the new layout.
* Clearer build errors (build): a configuration error now stops the build with a framed "CONFIGURATION ERROR" block
  naming the file and what to fix, and Maven's final `[ERROR]` line repeats that reason (instead of "Processing
  terminated by xsl:message at line ..."). A configuration file that is missing or not valid JSON is named with the
  reason (line and what was found). Things the build skips or ignores are printed as `Note:` lines.
* Patterns model read errors (build): when the patterns model can't be read, the build now says which case it is, with
  the full path it looked at: no file there (naming a file of the folder with a hidden extension, e.g.
  `patterns.archimate.xml`), or a file that exists but is not plain XML (Archi saves a model holding images as a
  compressed archive: remove the images; or the file is locked or a OneDrive file kept online only). Before, both
  were reported as "the file doesn't exist". An absolute Windows path (`C:\...`) in `patterns.json` now works.
* Copy {source} and {target} properties (model): properties set on `{source}` and `{target}` in a pattern, or on
  `{source}` in a technology stack, are copied onto the real elements when the template is applied (added, or the
  value replaced when it differs; placeholders filled), in the same undo step. They are no longer matching rules nor
  a build error: a stack's matching rules stay on its grouping (or its view, for a stack that is a whole view).
* Find my properties and Edit as Markdown in the menu bar (model): both are also in the plugin's "Archi Toolbox" menu
  of Archi's menu bar, acting on the current selection (model tree or view); greyed out when it doesn't apply (Find my
  properties: something with questions selected; Edit as Markdown: one object selected). Neither is on the right-click menus any more: Technology stack takes Find my properties' place.
* Access channel specifications (model): an access channel value can carry a specification after a ".", e.g.
  `customer.app` and `customer.web` are the channel `customer`. The specification only counts when it is asked for:
  a rule (connection rules, generate "when", technology-stack rules) asking for `customer` matches `customer`,
  `customer.app` and `customer.web`; one asking for `customer.app` matches only `customer.app`. Set access channel
  shows `customer` ticked for `customer.app` and keeps the specification when `customer` is chosen again; property
  propagation passes the channel on without its specification. Other properties keep comparing whole values.
* cleanName and regex placeholders (model, connectors): `cleanName` is the text between a name's first brackets
  (`DEMO-a021` for `(DEMO-a021) demo app`; the whole name without brackets): `{cleanName}` in generate rules,
  `{source.cleanName}` / `{target.cleanName}` in the patterns model, `%element.cleanName%` in repository connector
  filters. Any placeholder can end with `:/regex/` to keep the regex's first group (or its whole match), e.g.
  `{name:/^\(([A-Za-z]{4})/}` gives `DEMO`. Generate also fills `{name}`, `{cleanName}` and `{<property>}` in the
  property values it sets (addElements, triggers, setOnLinked), documented in generate.md and patterns.md.
* Patterns and Technology stacks windows (model): the plugin's menu in the menu bar has "Patterns..." and "Technology
  stacks...", listing the patterns model's templates with a search box (patterns: name, `{source}` and `{target}`
  types, the elements it adds; stacks: name, element types, technology stack and access channel rules). Import asks
  which element is `{source}` (and `{target}`), an existing one or a new name, and pastes the template onto the open
  view as drawn, below what it holds: elements and relationships reused or created, placeholders filled, `{source}` /
  `{target}` properties copied, in one undo step.
* Lists in matching rules (model): a technology-stack rule or a generate `"when"` value can be a comma-separated list
  meaning any of them, e.g. `access-channel = customer, employee` fits an element with customer or employee (case
  ignored, access channel specifications per item). Connection rules keep their JSON arrays for this.
* Import template and Apply template (model): the Patterns and Technology stacks windows have two buttons instead of
  Import. Import template pastes the template around new elements: for a stack, a new `{source}` with the stack's
  matching rules as properties (its name asked, its type when the stack fits several, and a value for each rule
  listing several); for a pattern, a new `{source}` and `{target}`. Apply template (or double-click) does what Import
  did: the template around elements picked in the model, or named.
* Import template creates a fitting element (model): in the Technology stacks window, Import template now creates only
  a new element that fits the stack's matching rules (its type, asked when the stack fits several, and each rule as a
  property, a value picked for a rule listing several), named as asked, added to the model and drawn on the open view;
  the stack isn't drawn. The Patterns window only has Apply template.
* New view of a diagram type (model): in the model tree, right-click the Views folder (or a folder or view in it) >
  New lists the diagram types of `diagram-types.json` after Archi's own entries. Each creates a view named after the
  type, with its `diagramType` property and the type's view template (patterns model, `template = view`) drawn on it,
  selected with its name edited in place, in one undo step. Archi's own New > ArchiMate View stays.
* Roomier Rationalize networking zones (visuals): after merging, all the kept zone holds (its own figures, then those
  moved in, in reading order) is laid out in a grid with more room around each figure, and the zone is sized to fit.
  Then every figure of the view that holds figures it is too small for (the zone's grouping or node, a server holding
  its application) grows to fit, the deepest first, and what is beside or below it moves out of its way. Bendpoints of
  connections whose figures moved are cleared. Still one undo step, view only.
* Prettify diagram (visuals): Rationalize networking zones is renamed Prettify diagram and works for any element
  holding others: a networking zone, node, grouping... drawn more than once on a view becomes one figure holding all
  their content, laid out in a grid, with what holds it grown to fit. Elements drawn twice with nothing inside are left
  alone. The Features switch and the offer after Generate keep working.
* Status notes pinned to their element (visuals): a status note always sits in the top-left corner of the element it
  belongs to and carries that element's id as its statusNoteFor property. Status notes and Set status put back a note
  that was moved inside its element, replace one dragged out of it (and older notes without the id), and Prettify
  diagram never lays them out with the figures.
* Direct connections (model): a generate rule's "directConnections" entries ({ "elementType", "through",
  "connectionType" }) link elements that were connected on the source view through nested elements the rule leaves
  out, e.g. a component whose application service serves another component serves it directly on the new view. An
  existing relationship is reused, otherwise one is created with derived = true and the path in its documentation;
  checked at build time, listed in the Generate report, undone with the view.
* Unresolved references in the patterns model (model): the build leaves out of the plugin's copy of the patterns model
  whatever refers to an id the model doesn't have (a relationship, a figure and what it holds, a connection, a view
  reference), and what then refers to those, and drops such ids from connection and specialization lists; a note
  names each, so the plugin loads the templates. The model file itself is not changed.
* Help! My project won't load (model): a menu bar item whose window explains why Archi may refuse a model, asks for
  the file and repairs it: duplicate ids get new ones, whatever refers to an id the model doesn't have is removed (and
  what then refers to that), and missing ids leave connection and specialization lists; models saved with images are
  fixed inside the archive. The fixed copy is saved as "<name> (fixed).archimate", what was fixed is listed, and it
  opens in Archi; the original is never changed.
* Prettify diagram keeps references whole (visuals): when merging figures, a connection drawn onto a connection that is
  taken off goes too, a connection still reaching into a removed figure is taken off, and an element merged after the
  zone or grouping holding it works from the connections as the earlier merge left them, so the view never keeps a
  reference to something no longer on it.
* Prettify diagram places status notes (visuals): every status note on the view goes back to its element's top-left
  corner, at its size and drawn above what the figure holds; a note on a figure merged away moves to the kept figure
  when that one has none, and a second note on a figure or one away from its element is removed. Also done on views
  with nothing to merge; the summary counts them, and it is part of the same undo step.
* Patterns applied by Generate (model): a generate rule with "applyPatterns": true applies, after the technology
  stacks, the patterns that have matching rules to the relationships of the new view they fit. A pattern's rules are
  properties of its view or grouping: connectionType (relationship types), source.<property> / target.<property>, and
  any other property the relationship itself must have, e.g. protocol = REST (comma lists, access channel
  specifications), checked at build time. Its elements are drawn linked to the two ends,
  which stay where they are; when several fit, Generate asks (most rules by default). Patterns without rules stay
  manual. Set on in the sample's Application to technical rule.
* Default matching rules (model): in a technology stack's or pattern's matching rule, "default" in the value list fits
  an element or relationship that doesn't have the property (missing or empty), e.g. technology-stack = java, default
  or protocol = REST, default, so the template is applied by default when Generate meets one without it; Import
  template never sets "default".
* Patterns replace the link they route (model): when Generate applies a pattern that draws no connection straight
  between {source} and {target}, the relationship's connection is taken off the new view (the relationship stays in the
  model and on the source view), and the Generate report says so.
* No example Swaggers (connectors): the sample Swagger files (demo-api, deco-api, pond-api) are removed from the
  configuration; Import Swagger reads from a URL or a file path, and still bundles any *.json you put in
  config/connectors/swagger/ (the folder may be absent).
* Coloured template ends (model): on pattern and technology-stack templates, {source} is drawn dark green and
  {target} red (white text), in new templates made with Create new template view and in the sample patterns model;
  the colours only mark the template, they are not copied onto the real figures when a template is applied.
* Colour applied ends (model): when a pattern or technology stack is applied (Apply pattern, Apply template, Generate),
  the figures of the source turn dark green and those of the target red (white text), undone with the rest; a feature
  flag in Features (on by default, for testing) switches it off.
* Technology stack change warning (model): when applying a pattern or technology stack (Apply pattern, Apply template,
  Generate) would change an element's technology-stack to another value, a warning window explains why (the template's
  {source} or {target} carries that value, and its properties are copied) and asks: Apply the change, Keep the current
  value (the template is still applied) or Cancel (nothing is applied); the key is found however it is written
  (Technology stack, technology-stack...).
* Replace with a copy (model): right-click elements on a view > Archi Toolbox > Replace with a copy: each gets an
  identical new element (type, name without "(copy)", documentation, properties, specialization) and the relationships
  drawn by its connections on the view are copied to the same other ends (between the copies when both ends are
  replaced); the view then shows the copies, the originals stay in the model and on the other views. One undo step,
  own switch in Features.
* Pattern ends as matching rules (model): a pattern is two elements linked by a relationship; the properties of its
  {source} and {target} are now matching rules (the relationship's source and target must have them, the technology
  stack key matched however it is written), never copied onto the ends, so applying a pattern no longer changes the
  source's or target's properties. Technology stacks still copy {source}'s properties.
* Prettify after Generate (model): once Generate has applied the technology stacks and patterns, it runs Prettify
  diagram on the new view by itself instead of asking (its own undo step, reported in the Generate summary; not when
  the Prettify diagram feature is off).
* No merge offer in the template project (model): renaming an application layer element (application component,
  interface, service, data object...) in the template project (patterns.archimate) no longer asks to merge it with
  its duplicates, since templates repeat {source}, {target} and the like on purpose; Find duplicates still works there.
* Prettify nests compositions (visuals): Prettify diagram draws a composition or aggregation shown as a connection
  nested instead: the part moves into the whole (below what it holds), the connection leaves the view (the
  relationship stays in the model) and the whole grows to fit, moving its neighbours aside; a part already inside its
  whole is left as it is. Also when Generate runs Prettify, same undo step.
* Menu moves (model, connectors): Generate > (diagram type) now sits at the top level of the right-click menu, right
  after Archi's own Generate View For... (on views and in the model tree), instead of inside Archi Toolbox; the
  Backstage submenu (Load from Backstage, Open in Backstage) is also at the top level of the right-click menu.
* Remove unused elements (model): Archi Toolbox > Remove unused elements... (on views and in the model tree) lists the
  whole model's elements drawn on no view and, after you confirm, deletes them with their relationships (and those
  linked to them); relationships drawn on no view between elements that stay are kept. One undo step, own switch in
  Features.
* Remove images from project (model): Archi Toolbox > Remove images from project... (on views and in the model tree)
  looks through the whole model and, after you confirm, deletes every Image figure on its views (with its connections)
  and clears the image set on any other figure (elements, groups, notes, including Set vital's heart marker) and on
  specializations, so the saved model holds no images. One undo step, own switch in Features.
* Unreadable patterns model is a warning (model): when the patterns model named in patterns.json exists but can't be
  read as plain XML (Archi saves a model holding images as a compressed archive), the build no longer fails: it prints
  a CONFIGURATION WARNING telling you to open that model in Archi, run Archi Toolbox > Remove images from project...,
  save it and build again, and builds the plugin without patterns, technology stacks and view templates.
* Prettify removes duplicate connections (visuals): Prettify diagram also takes off the view a relationship drawn more
  than once between the same two figures (either way), and a plain line drawn twice between them, keeping the first;
  different relationships between the same figures stay, nothing leaves the model. Same undo step, counted in the
  summary.
* Init folder structure in New (model): Init folder is now New > Init folder structure when right-clicking the Views
  folder (or a folder or view in it), creating the folders of init-folder.json there; it left the Archi Toolbox
  submenu. A new Number folders switch in Features (on by default) names each new folder with its position in the
  list, at every level: 1. Context, 2. Business support... Folders already there count with or without their number.
* Generate skips the view template (model): Generate no longer draws the diagram type's view template (template = view
  in the patterns model) on the views it creates; technology stacks and patterns are still applied when the rule asks.
  New > (diagram type) in the Views folder still starts from the view template.
* Import into other model: new folder (model): the Import into other model window has a "Put the views in a new folder
  named:" option; it creates that folder in the Views folder of the chosen model and imports the views into it instead of
  the folders they came from (one view: its own name is offered, several: "Imported views"). One undo step.
* Template preview (model): the Patterns and Technology stacks windows have a pane on the right of the list that shows
  the selected template as it is drawn in the patterns model (its whole view, or the part its grouping covers), shrunk
  to fit the pane; the divider between the list and the preview can be dragged.
* Template properties (model): in the template project (patterns.archimate), right-click a grouping (on a view or in
  the model tree) > Template properties... opens a wizard that makes it a technology stack (element types it fits and
  the properties the element must have) or a pattern (relationship types, what the source, target and relationship
  must have, all optional), showing what it has now and warning when it holds no {source} (or no {target} for a
  pattern); Save writes `template` and the matching rules as the grouping's properties, and its name, in one undo
  step. Own switch in Features.
* Template documentation (model): in the Patterns and Technology stacks windows, a read-only Documentation box under
  the preview shows the documentation of the selected template's view in the patterns model (for a template held by a
  grouping, the view holding it).
* Auto-update plugin: "Auto-update plugin" in the plugin's top menu installs the newest build found in the folder the
  plugin was built in (its `target/` folder, written into the plugin when it is built) and restarts Archi, doing what
  Help > Manage Plug-ins > Install... does without the file dialog, the install status and the restart question
  (Archi still asks to save changed models). When no newer build is there, it says the plugin is up to date. It has
  its own switch in Features...
* Technology stacks window buttons (model): the Technology stacks window has four buttons. Import source element
  (was Import template) creates a new element fitting the selected stack, asking its type when the stack fits
  several. Import template pastes the template onto the open view as it is drawn, nothing filled (`{source}` and
  elements named with a placeholder are new copies named as in the template). Apply template asks which element
  drawn on the view, of a type the stack fits, it is applied to. Close closes the window. The Patterns window is
  unchanged
* Generate stops first on missing properties (model): when the copied elements or connections miss a property of the
  rule's `requiredProperties` or `requiredConnectionProperties`, Generate now stops before applying technology
  stacks and patterns, so it no longer asks which stack or pattern to apply before saying the view can't be generated
* Auto-update reloads the same version: when the newest build has the same version as the running plugin (rebuilt
  without a version bump), Auto-update plugin reloads it instead of saying it is up to date: its jars replace the
  running ones (the old jar deleted first, then the new one written, so the running Archi isn't disturbed) and Archi
  restarts with `-clean`, so it drops what it cached of the plugin. On Windows, Archi keeps the running jar locked,
  so a same-version build can't be reloaded there (it says so and changes nothing). A build older than the
  running plugin is still left alone
* Prettify lays out the view (visuals): after its tidying (merging figures drawn twice, nesting parts, removing
  duplicate connections), Prettify diagram now lays the whole view out, so it all shows on the screen with linked
  figures close by and as few crossing connections as it can. Figures go in rows following the ArchiMate layers
  (motivation, strategy, business, application, technology, implementation) and the connections' direction (what
  serves or realizes below what it serves or realizes); a flow or triggering in one layer keeps its figures side by
  side in one row, in the flow's order; an association in one layer stays side by side or one above the other as it
  was drawn. The order in each row is chosen for the fewest crossings, each figure is pulled close to what it is
  linked to, and a connection crossing rows bends around the figures between its ends. What a figure (zone, node,
  grouping) holds is laid out the same way inside it, and the figure is sized to fit. Separate groups of linked
  figures, then figures linked to nothing, are packed into a block shaped like a screen, from the view's top-left
  corner; notes linked to nothing (titles, legends) go in a row on top. Running it again on a laid-out view changes
  nothing. Also when Generate runs Prettify. Only the view changes; Edit > Undo puts it back
* Prettify fits elements to their names (visuals): before laying the view out, Prettify diagram sizes each element
  holding nothing to show its name, measured in the font Archi draws it with: the smallest width, from Archi's
  default size up to twice its width, at which the name fits (wrapped on words, clear of the type icon) in the
  default height; a longer name keeps that width and makes the element taller. Never smaller than Archi's default
  size, so an element larger than its name needs shrinks back to a healthy size, except an empty grouping or location
  (often an area left to fill), which only grows. A figure holding others is made wide enough for its name. Junctions
  and notes keep their size
* Patterns on a stack's relationships (model): Generate now applies the patterns to the relationships, and matches the
  properties, that the technology stacks add on the same run (they used to show up only on a second generation)
* Skip elements without a property (model): a generate rule's `skipWithoutProperties` leaves out of the new view the
  elements of a type that miss a property (or have it empty), with their connections, and the report names them; the
  technical view's rule now leaves out components and data objects without a `technology-stack` (it used to refuse
  to generate). See `generate.md`
* Pattern connection properties (model): when a pattern draws a connection between `{source}` and `{target}`, applying
  it copies that connection's properties onto the real relationship between the two elements (added when missing, the
  value replaced when it differs), in the same undo step. See `patterns.md`
* Squarer Prettify layout (visuals): Prettify diagram keeps the view about the screen's shape instead of one long
  row: each ArchiMate layer gets rows of its own (applications above technology), a row too long is split into a
  new row below, and connections between figures nested in different networks or nodes no longer line those
  containers up in one long row, so a network holding many nodes lays them out as a grid; still stable when run again
* Technology stack on right-click (model): right-click an element (on a view or in the model tree) > Technology stack
  lists the `technology-stack` values of the technology stack templates of the patterns model that fit it: the
  templates of its type whose access-channel matches the element's (all of them when the element has no
  access-channel). Choosing a value sets the element's `technology-stack` property, Clear removes it; one undo step.
  Find my properties is no longer on the right-click menus (it stays in the Archi Toolbox menu). See `patterns.md`.
* Generate requires access-channel (model): the Application to technical rule stops, listing the elements, when an
  application service it would copy has no access-channel, so the technology stacks (which match on it) are always
  applied. Fill it in (Set access channel) and generate again. See `generate.md`.
* Backstage catalog preview (connectors): the Backstage catalog window has a pane on the right of the results that
  previews the clicked Component or API (kind, type, lifecycle, system, owner, tribe, tags, the element it is in the
  model as, description, the APIs and components it links to, whether an API has a definition, its Backstage page),
  with a draggable divider.
* Properties... on right-click (model): Set status, Set access channel, Set vital and Technology stack are grouped
  in one "Properties..." submenu of the right-click menus (model tree and views), next to Archi's Set Concept Type;
  it shows only the ones that apply to the selection, and is hidden when none does.
* Status note on loaded components (connectors): components and APIs drawn on the view by an import from Backstage
  (catalog or Load from Backstage) whose status is one with a note, such as Status New, get their status note in the
  top-left corner, as Set status draws it, in the same undo step (when the Status notes feature is on).
* Status note on new elements (model): an element created on a view (e.g. a new application component from the
  palette) gets its status note right after its default properties are added, so a new application element with
  Status New shows its "N" note at once (when the Default properties and Status notes features are on).
* Validation rules in the patterns model (model): validation rules are no longer JSON files in `config/model/rules/`:
  each rule is a view (or grouping) of the patterns model with `template` = `rule`, which draws what breaks it
  ({source}, {target} and the relationship between them; {source} alone for an element or whole-view rule). The
  properties drawn are conditions, the rule's own properties set its severity, scope, checks and fix, and its
  documentation explains it. See `rules.md`.
* Validation rules window (model): Archi Toolbox > Validation rules... lists every rule, active or not (filter by
  state and diagram type, search, sortable columns), and shows the selected one's picture, what it checks, its fix,
  its documentation and its links to outside sources.
* Rule diagram type scope (model): a rule's `diagramType` property lists the diagram types it applies to; a rule
  without one applies to every view. Validate checks each view as its own diagram type, or all of them as one type.
* Inactive rules (model): a rule with `active` = `false` stays listed (greyed out) in Validation rules... but is not
  checked by Validate.
* Rule pictures and documentation (model): the Validate window shows, under the broken rules, the selected rule's
  picture (its view in the patterns model), documentation and links; double-click a row to open its view with the
  elements selected.
* Rule links (model): a rule's `link` properties (`https://...` or `label | https://...`, one per link) and the
  addresses in its documentation open in the browser from the Validate and Validation rules windows.
* Create and edit rules in Archi (model): in the patterns model, Create new template view > Validation rule... draws
  a new rule from a window (name, severity, diagram types, what breaks it, fix, documentation and links), and
  right-click a rule's view or grouping > Rule properties... edits it, as one undo step.
* rules.json (model): the build checks every rule of the patterns model (a mistake stops it, naming the rule) and
  writes them all into `rules.json`, in the plugin and in `target/rules.json`.
* Rule migration (model): `mvn package -Dmigrate.rules` turns the old `config/model/rules/` files into rule views of
  the patterns model (the model is backed up first, the folder renamed `rules.migrated`); without it, the build
  stops while the old folder exists.
* Load file from git (connectors): "Load file from git..." in the plugin's top menu asks for a git repository's
  https:// URL, a branch or tag (empty for the default branch), the file's path, a username and a password (or
  personal access token), reads the file from git and shows it; "Save as..." writes it to disk. Only the branch's
  last commit is fetched, into a temporary folder that is deleted afterwards. A file's address copied from GitHub,
  GitLab, Gitea or Azure DevOps can be pasted as the URL. The URL, branch, path and username are remembered; the
  password is never saved. It uses the JGit library that comes with Archi.
* Technical and application patterns (model): a pattern of the patterns model is now a technical pattern
  (`template` = `technical-pattern`: how an application link is built in the technology layer, applied by Apply
  pattern and Generate) or an application pattern (`template` = `application-pattern`: a standard way of building
  an application service, described by its name and documentation). Every build turns the patterns model's
  `template` = `pattern` into `technical-pattern` in the file (a copy is kept as `.before-pattern-kinds`).
  Create new template view has Technical pattern... and Application pattern...; the top menu's Patterns... is now
  Technical patterns.... See `patterns.md`.
* Suggest application patterns (model): Archi Toolbox > Suggest application patterns... (and the top menu) ranks
  the application patterns for each application service typed in or selected, by meaning (lower case, stemming, a
  synonym list, stop words, TF-IDF and cosine similarity), and shows the top 3 with a score from 0 to 1 and the
  matched terms behind it. Accept links the service to the pattern in the model (an association to a grouping
  named after it, one undo step), Dismiss hides it; nothing is applied otherwise. The synonym and stop-word lists
  are text files in `config/model/patterns/pattern-suggestions/`, read again at each Refresh without a rebuild. Ships with
  ten sample application patterns and a sample model of ten services (`samples/application-services.archimate`).
  See `pattern-suggestions.md`.
* Preferences (plugin): "Features..." in the plugin's top menu is now "Preferences...", a window in tabs. The Features
  tab switches the plugin's features on and off as before. The Pattern matching tab edits the lists of Suggest
  application patterns in two sub-tabs, Synonyms and Stop words, with a live count of groups and words, warnings
  (a term in two groups, a group of one term), "Reload from file", "Use the plugin's copy", and a "Try a text" line
  showing how a text is read with the lists as edited. OK saves them in `config/model/patterns/pattern-suggestions/` (or in
  Archi's workspace when the build's config folder is not on the computer); Suggest application patterns uses them
  at its next Refresh, and its "Edit lists..." button opens this tab.
* Application patterns in Generate (model): a `connect` entry of a generate rule can have `"applicationPatterns": true`
  (or `{ "minScore": 0.35 }`). When an application service has no component realizing it, Generate first looks for
  an application pattern: the one the service follows (accepted in Suggest application patterns), else the one whose
  name matches the service's name best, with a score of at least 0.35. The pattern is applied with the service as
  its `{source}`: its components are found by name or created and realize the service, drawn below it. A service
  connected to the matched one on the view gets its components linked to the pattern's, with the same relationship
  type and direction (the matched side being the application the pattern made). Without a match, the
  `<service> component` is created as before. The sample `Business to application.json` turns it on. See `generate.md`.
* Suggest application patterns on a view (model): run on an open view (figures or the background selected) or on a
  view selected in the model tree, the window lists only the application services drawn on it (the selected ones,
  when figures are selected) and has a "New service" line to type a service the view doesn't have yet. Accept links
  the service to the pattern and, with "Draw the pattern on the view" ticked, draws the pattern on the view: a new
  service is created (or the model's one of that name taken) and drawn first, the pattern's components realize it,
  and a service connected to it gets its components linked to them, all in one undo step. See `pattern-suggestions.md`.
* Template folders (model): a folder of the patterns model's Views folder can have the `template` property
  (`technical-pattern`, `application-pattern`, `technology-stack`, `view` or `rule`); every view inside it, in its
  subfolders too, without a `template` property of its own takes that kind (the nearest such folder counts, a view's
  own property wins). The build notes which views each folder gives its kind to; Archi
  Toolbox's template tools (Rule properties..., Create new template view's name check) read it the same way. See
  `patterns.md`.
* Invalid templates skipped (model): a view, grouping or folder of the patterns model whose `template` value is not a
  known kind (or which has the property twice) no longer stops the build: it prints a configuration warning naming it
  and its value, and leaves it (or, for a folder, its views without their own value) out of the plugin.
* Several access channels (model): right-click > Set access channel has "Several...", a list of the access channels
  with checkboxes (those every selected element already has ticked). OK sets the ticked ones as a comma-separated
  list, e.g. `customer, employee`, in the order of `access-channel.json`; an element keeps the specification it has
  for a ticked channel (`customer.app` stays); none ticked clears it. One undo step. The submenu ticks each channel
  all the selected elements have in their list; choosing a single channel still replaces the whole value.
* Broken validation rules skipped (model): a validation rule of the patterns model with a mistake (e.g. no `{source}`,
  an unknown severity, diagram type or element type) no longer stops the build: a configuration warning names the
  rule and the mistake, and the rule is left out of `rules.json` until it is fixed.
* Template folder properties (model): a view in a folder of the patterns model with a `template` property takes all
  of that folder's properties (and those of the folders in between, the nearest winning, its own always winning), not
  only the kind; in Archi, a view or folder created in such a folder gets those properties written into its
  Properties tab. See `patterns.md`.
* Template menu (model): right-click a view, grouping or folder of the template project (`patterns.archimate`) >
  Template > Technical pattern, Application pattern, Technology stack, View template or Validation rule sets its
  `template` property (None removes it); the current kind is ticked, or marked "(from folder)" when inherited.
* Broken templates skipped (model): a template of the patterns model with a mistake (a technology stack without
  matching rules, a pattern without its `{source}` or `{target}`, a view template with an unknown diagram type...) no
  longer stops the build: a configuration warning names it and the mistake, and it is left out of the plugin until
  it is fixed, as broken validation rules are.
* Template status (model): a template of the patterns project can have a `status` (invalid, new, ready for review,
  validated, published), set with right-click > Template status; invalid and new templates are not built into the
  plugin, no status counts as published, new template views start as new, and the status is never a matching rule.
  See `patterns.md`.
* Archi Pattern Toolbox (model): a menu next to Archi Toolbox to view and manage the patterns project: Patterns by
  status... (templates by status, kind and text with their picture, properties, `{source}`/`{target}` properties and
  the problems the build would skip them for; Set status, Mark problems invalid, Open view), Ongoing requests...,
  Request new pattern / technology stack and Open patterns project. See `patterns.md`.
* Applied patterns on generated views (model): a view made by Generate lists the patterns and technology stacks it
  applied in its properties ("Applied patterns", "Applied technology stacks"). See `generate.md`.
* Pattern requests (model): Archi Toolbox > Request new pattern / technology stack draws a view with the template's
  properties, its starting content and short notes on what to fill in; right-click it > Submit pattern request...
  pushes it (as its own .archimate file with a request.json) to a new branch of the git repository of
  `config/connectors/pattern-requests.json`; Archi Pattern Toolbox > Ongoing requests... lists the request branches
  and opens them. See `patterns.md`.
* Remember git password (connectors): Submit pattern request, Ongoing requests and Load file from git have a
  "Remember password" box: once signing in works with it ticked, the username and password (or token) are kept,
  encrypted, in Archi's secure storage (macOS Keychain, Windows account, or Archi's master password on Linux), one per
  host, and filled in next time; Forget removes them. Nothing is written in plain text. See `patterns.md`.
* Pattern request descriptions (model): Submit pattern request opens the Markdown editor on a description of each
  request, starting from its kind's template in `config/model/patterns/pattern-request-templates/` (one description per
  pattern or technology stack, kept as the view's documentation); several request views can be submitted together,
  each in its own folder of the branch with its `.archimate`, its `.md` description and a `request.json`. Ongoing
  requests and Patterns by status show the descriptions as Markdown for reviewers. See `patterns.md`.
* Sync patterns (connectors): the patterns (technical and application patterns, technology stacks, view templates,
  validation rules) are downloaded from the release branch of the repository of
  `config/connectors/pattern-requests.json`, kept in Archi's settings and used in place of the built-in ones;
  Archi checks for newer ones in the background when it starts, and the Sync patterns button in the toolbar (with a
  small progress bar) or Archi Pattern Toolbox > Sync patterns does it on demand. Every build writes what to publish
  into `target/patterns-release/`. See `patterns.md`.
* Git sign-in kept (connectors): Sync patterns, Submit pattern request and Ongoing requests ask the git password (or
  token) once, keep it in Archi's secure storage and use it without asking; when the server refuses it (expired or
  changed) they ask again, saying why. Archi Pattern Toolbox > Patterns repository sign-in... replaces it. See
  `patterns.md`.
* Shared patterns repository (connectors): Sync patterns and pattern requests use one git configuration,
  `config/connectors/pattern-requests.json` (new `releaseBranch`, `releaseFolder` and `checkAtStartup`; no more
  `patterns-repository.json`), so one repository and one sign-in. Archi only reads the base and release branches and
  only pushes new branches starting with `branchPrefix`, so those branches can be protected on the git server; a
  push the server refuses (a protected branch, no right to create branches) is explained. See `patterns.md`.
* Several targets and source drawn twice (model): a technical pattern can have several targets, `{target1}`,
  `{target2}`... (each with its own type and matching rules, `target1.<property>`), applied to one relationship from
  the source to each; Generate tries those patterns first, on each source's relationships, then the single-target
  patterns on the relationships left; Apply pattern and Technical patterns... handle them too. A pattern or
  technology stack can draw `{source}` several times, each figure with its own label: the source's figure is used
  for the first, a new figure of the source is drawn for each other. See `patterns.md`.
* Applications CSV (model): a CSV of the organisation's applications, `config/model/applications/applications.csv` (or any file with
  `-Dapplications.file=<path>`), is built into the plugin. It needs a `name` and a `definition` column, and can have a
  `backstage` reference (e.g. `component:default/crm`) and any other column. `config/model/applications/find-my-application.json`
  names the columns and sets the separator (`,`, `;`, tab or auto), how many applications are listed and the lowest
  score. The build stops without a name or definition column, and warns about rows with no name or a repeated name.
  See `find-my-application.md`.
* Application referential (model): Archi Toolbox (menu bar) > Application referential... finds the CSV's applications by
  name, or by how close their name and definition are in meaning to what you type, as you type. It uses the matching of Suggest
  application patterns (stemming, synonym and stop-word lists, TF-IDF), with a score from 0 to 1, the matched terms,
  and whether the model has the application. The selected one shows its definition and other columns. See
  `find-my-application.md`.
* Look up in Backstage (connectors): in Application referential, Look up in Backstage calls the Backstage of the
  repository connector for the selected application and shows its answer: the address called, the HTTP status, the
  entities found (name, title, kind, type, lifecycle, owner, system; description, tags, APIs and page of the selected
  one) and the raw JSON. Open in Backstage opens its page, and Import into model brings it into the active view's
  model. Where to look is set in `config/connectors/application-lookup.json`: the `path` after the Backstage's URL
  (placeholders `{kind}`, `{componentType}`, `{name}`, `{title}`, `{namespace}`), the `kind` (component) and the
  `componentType` (the Component's `spec.type`, e.g. service). An application with a `backstage` reference in the CSV
  is read by that reference. Read only. See `find-my-application.md`.
* Linked patterns (model): a technical pattern or technology stack whose source is named `{CRM}` (an appName or
  shortAppName of the applications CSV, e.g. `{appl-oppo}`) is linked to the application component CRM, and is still the source everywhere.
  Right-click an application component > Linked patterns... (also from Application referential) lists the patterns and
  stacks linked to it, with a preview and documentation. Apply pattern draws the selected one on the active view with
  the application as `{source}`. It first asks for each target, offering the elements the application is already
  related to and creating the ones you type. One undo step. See `find-my-application.md`.
* Sync patterns button without icon (connectors): the Sync patterns button in the toolbar, next to its progress bar,
  shows only its "Sync patterns" text; the circular-arrow icon, which didn't display well on Windows, is gone.
* Application-named sources (model): a pattern's or technology stack's source is named after its application in braces,
  `{appl-oppo}`, instead of `{source="appl-oppo"}`; the name is checked against the applications CSV (appName or
  shortAppName) by the build and in Archi, and the older form is still read. See `find-my-application.md`.
* Pattern matching lists always reachable (plugin): in Preferences > Pattern matching, the Reload from file and Use the
  plugin's copy buttons sit above the Synonyms and Stop words lists, and the check under a list and the Try a text
  result keep a fixed height and scroll, so a long list or many warnings no longer push the buttons out of reach.
* Applications CSV columns and sync (model): the applications CSV now has the columns `shortAppName`, `appName`,
  `appId`, `category`, `status`, `shortDescription` and `fullDescription` (only `appName` and one description are
  needed; `columns` in `config/model/applications/find-my-application.json` maps them, replacing `nameColumn` and
  `definitionColumn`). Application referential matches the names and both descriptions, and lists the short name,
  category and status. Look up in Backstage has `{shortName}` and `{id}` placeholders, and Linked patterns counts
  both names. The build writes the applications as `applications.xml` into `target/patterns-release/`, next to
  `rules.json`. Published on the patterns repository's release branch, Sync patterns brings it to every Archi with
  the patterns; until then the plugin's own copy is used. See `find-my-application.md`.
* Documentation folder (build): the feature pages (`patterns.md`, `rules.md`, `generate.md`, `find-my-application.md`,
  `find-my-properties.md`, `folder-structures.md`, `pattern-suggestions.md`, `property-propagation.md`,
  `features-map.html`, `pattern-sync.html`) are now in `docs/`, where the "See ..." references above point. The
  plugin's XML reading, property lookups and model-matching keys are shared helpers (`Xml`, `PropertyValues`,
  `DuplicateNames.key`) instead of a copy in each class. Nothing changes in Archi.
* Clean technical properties (model): right-click elements, relationships, views or folders > Archi Toolbox > Clean
  technical properties... removes the properties the technical setup leaves on the model, listed in
  `config/model/properties/clean-technical-properties.json` (read when the plugin is built). Each entry has a
  `propertyName`, an optional `value` (only that value is removed), `on` (any of `elements`, `relationships` and
  `views`; all three when left out) and optional `elementTypes`. The sample removes Generate's `Applied patterns` and
  `Applied technology stacks` on views and `derived` = `true` on relationships. A view also cleans what is drawn on
  it, a folder everything in it. It lists what will be removed and asks first; one undo step
* Grouped configuration: the files of `config/model/` are now in folders: `patterns/` (patterns.json, the patterns
  model, pattern-request-templates/, pattern-suggestions/), `applications/` (applications.csv,
  find-my-application.json), `properties/` (defaultProperties, property-propagation,
  find-my-properties, clean-technical-properties), `set-values/` (status, vital, access-channel), `views/`
  (diagram-types, frameworks, generate/) and `folders/` (folder-structures, init-folder); `useful-links.json` moved
  to `config/connectors/`. The build moves the files of a `config/` in the old layout to their new place (keeping
  them as they are) and warns about a file found at both places
* Menus by purpose: the plugin has four menus in the menu bar. "Rules & patterns" has Sync patterns, validation,
  patterns, pattern requests and the patterns project (it replaces the Archi Pattern Toolbox menu). "Advanced search"
  has Application referential, Find my properties, Search repository and Backstage catalog. "Archi Toolbox" manages the
  model: import, clean up, update, documentation (with Useful links) and Help! My project won't load. "Archi Toolbox
  vX.Y.Z" has the version, Preferences and Auto-update. Entries that were only on right-click (Validate, Remove unused
  elements, Import into other model...) act on the current selection; the right-click menus are kept
* Features page (documentation): `docs/features.html` shows the features laid out as in Archi's menus, with what each
  one does, what to select and where it is documented, and a search box
* Report a bug (plugin): "Archi Toolbox vX.Y.Z > Report a bug..." asks what happened and opens a new GitHub issue of the
  toolkit's repository in the browser, filled in with it and the plugin, Archi, system and Java versions. The plugin's
  last errors in Archi's log are added only when ticked, and can be edited first, as issues are public. Nothing is sent
  before the issue is submitted on GitHub; a report too long for the browser's address is copied, to be pasted
* In progress menu: a fifth menu in the menu bar for the features still being worked on: Suggest
  application patterns, Propagate properties, Apply frameworks, Sync, Load file from git and Import Swagger. Useful
  links, Open patterns project and Help! My project won't load are now in "Archi Toolbox vX.Y.Z"; the right-click
  menus are unchanged
* Publish HTML pages (connectors): "Archi Toolbox > Publish HTML pages" takes the HTML pages of the selected views
  through three steps: "Promote to central repo" pushes them to a git repository, "Validate the diagrams" checks the
  views against the validation rules (a broken rule of severity Error blocks), "Promote to archived repo" copies the
  validated pages to the archived repository. The texts, repositories, branches and folders are in
  `config/connectors/html-publication.json`, published with the patterns so Sync patterns brings them from the patterns
  repository; without a `repository`, the patterns repository is used. The state (promoted, validated, archived) is in
  a .json file next to each page, and in the view's `publicationState` property. See `docs/html-pages.md`
* Import into other model: folder lookup (model): the imported views, elements and relationships go into the matching
  folder of the chosen model, even when it is numbered ("1. Context"), written with other case, hyphens or accents,
  renamed or moved since it was copied (same id), or inside other folders. With several matches none is used: the
  folders are created as in the source. "Put the views in a new folder named:" uses that folder when the Views folder
  already has it. The report lists the folders found elsewhere. See `docs/folder-structures.md`
* Propose services (model): In progress (menu bar) or right-click > Archi Toolbox > Propose services... adds the steps
  of a business process, typed or taken from the selected process or view, and proposes for each the application
  patterns matching its name as application services (same matching and 0.35 minimum score as Generate; a step with no
  good match says so). Apply adds the ticked steps and services, each service serving its step and following its
  pattern, reusing what the model has, and draws them on the view, in one undo step. See `docs/propose-services.md`
* Quick import from git (connectors): Archi Toolbox (menu bar) > Quick import from git... takes the link of a git
  repository (its address for cloning, or a web page of it, with its branch), reads its views with the git sign-in kept
  in Archi's secure storage (asked when there is none), and asks which views to import into which open model. It reads
  models published with coArchi (`model/` and `images/`) and `.archimate` files, without opening them. The import is that
  of Import into other model: merges, matching folders, one undo step. See `docs/quick-import.md`
* Import into other model: subfolders (model): a `/` in "Put the views in a new folder named:" makes a subfolder
  (`Sales/Orders`); the folders already there are used. Also in Quick import. See `docs/folder-structures.md`
* Quick import into the selected folder (connectors): with a folder selected in the model tree, Quick import from git...
  starts with that folder's model and, for a folder inside Views, puts the views in it; both can be changed in the
  window. See `docs/quick-import.md`
* Quick actions: "Quick actions", at the top of the right-click menus of views and the model tree, holds the few
  actions that fit what is selected (an element, a relationship, a view, a folder of the Views folder, the model).
  Ctrl+Shift+A (the Control key on macOS too) pops the same menu up next to the selection
* Search actions: Alt+Enter (also in Quick actions and Advanced search) opens a text box: type what you want to do and
  press Enter to run the best match. It finds the entries of the menu bar and of the selection's right-click menu, Archi's
  own (marked "native") and the plugin's (marked "toolbox"), with other words and typos allowed; those that don't apply to
  the selection are greyed out. Alt+Enter no longer opens Archi's Properties, which keeps its menu entry (and Cmd+I on macOS)
* Migrate (model): right-click an application component (on a view or in the model tree) > Migrate... (also in Quick
  actions) moves it to another technology stack, chosen among the technology stacks that fit it and those its model
  uses, or typed. For everything attached to it, the component itself changes; for only the ones ticked, a new
  component on the new stack takes over their relationships and is drawn next to the old one, which stays as it is.
  What is attached keeps its own stack. One undo step. See `docs/migrate.md`
* Application architecture overview (model): right-click an application architecture view in the model tree > Generate >
  Application Architecture Overview Diagram (on the open view: Quick actions > Generate) makes a new view with only its
  application components and data objects, and the connections between them. It is a sample generate rule
  (`Application to overview.json`). See `docs/generate.md`
* Learnt suggestions: Quick actions starts with up to four actions you often use on what is selected, Archi's own (Copy,
  Bring To Front, Select in Model Tree...) and the plugin's (Set status: Deleted...), learnt from the actions you run,
  from any menu, shortcut or Search actions. Only counts per kind of situation are kept, on this computer, without any name.
  Preferences > Features switches it off; Preferences > Quick actions forgets what was learnt. See `docs/quick-actions.md`
* Copy to clipboard (visuals): "Copy to clipboard" puts the open view, or the selected views and folders, on the clipboard as a
  section to paste into a Word document, with text, images and tables that can be edited in Word. The layout comes from
  the templates in `config/visuals/word-templates/`, one per type of view (named after its `diagramType`, else
  `Default.md`), where `{element.Status}` shows a property. It is in the menu bar's Archi Toolbox, in Archi Toolbox on
  right-click in a view, on right-click on views in the model tree, and in Quick actions. See `docs/copy-for-word.md`
* Broken rules in Copy to clipboard (visuals): Copy to clipboard first checks the views with the rules of their diagram type and,
  when errors or warnings are found, lists them in the Validate window with their Fix buttons; its Copy to clipboard button then
  copies the views. `{rule.name}`, `{rule.found}`... in a template's table list the rules still broken (the "Broken rules"
  section of the sample templates). Info rules are left out. See `docs/copy-for-word.md`
* Combine diagrams of the same type (model): "Combine diagrams of the same type..." makes one new view with what is on the
  ticked views of a diagram type: each element drawn once (or once in each figure it is nested in), with every relationship,
  group and note of those views, which are not changed. Prettify diagram then lays it out. It is only in Quick actions (on a
  view, a folder or the model) and in Search actions. See `docs/combine-diagrams.md`
* Release: Preferences > Release chooses where newer versions of the plugin come from, among the releases of
  `config/connectors/releases.json` (a local folder or a git repository) or the build folder. Auto-update plugin installs from
  it. With a git release, Archi also looks for a newer version when it starts, after the patterns, and asks: Update and
  restart, Later or Skip this version. See `docs/releases.md`
* Manage patterns and the Admin flag (model): Rules & patterns > "Patterns by status..." is now "Manage patterns...", and is
  only shown when Admin is ticked in Preferences > Release (off by default). See `docs/releases.md`
* Search patterns (model): Rules & patterns > "Search patterns..." replaces Technical patterns..., Technology stacks... and
  Linked patterns... in this menu: one window to find the plugin's technical patterns, technology stacks and application
  patterns (built in, or from Sync patterns) by kind and text, with their picture, properties and documentation. Apply
  template, Import source element and Import template work as before. With an application component selected, "Only linked
  to" lists its linked patterns; Linked patterns... stays on right-click. See `docs/patterns.md`
* Sample technology stacks and technical patterns (model): the sample patterns model has ten stacks (relational-database,
  no-sql-database, redis, object-storage, java-internal-framework, python-service, batch, COTS, kafka, single-page-app), each
  in its own micro-segmented zone of a landing zone, and ten technical patterns (HTTPS with mutual authentication, API
  gateway at the zone edge, Kafka, database access...) that Generate applies from the Protocol and technology-stack. See
  `docs/patterns.md`
* Pattern overview (model): in Search patterns and Manage patterns, the box under the picture shows what a pattern is matched
  on as coloured chips instead of text: the types and properties of a technology stack, Source → Connection → Target for a
  technical pattern, and the service, access channel, components and definition of an application pattern. See
  `docs/patterns.md`
* Application patterns by access channel (model): an application pattern with an `access-channel` is only suggested, and
  applied by Generate, for services of one of its channels; a service or pattern without one fits all. See
  `docs/pattern-suggestions.md`
* Application names partly typed (model): Application referential lists the applications whose name, short name or id is,
  starts with or contains what you type before those close to it in meaning. See `docs/find-my-application.md`
* Application card (model): Application referential shows the selected application as a card: its names, its category,
  status and presence in the model as coloured chips, its descriptions and other columns, and why it matches as bars. See
  `docs/find-my-application.md`
