### Archimate plugin for enterprises

This tool is to enhance the usage of Archi within enterprise ecosystems.
Use the associated configuration files to apply your rules and properties.

### Features

* Version: Shows the version of the plugin
* Useful links: A "Useful links" submenu that opens configured links. The entries
  (each with a `name` and a `link`) are read from `config/useful-links.json` when the plugin is built
* Viewpoints: Adds enterprise viewpoints to Archi, read from `config/enterprise-viewpoints.json` when the
  plugin is built. Each viewpoint is named `prefix` + `name`, and the elements in its `hiddenElements`
  (Archi element names such as `BusinessActor`, or groups such as `$TechnologyElements$`) are greyed out
