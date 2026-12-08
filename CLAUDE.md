# Project rules

## README

Every time a new feature is added, add a bullet for it under `### Features` in
`README.md`, in the form:

```
* <Feature name>: <short description of what it does>
```

Keep the rest of `README.md` as it is.

## Version

Every time we work on the project (a feature, a change or a fix), increment the
minor version in `pom.xml` (`<version>`), e.g. `1.1.0` → `1.2.0`. Do it once per
piece of work, not once per commit. Keep it an OSGi version (`X.Y.Z`, no
`-SNAPSHOT`). Maven stamps it into both bundles and the menu label.
