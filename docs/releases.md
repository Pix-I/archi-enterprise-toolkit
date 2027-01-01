# Releases of the plugin

**Preferences > Release** chooses where newer versions of the plugin come from: the folder it was built in (the default), or
a release of `config/connectors/releases.json`, which is built into the plugin:

```json
[
  {
    "release": "alpha",
    "type": "local",
    "path": "/Users/me/archi-enterprise-toolkit/target"
  },
  {
    "release": "beta",
    "type": "git",
    "path": "https://github.com/my-org/plugin-releases.git",
    "branch": "release",
    "folder": "plugin"
  }
]
```

| Setting | |
|---|---|
| `release` | its name in Preferences |
| `type` | `local` or `git` |
| `path` | local: the full path of the folder with the builds. git: the repository's `https://` address |
| `branch` | git only, optional: the branch (default: the repository's default branch) |
| `folder` | git only, optional: the folder of that branch (default: its root) |

A release with an empty `path` is not shown.

## Publishing a version on git

Commit the `.zip` the build writes in `target/` (`com.pixlabs.archi.enterprisetoolkit_X.Y.Z.zip`) to the branch and folder,
without renaming it: its name gives the version, and the highest one wins. Files attached to a GitHub Release are not read.

The version installed brings its own `releases.json`. Build it with the release in it: otherwise Preferences goes back to the
build folder after the update.

Anyone who can push to that branch can have code installed in Archi, so protect it.

## Installing

- **Auto-update plugin** (Archi Toolbox vX.Y.Z menu) installs the newest version of the release chosen and restarts Archi.
- **When Archi starts**, a git release is also checked in the background, after the patterns. When there is a newer version,
  Archi asks: Update and restart, Later (asked again at the next start) or Skip this version.
- The git sign-in is the one Archi keeps for that server. If you cancel it at startup, it is not asked again there; run
  Auto-update plugin to sign in.
- An older version is never installed. Changing from alpha to an older beta does nothing until beta is newer.
- Without network, the check is only noted in Archi's log.
- Switching off the Auto-update plugin feature also stops the check.

## Admin

The Release tab also has the **Admin** check box, off by default and kept on this computer. Ticked, it shows Rules & patterns >
**Manage patterns...**, as long as the Patterns project feature is on. It only hides the entry from those who don't need it:
anyone can tick it.
