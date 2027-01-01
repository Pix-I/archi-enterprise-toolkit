# Generate

Archi Toolbox > **Generate** creates a view of a diagram type. It is in the model tree's
menu (on a model, a folder or a view) and in a view's menu.

* With a **view** selected (or open), the menu lists only the diagram types that view's
  type connects to: the `connectedDiagrams` of its `diagramType` property, in
  `config/model/views/diagram-types.json` (see [rules.md](rules.md#diagram-types)). A view
  without a known `diagramType` property gets every diagram type.
* With a model or a folder selected, the menu lists every diagram type.

Choosing a type asks for the new view's **name** and the **folder** it goes in (the
Views folder or one inside it). The new view gets the `diagramType` property, so Generate
on it later offers the types it connects to. It opens once created, and Edit > Undo
removes it.

What the view holds:

* When a view is selected and a **generate rule** makes the chosen type from that
  view's type, the new view is a copy of the selected view, without the elements the
  rule removes. It shows the same model elements and relationships (nothing new is created
  in the model), in the same places. The connections of a removed element go with it.
  Anything nested inside a removed element stays, in the same place on the view. Notes
  and groups are kept.
* When figures are **selected on the open view**, only those are copied (and only when
  the rule keeps them), with the connections between them. A selected figure nested in
  one that isn't selected stays in the same place on the view.
* Otherwise (no view selected, or no generate rule for that pair of types) the new view
  is **empty**.

Generate does not draw the diagram type's **view template** (see
[patterns.md](patterns.md#view-templates)) on the views it creates; New > (diagram type) in
the Views folder starts a view from it.

## Generate rules

The rules are in `config/model/views/generate/`, in as many `.json` files as you like. Each
file is an array of rules:

```json
[
  {
    "diagramType": ["Application Architecture Diagram"],
    "from": ["Business Architecture Diagram"],
    "removeElements": ["$BusinessElements$"],
    "keepElements": ["business-actor", "business-object"],
    "description": "Every business element is left out except the actors and the business objects."
  }
]
```

| Field | Required | Meaning |
|---|---|---|
| `diagramType` | yes | The diagram types the rule generates (a list of names from `diagram-types.json`). |
| `from` | yes | The diagram types of the view it generates from (a list). Each must list each `diagramType` in its `connectedDiagrams`. |
| `removeElements` | yes | The element types left out of the new view, written as in the rules: a type (`business-role` or `BusinessRole`), a group such as `$BusinessElements$`, `"any"`, or a list of them. |
| `keepElements` | no | Element types kept even though `removeElements` names them. |
| `connect` | no | Links elements of the new view to elements of another type, e.g. each application service to its application component (see below). |
| `skipWithoutProperties` | no | Elements of a type that miss one of these properties are left out of the new view (see below). |
| `requiredProperties` | no | Properties the copied elements must have before the view can be generated (see below). |
| `requiredConnectionProperties` | no | Properties the copied relationships between two element types must have (see below). |
| `specialize` | no | An Archi specialization given to the copied elements of a type (see below). |
| `applyTechnologyStacks` | no | `true`: the technology stacks are applied to the elements they fit (see below). |
| `applyPatterns` | no | `true`: then the patterns with matching rules are applied to the relationships they fit (see below). |
| `directConnections` | no | Elements linked through nested elements the rule leaves out get a direct connection (see below). |
| `description` | no | A note for whoever writes the rules; Archi doesn't show it. |

### Connect

`connect` is a list of links to add on the new view:

```json
"connect": [
  {
    "elementType": "application-service",
    "connectionType": "realization",
    "source": "application-component",
    "name": "{name} component"
  }
]
```

For each element of `elementType` on the new view:

* every relationship of `connectionType` the model already has between an element of the
  `source` type and it is **reused**: drawn on the new view, with the other element. With
  several, all of them are drawn;
* when there is none, an element named `name` (`{name}` is the element's name, e.g.
  `Payments component`) is linked with a new relationship. An element of that type with
  that name is reused when the model has one (upper and lower case and extra spaces
  ignored); otherwise it is created.

The elements `connect` adds to the view (the next layer) always go **at the bottom**: in
one row below everything copied from the source view, each one under the element it links
to, side by side when there are several, and moved right rather than overlapping another.

Write `"target"` instead of `"source"` when the other element is the relationship's
target. Only the relationship type given counts: a component serving the service isn't
reused by a realization link. A relationship ArchiMate doesn't allow between the two types
is not created; Generate says so. After generating, a message lists the elements it
created; Edit > Undo removes the view and everything created with it.

`"copyProperties"` (optional) lists properties a **created** element takes from the
element it is made for: with `"copyProperties": ["access-channel"]`, a new `Payments
component` gets the access-channel of the Payments service. Elements reused from the model
are left as they are.

### Application patterns in connect

```json
"connect": [
  {
    "elementType": "application-service",
    "connectionType": "realization",
    "source": "application-component",
    "name": "{name} component",
    "applicationPatterns": true
  }
]
```

With `"applicationPatterns": true` (or `{ "minScore": 0.35 }`), an element that has no
relationship to reuse gets an [application pattern](patterns.md#application-patterns)
before Generate falls back to `name`:

1. the pattern the element **follows**: an association to a grouping with the
   `application-pattern` property, as Accept in Suggest application patterns makes;
2. else the pattern whose name and documentation are closest to the element's **name**, the
   way Suggest application patterns ranks them (stemming, synonyms, stop words; see
   [pattern-suggestions.md](pattern-suggestions.md)), among those for the
   element's [access channel](pattern-suggestions.md#access-channel), when its score is at least `minScore`
   (0.35 by default; from 0 to 1). With the sample patterns, *Document archiving* gets
   *Document management* (0.47) and *Monthly reporting* gets *Reporting and analytics*
   (0.36), while *Customer data* (0.32) and *Payments* get none.

The pattern is applied with the element as its `{source}`: each other element drawn on the
pattern is the model's one of that type and name (`{source}` in it replaced by the
element's name, upper and lower case and extra spaces ignored), else a new one, which takes
the `copyProperties` of the element; the pattern's relationships are added between them
(an existing one is reused). The new figures go in the bottom row, under the element, as
`connect`'s do; the pattern's groups and notes are not drawn. Generate's report says which
pattern was applied to which element, and why.

The pattern's **applications** are its elements realizing `{source}` (else those linked to
it, else all it adds). When another element of `elementType` is drawn connected to the
matched one (e.g. *Order intake* serving *Document archiving*), their applications are
linked with a relationship of the same type and direction: *Order intake component*
serving *Document repository*, the matched side being the application its pattern made.
A relationship the model already has is reused; one ArchiMate doesn't allow is reported and
skipped.

The relationships the pattern adds count for `setOnLinked` and `addElements`' `trigger`
like those `connect` adds. An element without a matching pattern gets the element named
`name`, as without `applicationPatterns`. The synonym and stop-word lists are read when
Generate runs, so a changed line counts without a rebuild; the patterns themselves are in
the plugin (rebuild after changing the patterns model).

### Add elements

`addElements` adds an element to the new view when some element on it has a property
value, and links it:

```json
"addElements": [
  {
    "when": { "elementType": "application-service", "key": "access-channel", "value": "customer" },
    "elementType": "application-component",
    "name": "Customer portal",
    "properties": [ { "key": "access-channel", "value": "customer" } ],
    "link": { "connectionType": "serving", "elementType": "business-actor", "name": "Customer" },
    "trigger": {
      "connectionType": "triggering",
      "elementType": "application-component",
      "linkedTo": "business-process",
      "properties": [ { "key": "Protocol", "value": "REST" } ]
    }
  }
]
```

* `when`: the entry applies when an element of `elementType` on the new view has the
  property `key` with `value`, upper and lower case ignored; the property may hold a
  comma-separated list (`customer, employee`), and one item matching is enough. `value`
  can be a comma-separated list too, meaning any of them: `"customer, employee"` matches an
  element with customer or employee. When no element matches, nothing is added.
* `elementType`, `name` and `properties`: the element added. An element of that type and
  name in the model is reused (upper and lower case and extra spaces ignored) and left as
  it is; otherwise it is created with the `properties`. It goes in a row **above**
  everything on the view, over the element it links to (the view moves down when there is
  no room above).
* `link` (optional): a relationship of `connectionType` from the added element to each
  element of `elementType` named `name` on the view (the Customer actor). Generate says so
  when the view has none.
* `trigger` (optional): a relationship of `connectionType`, with the `properties`, from
  the added element to each element of `elementType` linked to a matching element: by a
  relationship in the model, or by `connect` (e.g. the component realizing the service).
  With `linkedTo`, only the matching elements drawn connected, on the source view, to an
  element of one of those types count (the services linked directly to a business
  process).

A relationship the model already has between the two elements is reused (drawn, left as it
is) instead of creating another one, so generating again doesn't duplicate anything. A
relationship ArchiMate doesn't allow is not created; Generate says so. `addElements` runs
after `connect`.

### Set on linked elements

```json
"setOnLinked": [ { "key": "Status", "value": "Modified" } ]
```

Both ends of every relationship the rule **creates** (with `connect` and `addElements`)
get these properties when they have no value for them: new elements, and elements already
in the model that a new relationship now joins (a service that gets a new component, the
actor a new app serves). An element that already has a value keeps it (a component whose
Status is Existing stays Existing); an empty one is filled in. Relationships reused from
the model change nothing. Edit > Undo takes the values off again.

### Technology stacks

```json
"applyTechnologyStacks": true
```

The technology stack templates of the patterns model (views with `template` =
`technology-stack`, see `patterns.md`) are applied to the elements of the new view they fit:
each element is drawn inside its stack (e.g. its server, in the DMZ), and what the stack adds
is created in the model, or reused by type and name. When several stacks fit an element,
Generate asks which one to apply. Once the stacks and patterns are applied, Generate runs Prettify diagram on the new view
(its own undo step), so a zone drawn by several stacks becomes one figure and the whole view
is laid out (linked figures close by, few crossing connections). Leave it out (or
`false`) to apply none.

The new view's properties list what was applied: **Applied patterns** (the technical and
application patterns, comma-separated) and **Applied technology stacks**. They replace those
of the view it was built from, and are left out when nothing was applied.

### Patterns

```json
"applyPatterns": true
```

After the technology stacks, the patterns of the patterns model that have matching rules
(`connectionType`, the properties of the pattern's `{source}` and `{target}`, `source.<property>`, `target.<property>`, and properties of the
relationship itself such as `protocol`, on the pattern's view or grouping, see `patterns.md`) are applied to the relationships of the new view they fit, those the technology stacks just added (and the properties they set) included: the
pattern's elements are drawn and linked to the relationship's two ends, which stay where
they are. When the pattern has no connection straight between `{source}` and `{target}`,
the relationship's own connection is taken off the new view (not the model). When several
fit a relationship, Generate asks which one to apply. Patterns with **several targets**
(`{target1}`, `{target2}`...) are tried first, on each source's relationships to all their
targets; the single-target patterns are then tried on the relationships left. A pattern
can draw `{source}` twice, each figure with its own label: the source's figure on the view is
used for the first one, and a new figure of the source is drawn for each other one (see
`patterns.md`, "Several targets, and the source drawn twice"). Patterns without matching rules
are never applied here. Leave it out (or `false`) to apply none.

### Direct connections

```json
"removeElements": ["$BusinessElements$", "application-service"],
"directConnections": [
  {
    "elementType": "application-component",
    "through": ["application-service", "application-interface"],
    "connectionType": "serving"
  }
]
```

When the rule leaves out elements that sit inside others on the source view (e.g. the
application services drawn inside their components), the links they carried would be lost.
With `directConnections`, two elements of `elementType` linked on the source view through
elements of a `through` type nested in them get a direct relationship of `connectionType`
on the new view, in the same direction:

* CRM holds Customer service, which serves Shop: CRM serves Shop.
* Shop holds Orders service, which serves Customer service inside CRM: Shop serves CRM.

Only `through` elements the rule removes count: when they stay on the new view, nothing is
added. An element linked to itself through what it holds (CRM realizing its own service) gets
nothing. An existing relationship of that type between the two elements is reused; otherwise
one is created in the model, with the property `derived` = `true` and the path it stands for
in its documentation, and the Generate report lists it. A pair ArchiMate doesn't allow the
type between is reported and skipped. Several entries are allowed (e.g. one for components,
one for nodes). Edit > Undo removes the new relationships with the view.

### Elements skipped without a property

```json
"skipWithoutProperties": [
  { "elementType": ["application-component", "data-object"], "properties": ["technology-stack"] }
]
```

An element of `elementType` that misses one of the properties (or has it empty; upper and
lower case of the name are ignored) is left out of the new view, with its connections, as
`removeElements` does: no technology stack or pattern is applied to it. Generate's report
names the elements left out this way. They are left out before `requiredProperties` is
checked, so `requiredProperties` never stops the view for them.

### Required properties

```json
"requiredProperties": [
  { "elementType": "application-service", "properties": ["access-channel"] }
]
```

Every element of `elementType` the new view would copy from the source view must have
each property, with a value (an empty one counts as missing; upper and lower case of the
name are ignored). Otherwise Generate stops before asking anything, and lists the elements
and the properties they miss. Only the elements that would be copied count: with figures
selected, only those.

### Required connection properties

```json
"requiredConnectionProperties": [
  {
    "elementType": "application-component",
    "connectionType": ["flow", "triggering", "serving"],
    "otherElementType": "application-component",
    "properties": ["access-channel", "Protocol"]
  }
]
```

The same check for relationships: every relationship of `connectionType` the new view
would copy, between an element of `elementType` and one of `otherElementType` (in either
direction), must have each property with a value. Otherwise Generate stops and lists the
relationships (their two ends and type) and what they miss.

### Specialize

```json
"specialize": [
  { "elementType": "application-service", "name": "Business support service" }
]
```

Every element of `elementType` copied from the source view gets that Archi specialization
(Tools > Specializations Manager). The specialization is created for the element's type
when the model doesn't have one with that name, and reused when it does. An element that
already has another specialization keeps it, and Generate says so. Elements added by
`connect` are not specialized. A specialization belongs to the element, so it shows on
every view; Edit > Undo removes it with the view.

A pair of diagram types (from, to) can have one generate rule only. The build stops with a
clear message when a rule names an unknown diagram type or element type, when `from`
isn't connected to `diagramType`, or when two rules generate the same pair.

The files are read when the plugin is built: rebuild and reinstall the plugin after a
change. The sample rules are in `sampleconfig/model/views/generate/`; like the validation rules,
they are copied into `config/` only when `config/model/views/generate/` doesn't exist yet.

### Placeholders and regex

In connect's `name`, and in the values of the properties that `addElements`, its
`trigger` and `setOnLinked` set:

* `{name}` is the element's name: the element of the view for connect, the first
  matching element for addElements, the element receiving the property for setOnLinked,
  the trigger's target for a trigger's properties;
* `{cleanName}` is the text between its name's first brackets (`DEMO-a021` for
  `(DEMO-a021) demo app`), or the whole name when it has none;
* `{<property>}` is the value of its property (name case ignored), e.g. `{auid}`.

Any of them can end with a **regex**, `:/regex/`: it gives the regex's first group, or the
whole match when it has no group, and nothing when it doesn't match. In JSON, backslashes
are doubled. The first four letters of the name in the brackets:

```json
"name": "{name:/^\\(([A-Za-z]{4})/} gateway"
```

gives `DEMO gateway` for `(DEMO-a021) demo app`. A placeholder Generate can't fill is left
as written; an invalid regex is listed after generating.

## The sample rules

| File | From | Generates | Leaves out |
|---|---|---|---|
| `Business to application.json` | Business Architecture Diagram | Application Architecture Diagram | Every business element except business actors and business objects |
| `Application to overview.json` | Application Architecture Diagram, Application Integration Diagram | Application Architecture Overview Diagram | Everything except application components and data objects |

`Business to application.json` also connects each application service to the application
components that realize it; when it has none, to the components of the application pattern
it follows or matches by name (`applicationPatterns`), else to a new `<service> component`
(with the service's access-channel). When a service has access-channel customer, it adds a
Customer portal that serves the Customer actor and triggers the components of the
customer services linked to a business process. Every element a new relationship joins
gets Status Modified when it has no Status (`setOnLinked`).
| `Application to technical.json` | Application Architecture Diagram | Technical Architecture Diagram | Every business element |

`Application to technical.json` also applies the technology stacks (`applyTechnologyStacks`).

`Application to overview.json` makes a new view with only the application components and the
data objects of an application view, in the same places, and the connections drawn between
them. The view it is made from stays as it is, and nothing is created in the model. It
generates its own diagram type because a diagram type can't be connected to itself, and only
one rule can make the Application Architecture Diagram from the Business Architecture Diagram.

* The view you start from needs its `diagramType` property (one of the two types above).
  Without it, Generate offers every diagram type but makes an empty view.
* Right-click it in the model tree > Generate or, when it is open, its background > Quick
  actions > Generate. With figures selected, only those are copied.
* Notes and visual groups are kept, as in every generate rule, including the status note (the
  letter badge) of an element left out: delete those you don't want. ArchiMate groupings and
  junctions are elements, so they are left out (what a grouping holds stays).
* Two components linked only through an element left out (a service, an interface, a
  junction) are not linked on the new view. `directConnections` can link them when the
  services or interfaces are drawn inside their components. The sample doesn't use it: it
  creates relationships in the model, and turns every kind of connection (a flow, for
  instance) into the one type it is given. To add it for views where services only serve:

```json
"directConnections": [
  {
    "elementType": "application-component",
    "through": ["application-service", "application-interface"],
    "connectionType": "serving"
  }
]
```
