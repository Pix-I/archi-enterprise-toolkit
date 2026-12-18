# Propagate properties

**Archi Toolbox > Propagate properties...** passes a property from the selected elements
down the chain of elements they call. For example, a phone app with `access-channel` =
`customer` calls a back-end API: the API gets `customer` too, and so does everything the
API calls in turn.

The properties to propagate, and how, are in `config/model/properties/property-propagation.json`.
The file is read when the plugin is built: rebuild and reinstall the plugin after a
change. The build stops with a clear message when the file has a mistake.

## Running it

Right-click elements, a view, or folders in the model tree (or on a view), then
**Archi Toolbox > Propagate properties...**; or select them and use **In progress > Propagate
properties...** in the menu bar. The selected elements, the elements drawn
on the selected views, and the elements in the selected folders are the starting points.
To propagate everything, select the model's top folders.

A window lists every change before anything is set: the element, the property, its value
now and its new value, and the elements the new values came from. **Set properties**
sets them all in one step, which **Edit > Undo** reverts; Cancel changes nothing.

Running it again changes nothing until a value changes or a new connection is made.

## How values travel

* Each starting element that has the property passes its value to the elements it is
  connected to, following only the configured relationships, in their direction, and
  only to elements of the configured types.
* From there it keeps going, as far as the chain goes. A loop is followed once.
* The chain follows the model's relationships, whether or not they are drawn on a view.
* A value is a comma-separated list. An element keeps its own values and gets the new
  ones added after them, in alphabetical order: a back-end called by a `customer` app
  and an `employee` app gets `customer, employee`. Upper and lower case and spaces
  don't matter when comparing, and nothing is ever removed.
* The property is matched ignoring upper and lower case (`Access-Channel` is the same
  property); a new one is added with the configured name.

Only the starting elements pass on their own values. An element further down the chain
passes on what reached it, not its own value, unless it is selected too.

## The file

```json
[
  {
    "property": "access-channel",
    "elementTypes": ["application-component", "data-object"],
    "follow": {
      "flow": "forward",
      "triggering": "forward",
      "serving": "backward",
      "access": "forward"
    }
  }
]
```

An array of propagations, each with:

| Field | Required | Meaning |
|---|---|---|
| `property` | yes | The property passed on. Each property can have one propagation only. |
| `elementTypes` | yes | The element types that pass it on and receive it: a name such as `application-component`, a group such as `$ApplicationElements$`, `"any"`, or an array of them. |
| `follow` | yes | The relationships followed, each with its direction. |
| `description` | no | A note for whoever edits the file. It is never shown in Archi. |

The direction says which way the value travels along the relationship:

* `forward`: from the source to the target. A flow or a triggering goes from the caller
  to what it calls, and a component accesses its data objects.
* `backward`: from the target to the source. A serving goes from the provider to the one
  it serves, which is the caller, so the value travels backwards.
* `both`: either way.

With the sample above, `Phone app → flow → Back-end API`, `Back-end API → serving →
Phone app` and `Back-end API → access → Orders` all carry the phone app's channel to the
API and its data. The API's own channels never travel back to the phone app.

## The menu

It can be switched off in **Features...** ("Propagate properties").
