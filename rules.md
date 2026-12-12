# Validation rules

The folder `config/model/rules/` describes the connections that break your modelling
rules. Each rule belongs to one or more **diagram types** (listed in
`config/model/diagram-types.json`), and Archi Toolbox > **Validate** has one item per
diagram type. Choosing one checks the selected views (or every view in the selected folders)
against that diagram type's rules, and lists every broken rule in a window. A rule can
come with a **fix**, which is applied with one click.

The files are read when the plugin is built: rebuild and reinstall the plugin after a
change. The build stops with a clear message (naming the file and the rule) when a file
has a mistake.

## Diagram types

The diagram types are listed in `config/model/diagram-types.json`:

```json
{
  "diagramTypes": [
    {
      "name": "Business Architecture Diagram",
      "description": "The business layer: actors, roles, processes and the business objects they use.",
      "connectedDiagrams": ["Application Architecture Diagram"]
    },
    {
      "name": "Application Architecture Diagram",
      "description": "The application components, their services and the data they exchange.",
      "connectedDiagrams": ["Technical Architecture Diagram"]
    }
  ]
}
```

| Field | Required | Meaning |
|---|---|---|
| `name` | yes | The diagram type, shown in the Validate and Generate menus. Two types can't share a name (upper and lower case count as the same). |
| `description` | no | What a view of this type shows; the Generate menu shows it as a tooltip. |
| `connectedDiagrams` | no | The diagram types a view of this type leads to. Archi Toolbox > Generate on a view of this type offers only these (see [generate.md](generate.md)). |

The menus list the diagram types in this file's order. A view's diagram type is its
`diagramType` property: Generate sets it on the views it creates, and you can add it by
hand to other views.

## The files

The folder `config/model/rules/` holds the rules, in as many `.json` files as you like:
group them as suits you. Files that don't end in `.json` are ignored. Each file is an
array of rules, and **each rule says which diagram types it belongs to** with
`"diagramType"`, a list of names from `diagram-types.json`:

```json
[
  {
    "diagramType": ["Application Architecture Diagram"],
    "elementType": "application-component",
    "elementProperties": [],
    "connectionType": ["triggering-relationship", "serving-relationship", "flow-relationship"],
    "targetElementType": "application-function",
    "targetProperties": [],
    "severity": "error",
    "reason": "A function can't be triggered, served or fed by another application component",
    "description": "A component reaches its own function through assignment, so this comes from another component.",
    "fix": { "type": "remove" }
  }
]
```

When the plugin is built, the rules of every file are grouped by diagram type. Archi
Toolbox > **Validate** has one item per diagram type that has rules, and checks the views
against all of that type's rules. A rule listing two diagram types is checked for both.
The Validate window names a rule by its file name and its place in the file, e.g.
`Business rules 3` is the third rule of `Business rules.json`.

The build stops when a rule has no `"diagramType"`, when it isn't a list, or when it
names a diagram type that isn't in `diagram-types.json` (the message lists them).

The sample rules are in `sampleconfig/model/rules/`. They are copied into `config/` only
on the first build, when `config/model/rules/` doesn't exist yet, so a file you delete
doesn't come back.

**Before 1.63.0**, each file was one diagram type, named after the file. To update a
rules file, add `"diagramType": ["<the file name, without .json>"]` to each of its rules,
and add that diagram type to `diagram-types.json` (or use another existing type).

**Before 1.50.0**, all the rules were in `config/model/rules.json`, with a
`"diagramType"` and a `"rules"` array per entry. The build now stops while that file is
there: put each entry's `"rules"` in a file of `config/model/rules/`, add the entry's
`"diagramType"` (as a list) to each rule, then delete `rules.json`.

### What a rule matches

A rule describes a connection that **breaks** the rules. It matches a relationship drawn
on a view when all of these hold:

