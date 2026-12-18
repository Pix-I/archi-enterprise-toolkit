# Validation rules

The validation rules are **drawn in Archi**, in the patterns model (the "pattern project",
`config/model/patterns/patterns.archimate`, see [patterns.md](patterns.md)). Each rule is a view (or
a grouping) that shows what breaks the rule: for example a business process with a red
Serving relationship to a node, for "The business layer doesn't connect directly to the
technology layer".

* **Rules & patterns > Validation rules...** (menu bar) lists every rule, active or not, with its picture,
  what it checks, its diagram types, its fix, its documentation and its links.
* **Rules & patterns > Validate** (or right-click > Archi Toolbox > Validate) checks the selected views (or every view in the selected
  folders) and lists every broken rule, with the rule's picture and documentation, and a
  fix when the rule has one.

When the plugin is built, the rules are checked and written into **`rules.json`**, inside
the plugin (and a copy in `target/rules.json`): rebuild and reinstall the plugin after a
change. A rule with a mistake (something missing, such as its `{source}`, or a wrong value,
such as an unknown severity or diagram type) doesn't stop the build: it prints a
CONFIGURATION WARNING naming the rule and the mistake, and leaves that rule out of
`rules.json` (Validate doesn't check it until it is fixed). The build then prints how many
rules it kept: `rules.json: 17 validation rules (16 active)`.

## Creating a rule

1. Open `patterns.archimate` in Archi.
2. Right-click a folder (e.g. Views > Validation rules) > **Create new template view >
   Validation rule...**
3. In the window, give the rule its name (what is wrong, or what to do: it is shown on every
   broken rule), its severity and the diagram types it applies to; choose what breaks it:
   * **A connection between two elements**: the {source} type, the relationship and the
     {target} type (only the relationships ArchiMate allows are offered);
   * **An element that lacks something**: the element type, then on the *What it checks* tab
     its required properties, the link it must have on the view, or a real name;
   * **Too many or too few elements on a view**: the element type, and the minimum and/or
     maximum on the *What it checks* tab.
4. Optionally choose a fix on the *Fix* tab, and explain the rule on the *Documentation and
   links* tab.
5. **Create** draws the rule's view: {source} in green, {target} in red, the relationship in
   red. Edit > Undo removes it.

To change a rule, right-click its view (in the model tree, or the background of the open
view) or its grouping > **Rule properties...**: the same window, without the drawing part
(change the drawing on the view itself). Save changes the rule in one step (Edit > Undo
reverts it). Rule properties... on a view or grouping that is not a template yet makes it a
rule.

Save the model and rebuild the plugin to use the rules.

## What a rule is

A view or grouping of the patterns model with the property **`template` = `rule`** is one
rule. Its **name** is the rule's name and its **documentation** is its explanation, both shown
in Archi. What is drawn on it says what breaks the rule:

| Drawn | Kind of rule | What breaks it |
|---|---|---|
| `{source}` and `{target}`, and a relationship from `{source}` to `{target}` | Connection | A relationship from an element of {source}'s type to one of {target}'s type |
| `{source}` alone | Element | Each element of {source}'s type on the view that lacks what the rule requires |
| `{source}` alone, with `min` and/or `max` | Whole view | A view with fewer than `min`, or more than `max`, elements of {source}'s type |

`{source}`, `{target}` (and `{realizer}`, below) are the elements' **names**. Anything else
drawn on the view (notes, other elements, the view's own frame) is only illustration: use it
to make the picture clearer. A grouping that is a rule is drawn the same way, inside the
grouping's figure; several rules can then share one view.

### Conditions

The properties of the drawn `{source}`, `{target}` and relationship are **conditions**: the
rule applies only to elements and relationships that have them. They are written as in
patterns: upper and lower case don't matter, `a, b` means any of them, and `default` means
no value. For example `{source}` with `access-channel` = `anonymous` and `{target}` with
`access-channel` = `customer`: the rule applies only to connections from an anonymous
element to a customer one.

The rule's own properties `source.<key>`, `target.<key>` and `relationship.<key>` are
conditions too (e.g. `target.Status` = `Existing, default`), for when you would rather not
put them on the drawing.

A condition can be read from another element: draw an element named **`{realizer}`** that
realizes `{source}` or `{target}`, and give it the properties. The condition then reads them
from the elements of the {realizer}'s type that realize that end, e.g. an application
service judged by the access-channel of the component realizing it.

### Covering more types

The drawn types can be widened with the rule's properties (the *What it checks* tab):

| Property | Meaning |
|---|---|
| `elementType` | {source}'s types, in place of the drawn one: types (`application-component, node`), groups (`$BusinessElements$`, `$ApplicationElements$`, `$TechnologyElements$`, `$PhysicalElements$`, `$StrategyElements$`, `$MotivationElements$`, `$ImplementationMigrationElements$`, `$OtherElements$`) or `any`. |
| `targetElementType` | The same for {target}. |
| `connectionType` | The relationships, in place of the drawn one: a list (`triggering, serving, flow`), `any`, or `any except serving, flow`. |

For example the rule "The business layer doesn't connect directly to the technology layer"
draws a business process serving a node, with `elementType` = `$BusinessElements$`,
`targetElementType` = `$TechnologyElements$` and `connectionType` = `any`.

## The rule's properties

| Property | Default | Meaning |
|---|---|---|
| `template` | | `rule`: this view or grouping is a validation rule. |
| `severity` | `error` | `error`, `warning` or `info`. Validate lists errors first. |
| `diagramType` | every type | The diagram types the rule applies to, comma separated (names of `config/model/views/diagram-types.json`). Without it, the rule applies to every view. |
| `active` | `true` | `false`: the rule is kept and listed (greyed out) in Validation rules..., but Validate doesn't check it. |
| `link` | | A link to an outside source: `https://...`, or `label \| https://...`. Add the property once per link. Addresses written in the documentation become links too. |
| `elementType`, `targetElementType`, `connectionType` | the drawn types | See [Covering more types](#covering-more-types). |
| `requiredProperties` | | Element rules: the properties each element must have (comma separated; an empty value counts as missing). Connection rules: the rule is broken only when the relationship lacks one of them. |
| `requiredLink.elementType` | | Element rules: each element must be connected, on the view, to an element of these types. |
| `requiredLink.connectionType` | `any` | ...by one of these relationships. |
| `realName` | | Element rules: `true` lists elements with no real name (see [Default names](#default-names)). |
| `min`, `max` | | Whole-view rules: the fewest and most elements of {source}'s types a view may have. |
| `fix`, `fix.*` | no fix | See [Fixes](#fixes). |
| `source.<key>`, `target.<key>`, `relationship.<key>` | | [Conditions](#conditions). |

Any other property is a build error, so a misspelt one is never silently ignored.

## Diagram types

A rule applies to the views of its diagram types (its `diagramType` property), or to every
view when it has none. Validate offers:

* **Each view as its own diagram type**: each view is checked against the rules of its own
  `diagramType` property (and the rules for every type);
* **As (diagram type)**: every selected view is checked as that diagram type, whatever its
  own; only the types that have rules are listed.

## The Validation rules window

Rules & patterns (menu bar) > **Validation rules...** lists every rule of the installed plugin:

* **Show**: all rules, the active ones only, or the inactive ones only; **Diagram type**:
  the rules that apply to one diagram type; and a search box (name, documentation, types).
* The table: state (active or inactive, greyed out), severity, name, the diagram types it
  applies to, its kind (connection, element, whole view) and its fix. Click a header to sort.
* On the right, the selected rule: what it checks in plain words, its fix, its **picture**
  (the rule's view, or its grouping, as drawn in the patterns model), its documentation and
  its links (click one to open it in the browser).

The window stays open while you work in Archi.

## The Validate window

Validate lists every broken rule, errors first: severity, rule, the source element (or the
element, or the view's count), the relationship, the target, the views it is on, and its
fix. Below the table, the selected rule's picture, documentation and links show what is
wrong and why. Double-click a row to open its view with the elements selected. A row whose rule has a
fix has a **Fix** button in its last column; each fix is one step (Edit > Undo reverts it).

The checks themselves are unchanged from earlier versions, with one difference: property
values are now compared as in patterns, ignoring case, `a, b` meaning any of them, and
`default` meaning no value.

## Default names

With `realName` = `true`, an element rule lists the elements that still have no real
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

The sample rule "Default names aren't allowed: rename the element to a real name" is a
{source} of any type (`elementType` = `any`) with `realName` = `true`, for every diagram type.
Its row reads, for example, `"Application Component (copy)" (Application Component): default name, rename it`.

## Fixes

A rule can offer a fix (the *Fix* tab of the rule's window): the rule's `fix` property, one of
the five below, and the `fix.*` properties it needs.

### Remove the relationship

`fix` = `remove`. Connection rules only. Removes the relationship from the model and from
every view.

### Set a property

`fix` = `update-property`. Connection rules only.

| Property | Required | Meaning |
|---|---|---|
| `fix.element` | no (default `source`) | Which element to change: `source`, `target` or `both`. |
| `fix.key` | yes | The property's name. |
| `fix.value` | no | The value to propose. |

Asks you for the new value of the property and sets it. The proposed value is `fix.value`,
or the property's current value. You can change it before you confirm; Cancel changes
nothing. The property is added when the element doesn't have it. With `both`, the source and
the target both get the value, in one step.

When `fix.key` is the status property of `config/model/set-values/status.json` (e.g. `Status`), the
status notes follow, as with Set status: the elements' notes are replaced on every view.

### Change the relationship's type

`fix` = `update-relationship`, `fix.relationship` = the new type (e.g. `flow`). Connection
rules only.

Changes the relationship to the given type, keeping its ends, name, documentation and
properties, on every view it is drawn on. A specialization for the old type is not kept. If
ArchiMate doesn't allow the new type between the two elements, nothing changes and the
window says so.

### Put a new element in between

`fix` = `create-object`. Connection rules only.

| Property | Required | Meaning |
|---|---|---|
| `fix.name` | yes | The new element's name. `{source}` and `{target}` are replaced by the names of the source and target elements, e.g. `{target} service`. |
| `fix.elementType` | yes | One element type (not a group), e.g. `application-service`. |
| `fix.source` | no | The type of the relationship between the source element and the new element. It defaults to the relationship's own type. |
| `fix.target` | no | The type of the relationship between the new element and the target element. It also defaults to the relationship's own type. |

The relationship is **moved** to the new element: of the two new relationships, the one
that keeps the relationship's type takes its name, documentation and properties (the
source side when both or neither keep it). So leave out the side that should keep the
relationship as it is, and set the type of the other one. For example `fix.target` =
`realization` keeps the relationship on the source side, unchanged, and adds a realization
on the target side.

Each new relationship goes from the source to the target side when ArchiMate allows that,
otherwise the other way round. For example, a component realizes its service, so
`fix.target` = `realization` goes from the target component to the service. If neither
direction is allowed, an Association is used and the window says so.

If the model already has an element of that type and name, it is used instead of a new one;
so is the other relationship when it is already there (a component realizes its service only
once). On each view where the relationship was drawn, the new element is drawn half-way
between the two elements (or below the target when they are in different containers), with
the two new connections.

A relationship that other relationships are connected to can't be removed, changed or moved
automatically. The window says so; fix it by hand.

### Change the element's type

`fix` = `change-type`, `fix.elementType` = the new type (e.g. `business-actor`). Element
rules only. Without required properties, a required link or a real name, the rule lists each
element of {source}'s type on the view (e.g. `"Seller" (Business Role): use business actor
instead`). With them, only the elements that break them are listed, and the fix is offered on
those rows.

The fix changes the element to the new type (one element type, not a group). It keeps:

* the element's id, name, documentation, properties and features, so links to it from
  outside Archi still find it;
* its folder, when that folder is in the new type's top folder (e.g. a role in
  Business/People stays there as an actor), and otherwise moves it to that top folder;
* its relationships. When ArchiMate doesn't allow a relationship with the new type (an actor
  can't be assigned to another actor), the relationship changes to the closest type allowed
  (as "Import into other model" does for Archi 3 relationships), and the window says so;
* its figures on every view, at the same place and size.

A specialization of the old type is not kept. A relationship that has to change type and has
other relationships connected to it can't be changed automatically: the window says so; fix
it by hand.

## Moving from the old rule files

Earlier versions read the rules from JSON files in `config/model/rules/`. The build now
stops while that folder exists. To move its rules into the patterns model, build once with:

```
mvn package -Dmigrate.rules
```

Each old rule becomes a rule view in Views > Validation rules of `patterns.archimate`: its
`reason` becomes the name, its `description` the documentation, its types and properties are
drawn, and the rules that only differed by diagram type become one rule listing them all (a
rule found in every diagram type gets no `diagramType`). The model is first copied to
`patterns.archimate.before-rules-migration`, and the folder is renamed `rules.migrated`, so
nothing is lost; delete them once you are happy with the result. Rules that end up with the
same name get ` (2)`, ` (3)`...: rename them in Archi (Rule properties...).

## Diagram types file

The diagram types are listed in `config/model/views/diagram-types.json`:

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
