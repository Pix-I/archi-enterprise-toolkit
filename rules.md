# Validation rules

`config/model/rules.json` describes the connections that break your modelling rules.
Archi Toolbox > **Validate** has one item per diagram type in the file. Choosing one
checks the selected views (or every view in the selected folders) against that diagram
type's rules, and lists every broken rule in a window. A rule can come with a **fix**,
which is applied with one click.

The file is read when the plugin is built: rebuild and reinstall the plugin after a
change. The build stops with a clear message when the file has a mistake.

## The file

The file is an array of diagram types. Each one has a name and its rules:

```json
[
  {
    "diagramType": "Application Architecture Diagram",
    "rules": [
      {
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
  }
]
```

### Diagram type

`diagramType` is a free name, shown in the Validate menu. It is not linked to Archi's
viewpoints: you choose which rules a view is checked against when you run Validate. Each
name can be used once (upper and lower case count as the same).

### What a rule matches

A rule describes a connection that **breaks** the rules. It matches a relationship drawn
on a view when all of these hold:

| Field | Required | Matches |
|---|---|---|
| `elementType` | yes | The type of the relationship's source element. |
| `elementProperties` | no | Properties the source element must all have, as `{ "key": ..., "value": ... }`. |
| `connectionType` | yes | The type of the relationship. |
| `targetElementType` | yes | The type of the relationship's target element. |
| `targetProperties` | no | Properties the target element must all have. |

Rules are one way: from the source element to the target element. To forbid both
directions, write two rules (see the business and technology layer example below).

**Element types** can be written as:

* an Archi element name, in kebab-case or PascalCase: `application-component` or
  `ApplicationComponent`;
* a group: `$BusinessElements$`, `$ApplicationElements$`, `$TechnologyElements$`,
  `$PhysicalElements$`, `$StrategyElements$`, `$MotivationElements$`,
  `$ImplementationMigrationElements$`, `$OtherElements$`;
* `"any"`: every element type.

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

## The broken rules window

The window lists one row per broken rule and relationship, errors first, then warnings,
then info. Each row shows:

* the severity;
* the rule's number and reason;
* the source element, the relationship and the target element;
* the views the relationship is drawn on;
* a **Fix** button, when the rule has a fix. Its tooltip says what the fix will do.

The window doesn't block Archi, so you can look at the views while you fix them. After
each fix the views are checked again and the list is updated; a line at the bottom says
what the fix did. **Check again** re-runs the check, for example after you edit the model
by hand or undo a fix.

Each fix is one step on Archi's undo stack: **Edit > Undo** reverts it.

## Fixes

`fix` is optional. Its `type` is one of the four below; the display names (`"Update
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

| Field | Required | Meaning |
|---|---|---|
| `element` | no (default `source`) | Which element to change: `source` or `target`. |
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
  the new element. It defaults to the relationship's own type. This is the relationship
  that is moved: it keeps its name, documentation and properties.
* **`target`** (optional): the type of the relationship between the new element and the
  target element. It also defaults to the relationship's own type.

Each new relationship goes from the source to the target side when ArchiMate allows
that, otherwise the other way round. For example, a component realizes its service, so
`"target": "realization"` goes from the target component to the service. If neither
direction is allowed, an Association is used and the window says so.

If the model already has an element of that type and name, it is used instead of a new
one; so is a relationship that is already there. On each view where the relationship
was drawn, the new element is drawn half-way between the two elements (or below the
target when they are in different containers), with the two new connections.

A relationship that other relationships are connected to can't be removed, changed or
moved automatically. The window says so; fix it by hand.

## Examples

These are in `sampleconfig/model/rules.json`, under "Application Architecture Diagram".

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

**Only serving, triggering and flow between application components** ("Application
Integration Diagram"): anything else is an error, and the fix changes it to a flow.

```json
{
  "elementType": "application-component",
  "connectionType": { "except": ["serving", "triggering", "flow"] },
  "targetElementType": "application-component",
  "severity": "error",
  "fix": { "type": "update-relationship", "relationship": "flow" }
}
```

**Deleted system software assigned to a node** ("Technical Architecture Diagram"): a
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