| Field | Required | Matches |
|---|---|---|
| `diagramType` | yes | The diagram types the rule belongs to, e.g. `["Business Architecture Diagram"]` (every kind of rule has it). |
| `elementType` | yes | The type of the relationship's source element. |
| `elementProperties` | no | Properties the source element must all have, as `{ "key": ..., "value": ... }`. |
| `connectionType` | yes | The type of the relationship. |
| `targetElementType` | yes | The type of the relationship's target element. |
| `targetProperties` | no | Properties the target element must all have. |
| `connectionProperties` | no | Properties the relationship itself must all have, e.g. `[ { "key": "Protocol", "value": "REST" } ]`. |
| `requiredProperties` | no | Property names, e.g. `["Protocol"]`. The rule then matches only relationships **missing** one of them (see [Required properties and links](#required-properties-and-links)). |

Property keys are compared ignoring upper and lower case (`Owner` and `owner` are the
same key); values must match exactly, unless the property says `"match": "ignoreCase"`
or `"contains"` (below).

A property's `"value"` can be:

* a text: `{ "key": "Status", "value": "New" }`;
* `null`, for no value: the element doesn't have the property, or only an empty one;
* an array of these, any of which matches: `{ "key": "Status", "value": ["Existing", null] }`
  matches an element whose Status is Existing, or that has no Status.

Two optional fields change how a property is read:

* `"match": "contains"`: the property holds a comma-separated list, as Propagate
  properties writes it (`customer, employee`), and matches when one of its items is the
  value (or one of the values), upper and lower case ignored. `{ "key": "access-channel",
  "value": "customer", "match": "contains" }` matches `customer`, `Customer` and
  `employee, customer`, but not `customers`. The default, `"exact"`, compares the whole
  value.
* `"match": "ignoreCase"`: compares the whole value, ignoring upper and lower case.
  `{ "key": "Protocol", "value": "REST", "match": "ignoreCase" }` matches `REST`, `Rest`
  and `rest`, but not `REST over HTTPS`.
* `"realizedBy"`: element types, written as for `elementType`. The property is read from
  the elements of these types that realize the element, instead of from the element
  itself, and one of them matching is enough. It lets a rule judge a service by its
  component: `{ "key": "access-channel", "value": "customer", "match": "contains",
  "realizedBy": "application-component" }` matches a service realized by a customer
  component, whether or not the realization is drawn on the view. An element nothing of
  those types realizes doesn't match. Not for `connectionProperties`.

Rules are one way: from the source element to the target element. To forbid both
directions, write two rules (see the business and technology layer example below).

**Element types** can be written as:

* an Archi element name, in kebab-case or PascalCase: `application-component` or
  `ApplicationComponent`;
* a group: `$BusinessElements$`, `$ApplicationElements$`, `$TechnologyElements$`,
  `$PhysicalElements$`, `$StrategyElements$`, `$MotivationElements$`,
  `$ImplementationMigrationElements$`, `$OtherElements$`;
* `"any"`: every element type;
* an array of them: `["$TechnologyElements$", "$PhysicalElements$"]` or
  `["application-function", "data-object"]`.

**Connection types** can be written as:

* one relationship: `serving`, `serving-relationship` or `ServingRelationship`;
* an array of them: `["triggering", "serving", "flow"]`;
* `"any"`: every relationship type;
* every type except some: `{ "except": ["serving", "triggering", "flow"] }`.

The relationships are access, aggregation, assignment, association, composition, flow,
influence, realization, serving, specialization and triggering.

### Severity, reason and description

| Field | Required | Meaning |
|---|---|---|
| `severity` | no (default `error`) | How serious the broken rule is: `info`, `warning` or `error`. |
| `reason` | no | Why the connection breaks the rule, shown in the list. |
| `description` | no | A note for whoever writes the rules: what the rule is for, why it exists, what to watch out for. It is never shown in Archi (it isn't even built into the plugin). |

If a relationship matches several rules, each one is listed.

`severity` replaces the old `allowed` field (`yes`, `no`, `exception`). Because every
rule now describes something broken, an "allowed" rule is no longer needed. To say "only
these types are allowed", use `{ "except": [...] }`.

## View rules

A rule with `"count"` is a **view rule**: instead of a connection, it checks the whole
view. It limits how many elements of some types a view may hold, for example to keep a
view readable:

```json
{
  "count": "application-component",
  "max": 9,
  "severity": "warning",
  "reason": "More than 9 application components: the view is becoming too complex, split it",
  "description": "Counts the application components on the whole view."
}
```

| Field | Required | Meaning |
|---|---|---|
| `count` | yes | The element types to count, written like `elementType`: a name, a group, `"any"` or an array. |
| `elementProperties` | no | Count only the elements that have all these properties, as `{ "key": ..., "value": ... }`. |
| `max` | `max` or `min` | The most the view may hold (a whole number, without quotes). |
| `min` | `max` or `min` | The fewest the view must hold. |
| `severity`, `reason`, `description` | no | As for connection rules. |

Each element is counted once, even when it is drawn twice on the view. Elements inside
groups or other elements count too. The rule is broken when the count is above `max` or
below `min`.

A view rule can't have the connection rule fields (`elementType`, `connectionType`,
`targetElementType`, `targetProperties`) or a `fix`: the build stops if it does. View
rules and connection rules can be mixed in one file, and are numbered together.

More examples:

* At most 30 elements of any type: `{ "count": "any", "max": 30 }`.
* At least one application component: `{ "count": "application-component", "min": 1 }`.
* No elements to be deleted: `{ "count": "any", "elementProperties": [ { "key": "Status", "value": "To be deleted" } ], "max": 0 }`.

## Required properties and links

The rules above describe what is wrong. Some checks are about what is **missing**
instead: a property every element of a type must have, or a connection it must have.

### Element rules

A rule with `"requiredLink"`, `"realName"` or a `change-type` fix, or with
`"requiredProperties"` but no `"connectionType"`, is an **element rule**. It checks each element of `elementType` drawn on the view:

```json
{
  "elementType": "application-component",
  "requiredProperties": ["Owner"],
  "severity": "warning",
  "reason": "Every application component needs an owner"
},
{
  "elementType": "application-service",
  "requiredLink": { "connectionType": "realization", "elementType": "application-component" },
  "severity": "error",
  "reason": "A service is realized by a component on the view"
}
```

| Field | Required | Meaning |
|---|---|---|
| `elementType` | yes | The element types to check, written as for connection rules. |
| `elementProperties` | no | Check only the elements that have all these properties. |
| `requiredProperties` | at least one of the three | Property names each element must have. A property that is there with an empty value counts as missing. |
| `requiredLink` | at least one of the three | A connection each element must have **on the view**: `connectionType` (written as for connection rules, `"any"` included) to or from an element of `elementType`. Either direction counts. A relationship that exists in the model but isn't drawn on the view doesn't count. |
| `realName` | at least one of the three | `true`: each element must have a real name (see [Default names](#default-names)). |
| `fix` | no | Only a [Change type](#change-type) fix. With none of the three checks above, the rule lists every element of `elementType` on the view, to change its type. |
| `severity`, `reason`, `description` | no | As for connection rules. |

An element rule can't have `connectionType`, `targetElementType`, `targetProperties`,
`connectionProperties`, or a fix other than Change type. The window shows one row per element and rule, with
what the element lacks (e.g. `CRM: no Owner property` or `CRM service: not linked to
application component on the view`) and the views where it lacks it.

### Default names

With `"realName": true`, an element rule lists the elements that still have no real
name:

* no name, or only spaces;
* the name Archi gives a new element, such as `Application Component` or `Node`;
* either of these with ` (copy)` appended, once or more, as Archi does when you copy
  and paste or duplicate an element: `Application Component (copy)`, `Node (copy) (copy)`
  or `(copy)` alone.

Upper and lower case don't matter. The element's own type's default name always counts.
Another type's default name counts only when it has several words, so a node still
called `Application Component` after its type was changed is listed, but a business
object called `Contract` or `Product` is not. `CRM (copy)` is not listed: it is a real
name. Junctions are never checked, because they have no name. In Archi, the default
names are read from Archi itself, so a translated Archi's names count too.

```json
{
  "elementType": "any",
  "realName": true,
  "severity": "error",
  "reason": "Default names aren't allowed: rename the element to a real name"
}
```

Every sample rule file ends with this rule. Its row reads, for example,
`"Application Component (copy)" (Application Component): default name, rename it`.

### Required properties on connections

On a connection rule, `requiredProperties` makes the rule match only the relationships
that are missing one of these properties. This checks that every flow has a protocol:

```json
{
  "elementType": "any",
  "connectionType": ["flow", "serving", "triggering"],
  "targetElementType": "any",
  "requiredProperties": ["Protocol"],
  "severity": "warning",
  "reason": "A connection must say which protocol it uses"
}
```

A connection rule can also match on the relationship's own properties with
`connectionProperties`, for example a REST connection that triggers something it
shouldn't:

```json
{
  "elementType": "any",
  "connectionType": "triggering",
  "connectionProperties": [ { "key": "Protocol", "value": "REST" } ],
  "targetElementType": "application-process",
  "severity": "error"
}
```

Connection rules keep their fixes (an `update-property` fix can then ask for the missing
value on the source or target element, not on the relationship).

## The broken rules window

The window lists one row per broken rule and relationship, and one row per broken view
rule and view, errors first, then warnings, then info. Each row shows:

* the severity;
* the rule's number and reason;
* the source element, the relationship and the target element; for a view rule, "Whole
  view" with the count and the limit (e.g. `Whole view: 12 counted (max 9)`); for an
  element rule, the element and what it lacks (e.g. `CRM: no Owner property`);
* the views the relationship is drawn on;
* a **Fix** button, when the rule has a fix. Its tooltip says what the fix will do.

The window doesn't block Archi, so you can look at the views while you fix them. After
each fix the views are checked again and the list is updated; a line at the bottom says
what the fix did. **Check again** re-runs the check, for example after you edit the model
by hand or undo a fix.

Each fix is one step on Archi's undo stack: **Edit > Undo** reverts it.

## Fixes

`fix` is optional. Its `type` is one of the five below; the display names (`"Update
property"`) are accepted too.

### Remove

```json
"fix": { "type": "remove" }
```

Removes the relationship from the model and from every view.

### Update property

```json
"fix": { "type": "update-property", "element": "target", "key": "Status", "value": "Active" }
```

Asks you for the new value of a property and sets it. The proposed value is `value`, or
the property's current value when `value` is left out. You can change it before you
confirm; Cancel changes nothing. The property is added when the element doesn't have it.
With `"element": "both"`, the source and the target both get the value, in one step.

When `key` is the status property of `config/model/status.json` (e.g. `Status`), the
status notes follow, as with Set status: the elements' notes are replaced on every view.

| Field | Required | Meaning |
|---|---|---|
| `element` | no (default `source`) | Which element to change: `source`, `target` or `both`. |
| `key` | yes | The property's name. |
| `value` | no | The value to propose. |

### Update relationship

```json
"fix": { "type": "update-relationship", "relationship": "flow" }
```

Changes the relationship to the given type, keeping its ends, name, documentation and
properties, on every view it is drawn on. A specialization for the old type is not
kept. If ArchiMate doesn't allow the new type between the two elements, nothing changes
and the window says so.

### Create object

```json
"fix": {
  "type": "create-object",
  "object": {
    "name": "{target} service",
    "elementType": "application-service",
    "source": "serving",
    "target": "realization"
  }
}
```

Puts a new element between the two elements, and moves the relationship to it:

* **`name`** (required): the new element's name. `{source}` and `{target}` are
  replaced by the names of the source and target elements.
* **`elementType`** (required): one element type (not a group).
* **`source`** (optional): the type of the relationship between the source element and
  the new element. It defaults to the relationship's own type.
* **`target`** (optional): the type of the relationship between the new element and the
  target element. It also defaults to the relationship's own type.

The relationship is **moved** to the new element: of the two new relationships, the one
that keeps the relationship's type takes its name, documentation and properties (the
source side when both or neither keep it). So leave out the side that should keep the
relationship as it is, and set the type of the other one. For example
`"target": "realization"` keeps the relationship on the source side, unchanged, and adds
a realization on the target side.

Each new relationship goes from the source to the target side when ArchiMate allows
that, otherwise the other way round. For example, a component realizes its service, so
`"target": "realization"` goes from the target component to the service. If neither
direction is allowed, an Association is used and the window says so.

If the model already has an element of that type and name, it is used instead of a new
one; so is the other relationship when it is already there (a component realizes its
service only once). On each view where the relationship
was drawn, the new element is drawn half-way between the two elements (or below the
target when they are in different containers), with the two new connections.

A relationship that other relationships are connected to can't be removed, changed or
moved automatically. The window says so; fix it by hand.

### Change type

```json
{
  "elementType": "business-role",
  "severity": "info",
  "reason": "Use a business actor instead of a business role",
  "fix": { "type": "change-type", "elementType": "business-actor" }
}
```

For [element rules](#element-rules) only. Without `requiredProperties`, `requiredLink`
or `realName`, the rule lists each element of `elementType` on the view (e.g.
`"Seller" (Business Role): use business actor instead`). With them, only the elements
that break them are listed, and the fix is offered on those rows.

The fix changes the element to `elementType` (one element type, not a group). It keeps:

* the element's id, name, documentation, properties and features, so links to it from
  outside Archi still find it;
* its folder, when that folder is in the new type's top folder (e.g. a role in
  Business/People stays there as an actor), and otherwise moves it to that top folder;
* its relationships. When ArchiMate doesn't allow a relationship with the new type (an
  actor can't be assigned to another actor), the relationship changes to the closest
  type allowed (as "Import into other model" does for Archi 3 relationships), and the
  window says so;
* its figures on every view, at the same place and size.

A specialization of the old type is not kept. A relationship that has to change type
and has other relationships connected to it can't be changed automatically: the window
says so; fix it by hand.

## Examples

### Business rules

`sampleconfig/model/rules/Business rules.json`: the business layer can't interact with
the technology layer, and interacts with the application layer only through application
services. These rules belong to the Business Architecture Diagram, so Validate checks them
with that type's other rules.

| Rule | Connection | Fix |
|---|---|---|
| 1 | Business → technology or physical element | Remove |
| 2 | Technology or physical element → business | Remove |
| 3 | Business → application component | Connect to the component's service instead |
| 4 | Application component → business | Connect the component's service instead |
| 5 | Business → any other application element except a service | None |
| 6 | Any other application element except a service → business | None |

Physical elements (equipment, facility, distribution network, material) count as the
technology layer, which they extend in ArchiMate.

Rule 3 keeps the relationship and its direction, and moves it to the service "CRM
service", which CRM realizes. For example, Sell triggers CRM becomes Sell triggers CRM
service, and CRM realizes CRM service. Rule 4 does the same the other way round: CRM
serves Sell becomes CRM service serves Sell. Both use the same service, and CRM realizes
it once.

```json
{
  "elementType": "$BusinessElements$",
  "connectionType": "any",
  "targetElementType": "application-component",
  "severity": "error",
  "reason": "The business layer only interacts with application services, not application components",
  "fix": { "type": "create-object", "object": {
    "name": "{target} service", "elementType": "application-service", "target": "realization" } }
},
{
  "elementType": "application-component",
  "connectionType": "any",
  "targetElementType": "$BusinessElements$",
  "severity": "error",
  "reason": "The business layer only interacts with application services, not application components",
  "fix": { "type": "create-object", "object": {
    "name": "{source} service", "elementType": "application-service", "source": "realization" } }
}
```

Rules 5 and 6 cover data objects too, so a data object realizing a business object is
reported. Delete `data-object` from their lists if your models allow that.

### Application Architecture Diagram

These are in `sampleconfig/model/rules/Application Architecture Diagram.json`.

**A function can't be triggered, served or fed by another application component:**
remove the connection.

```json
{
  "elementType": "application-component",
  "connectionType": ["triggering", "serving", "flow"],
  "targetElementType": "application-function",
  "severity": "error",
  "reason": "A function can't be triggered, served or fed by another application component",
  "fix": { "type": "remove" }
}
```

**Application components don't trigger, serve or flow to each other directly:** create
a service of the target component and move the connection to it. For CRM → ERP, this
creates "ERP service": ERP realizes it, and CRM's relationship now goes to it. When a
second component connects to ERP, the same service is used again.

```json
{
  "elementType": "application-component",
  "connectionType": ["triggering", "serving", "flow"],
  "targetElementType": "application-component",
  "severity": "warning",
  "reason": "Application components connect through a service of the target component",
  "fix": { "type": "create-object", "object": {
    "name": "{target} service", "elementType": "application-service",
    "source": "serving", "target": "realization" } }
}
```

**The business layer doesn't connect to the technology layer:** remove the connection.
There are two rules, one for each direction.

```json
{
  "elementType": "$BusinessElements$",
  "connectionType": "any",
  "targetElementType": "$TechnologyElements$",
  "severity": "error",
  "reason": "The business layer doesn't connect directly to the technology layer",
  "fix": { "type": "remove" }
}
```

**An object with `"framework": "old"` doesn't connect directly to a network:** put an
application collaboration in between.

```json
{
  "elementType": "any",
  "elementProperties": [ { "key": "framework", "value": "old" } ],
  "connectionType": "any",
  "targetElementType": "communication-network",
  "severity": "warning",
  "reason": "Objects on the old framework reach the network through an application collaboration",
  "fix": { "type": "create-object", "object": {
    "name": "{source} collaboration", "elementType": "application-collaboration",
    "source": "aggregation", "target": "serving" } }
}
```

**Only serving, triggering and flow between application components** (in
`Application Integration Diagram.json`): anything else is an error, and the fix changes it to a flow.

```json
{
  "elementType": "application-component",
  "connectionType": { "except": ["serving", "triggering", "flow"] },
  "targetElementType": "application-component",
  "severity": "error",
  "fix": { "type": "update-relationship", "relationship": "flow" }
}
```

**Deleted system software assigned to a node** (in `Technical Architecture Diagram.json`): a
warning, and the fix proposes to set its Status to Active.

```json
{
  "elementType": "node",
  "connectionType": "assignment",
  "targetElementType": "system-software",
  "targetProperties": [ { "key": "Status", "value": "Deleted" } ],
  "severity": "warning",
  "fix": { "type": "update-property", "element": "target", "key": "Status", "value": "Active" }
}
```

**More than 9 application components on a view** (in `Application Architecture Diagram.json`): a warning, the view is becoming too
complex (a view rule, see [View rules](#view-rules)).

```json
{
  "count": "application-component",
  "max": 9,
  "severity": "warning",
  "reason": "More than 9 application components: the view is becoming too complex, split it"
}
```

**Application components without an Owner** (in `Application Architecture Diagram.json`):
information only, each component drawn on the view without an Owner property (an element
rule, see [Required properties and links](#required-properties-and-links)).

```json
{
  "elementType": "application-component",
  "requiredProperties": ["Owner"],
  "severity": "info",
  "reason": "An application component should have an Owner"
}
```
