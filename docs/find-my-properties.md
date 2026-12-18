# Find my properties

Select an element or a relationship, on a view or in the model tree, then choose Advanced
search (menu bar) > **Find my properties...**. A window asks questions one at a time, and your answers decide
which properties are set. You don't need to know the property names or their allowed
values: the questions lead you to them.

The menu item is greyed out unless something with questions is selected.

## The file

`config/model/properties/find-my-properties.json` is an array of **questionnaires**:

```json
[
  {
    "name": "Application component",
    "description": "Hosting, cloud provider, framework and owner of an application.",
    "elementTypes": "application-component",
    "questions": [
      {
        "id": "hosting",
        "question": "Where does the application run?",
        "answers": [
          { "answer": "In the public cloud", "set": { "Hosting": "Cloud" }, "next": "provider" },
          { "answer": "In our own data centre", "set": { "Hosting": "On-premises", "Cloud provider": null }, "next": "framework" },
          { "answer": "We buy it as a service (SaaS)", "set": { "Hosting": "SaaS" }, "next": "owner" }
        ]
      },
      {
        "id": "provider",
        "question": "Which cloud provider?",
        "answers": [
          { "answer": "Azure", "set": { "Cloud provider": "Azure" } },
          { "answer": "AWS", "set": { "Cloud provider": "AWS" } }
        ]
      },
      {
        "id": "framework",
        "question": "Which framework is it built with?",
        "answers": [
          { "answer": "Java", "set": { "framework": "Java" } },
          { "answer": ".NET", "set": { "framework": ".NET" } }
        ]
      },
      { "id": "owner", "question": "Who owns the application?", "property": "Owner" },
      { "question": "What does the application do?", "property": "$documentation" }
    ]
  }
]
```

The file is read when the plugin is built, so rebuild and reinstall the plugin after
changing it.

### A questionnaire

| Field | Required | Meaning |
|---|---|---|
| `name` | yes | Shown when several questionnaires apply to the selection, so you can choose one. |
| `elementTypes` | yes | The element or relationship types it is for: a name (`application-component`, `flow-relationship` or just `flow`), a group (`$ApplicationElements$`), `"any"`, or an array of them. |
| `questions` | yes | The questions. The first one is asked first. |
| `description` | no | A note for whoever writes the file. It is never shown in Archi. |

### A question

| Field | Required | Meaning |
|---|---|---|
| `question` | yes | The question shown. |
| `answers` | `answers` or `property` | The answers to choose from (see below). |
| `property` | `answers` or `property` | Instead of answers: the property whose value is typed in. Left empty, the property is not changed. |
| `next` | no | Only with `property`: the question that follows (see below). |
| `id` | no | A name that `next` can point to. |

### An answer

| Field | Required | Meaning |
|---|---|---|
| `answer` | yes | The answer shown. |
| `set` | no | The properties it sets: `{ "Hosting": "Cloud" }`. `null` removes a property: `{ "Cloud provider": null }`. |
| `next` | no | The `id` of the question that follows, or `"end"`. |

Without `next`, the next question in the list follows, and the last question ends. So a
simple questionnaire needs no `id` or `next` at all; use them to skip questions that don't
apply (a SaaS application has no framework).

If several answers set the same property, the last answer given wins.

### Name and documentation

Besides properties, the answers can set the element's or relationship's own **name** (its
label on views) and **documentation**, with two reserved keys:

* `"$name"`: the name. `{ "set": { "$name": "orders" } }`, or a typed question
  `{ "question": "What does it carry?", "property": "$name" }`. It can't be `null`: use `""`
  to empty it.
* `"$documentation"`: the documentation. A typed question gets a box for several lines.
  `null` empties it.

The `$` keeps them apart from properties: a property that is really called
"documentation" is still written `"documentation"`. Any other name starting with `$` stops
the build. In the window and the summary they show as **Name** and **Documentation**.

### Checks

The build stops with a message (naming the questionnaire, the question and the answer)
when:

* the file isn't valid JSON, or a field has the wrong type or an unknown name;
* two questionnaires have the same name, or two questions the same `id`;
* a type in `elementTypes` doesn't exist;
* a name starting with `$` is not `$name` or `$documentation`, or `$name` is set to `null`;
* a question has both `answers` and `property`, or neither;
* a `next` points to an `id` that doesn't exist, or sits on a question with answers;
* the questions go round in a circle, so they would never end.

## The window

* When several questionnaires apply to the selection (for example an application
  component and a flow), the first step asks which one. It also says how many of the
  selected items each one is for.
* Questions come one at a time, with **Back** and **Next**. Back keeps your answers.
* Each question starts on the answer that the element already matches, so running it again
  shows what was chosen before. A typed question starts on the current value.
* Hover over an answer to see which properties it sets.
* The last step lists each property with its current value and its new value. Nothing is
  changed until you press **Set properties**.

The properties are set on every selected element or relationship that the questionnaire is
for. It is one step: **Edit > Undo** reverts it. A property that already has the right
value is left alone.
