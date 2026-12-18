# Folder structures

Archi Toolbox > **Init folder structure** > *(structure)* creates a set of folders inside
the folders you right-click in the model tree, so every model is organised the same way.

## The file

`config/model/folders/folder-structures.json` is an array of structures. Each structure has a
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

## Init folder

Archi Toolbox > **Init folder** creates one fixed set of folders, without a submenu to
choose from. It is defined in `config/model/folders/init-folder.json`, a single structure:

```json
{
  "folders": [
    "Context",
    "Business support",
    "Application architecture",
    "Technical Architecture"
  ]
}
```

`folders` is written as for a folder structure above: names, or objects with a `name`
and the `folders` inside them. The structure has no name: the menu item is always
"Init folder".

Right-click one or more folders in the model tree (e.g. Views) > Archi Toolbox >
**Init folder**. It works as Init folder structure: folders already there are kept and
filled in, nothing is moved or deleted, running it again creates nothing new, and Edit >
Undo removes the new folders. Archi only allows folders inside a model's top folders, so
select a folder, not the model itself.

The build stops with a message when the file isn't a JSON object, has a field other than
`folders`, has no folders, or breaks the folder rules above.

## Folders when importing into another model

Archi Toolbox > **Import into other model...** files each copied view, element and
relationship in the folder of the chosen model that matches the folder it came from. It
looks in the same top folder (Views, Application, Relations...). A merged element or a
reused relationship stays where it is.

Two folder names are the same when they differ only by:

* case, extra spaces or accents;
* `-` or `_` instead of a space (`Front-end`, `Front end`);
* a position number of one or two digits, followed by `.`, `)` or `-` and a space
  (`1. Context`, `2) Context`, `Context`). Years and versions count: `2023 - Projects` and
  `2024 - Projects` are two folders.

For content in `Sales / Orders`, the import uses the first of these that exists:

1. `Sales / Orders`, at the same place. When neighbouring folders have the same name, the
   one spelled the same as the source comes first, then the first in the tree.
2. The same folder (same id), even renamed or moved. The folders an import creates keep
   their id, so the next import finds them again.
3. The only folder inside other folders whose path has the same names in the same order:
   `Business / Sales / Orders` or `Sales / 2024 / Orders`. `Purchases / Orders` is not a
   match: no folder of the source path is ever dropped. A folder that the source model
   also has at that very place isn't one either, as it is another folder.
4. The folder that matches `Sales` in the same way, with `Orders` created in it.
5. Otherwise, `Sales / Orders` is created in the top folder.

When several folders match at step 3, none is used and the import goes on with step 4.
For example, `Applications` is created at the top when the chosen model has
`As-is / Applications` and `To-be / Applications`.

The report at the end lists the folders found by steps 2 and 3, and those that had several
matches. Edit > Undo removes the import, with the folders it created.

With "Put the views in a new folder named:", the views go into that folder directly in the
Views folder. When it is already there (names compared as above), it is used and the report
says so. A `/` makes a subfolder: `Sales/Orders` puts the views in `Orders`, inside `Sales`, using
or creating each of them.

[Quick import from git](quick-import.md) files what it imports in the same way.
