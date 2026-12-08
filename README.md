# Archi Version Menu

A minimal [Archi](https://www.archimatetool.com) plugin that adds a top-level
**Version Menu vX.Y.Z** menu to the main menu bar (after *Window*). It contains
a single greyed-out item showing the plugin version.

## Why it's lightweight and portable

- **No Java code.** The plugin only declares menus in `plugin.xml`, so there is
  nothing to compile and no SWT or platform-specific dependencies. The same jar
  works on Windows, macOS and Linux and with any Archi 4.x/5.x.
- **No Tycho and no dependencies.** It's a plain Maven `jar` build. Maven fills
  `${project.version}` into `MANIFEST.MF` and `plugin.properties`, so changing
  `<version>` in `pom.xml` updates both the bundle version and the menu label.
- The plugin jar is about 1.5 KB.

## Build

```bash
mvn package
```

The build writes two files to `target/`:

- `com.example.archi.versionmenu_<version>.jar`: the plugin bundle
- `com.example.archi.versionmenu_<version>.zip`: an Archi plugin installer
  (the jar plus an `archi-plugin` marker file)

`<version>` must be an OSGi version like `1.2.3`. `-SNAPSHOT` is not valid.

## Install

Either:

- In Archi, choose **Help → Manage Plug-ins… → Install New…**, select the `.zip`
  and restart Archi. Or:
- Copy the `.jar` into Archi's `dropins` folder and restart Archi. On macOS
  that folder is `~/Library/Application Support/Archi/dropins`.

## Customise

- Change the labels in `src/main/resources/plugin.properties`.
- Change the bundle id by setting `bundle.id` in `pom.xml`. If you do, also
  update the ids in `plugin.xml`.
- To move the menu, change `locationURI` in `plugin.xml`. Archi's menu ids are
  `file`, `edit`, `tools`, `window` and `help`.
