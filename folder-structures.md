# Folder structures

Archi Toolbox > **Init folder structure** > *(structure)* creates a set of folders inside
the folders you right-click in the model tree, so every model is organised the same way.

## The file

`config/model/folder-structures.json` is an array of structures. Each structure has a
`name`, shown in the menu, and its `folders`:

```json
[
  {
    "name": "Project",
    "folders": [
      { "name": "As-is", "folders": ["Applications", "Infrastructure"] },
      { "name": "To-be", "folders": ["Applications", "Infrastructure"] },
      "Archive"
    ]
  },
  {
    "name": "Application",
    "folders": ["Front-end", "Back-end", "Interfaces", "Data"]
  }
]
```

A folder is written either as its name (`"Archive"`) or as an object with a `name` and the
`folders` inside it, nested as deep as you like.

The file is read when the plugin is built, so rebuild and reinstall the plugin after
changing it. The build stops with a message when:

* the file isn't valid JSON, or isn't an array;
* a structure has no name, or no folders;
* two structures, or two folders next to each other, have the same name (case ignored);
* a folder has an empty name, or a field other than `name` and `folders`.

## Using it

1. In the model tree, select one or more folders. A top folder such as Application or Views
   works, and so does a folder you made.
2. Right-click > Archi Toolbox > Init folder structure > *Project*.

The structure's folders are created inside each selected folder:

* A folder that is already there, with the same name (case and extra spaces ignored), is
  kept, and the missing folders are created inside it. Applying a structure again
  creates nothing new.
* Nothing is moved or deleted.
* It is one step: Edit > Undo removes the new folders.

When some folders were already there, a message says how many were created and how many
were kept.
