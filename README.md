### Archimate plugin for enterprises

This tool is to enhance the usage of Archi within enterprise ecosystems.
Use the associated configuration files to apply your rules and properties.

### Archi version

* Built against Archi 5.12 (`5.12.0`). The built-in viewpoints in `src/archi/viewpoints.xml` are copied from this version.
* Installs on Archi 5.x running on Java 21 or newer. Archi 6 is not supported yet.

Configuration files are in `config/`, grouped by specialisation:

* `config/model/`: rules for model content
* `config/visuals/`: how views look and what they show
* `config/connectors/`: links to other tools (none yet)

### Features

* Version: Shows the version of the plugin
* Useful links: A "Useful links" submenu that opens configured links. The entries
  (each with a `name` and a `link`) are read from `config/useful-links.json` when the plugin is built
* Viewpoints: Adds enterprise viewpoints to Archi, read from `config/visuals/enterprise-viewpoints.json` when the
  plugin is built. Each viewpoint is named `prefix` + `name`, and the elements in its `hiddenElements`
  (Archi element names such as `BusinessActor`, or groups such as `$TechnologyElements$`) are greyed out
* Default properties (model): New elements get the properties listed in `config/model/defaultProperties.json`,
  read when the plugin is built. Each entry has an `elementType` (an Archi element name such as
  `ApplicationComponent`, or a group such as `$ApplicationElements$`), a `propertyName` and a `defaultValue`.
  Properties an element already has are left unchanged
