# Project rules

## README

Every time a new feature is added, add a bullet for it under `### Features` in
`README.md`, in the form:

```
* <Feature name>: <short description of what it does>
```

Keep the rest of `README.md` as it is.

## Config layout

Config files go in `<folder>/<area>/`, where the area is `model`, `visuals` or
`connectors`. Java code for an area goes in the matching package,
`com.pixlabs.archi.enterprisetoolkit.<area>`.

There are two config folders with the same layout:

* `config/`: the configuration the build reads. It is git-ignored, so each client
  keeps only their own; never commit it.
* `sampleconfig/`: the sample configuration, in git. The build copies any of its
  files missing from `config/` into `config/` (existing files are never changed).

When you create a new config file, add it to both `sampleconfig/` and `config/`.
When you change the shape of an existing config (a new or renamed field), update the
file in both folders.

## Version

Every time we work on the project (a feature, a change or a fix), increment the
minor version in `pom.xml` (`<version>`), e.g. `1.1.0` → `1.2.0`. Do it once per
piece of work, not once per commit. Keep it an OSGi version (`X.Y.Z`, no
`-SNAPSHOT`). Maven stamps it into both bundles and the menu label.

## Work
Before implementation, please do the plan part and ask me to confirm it.

###
Do not use the chrome safe storage.
