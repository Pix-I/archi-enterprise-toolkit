# Quick import from git

Menu bar > Archi Toolbox > **Quick import from git...** copies views from a git repository
into a model open in Archi, without cloning the repository or opening its model.

1. Paste the **git link** and press **Read views**.
2. Tick the views to import (all are ticked) and press **Next...**.
3. Choose the **model** to import into, the elements to merge and, if you like, a folder for
   the views. Press **Import**.

Open the model to import into first: only models open in Archi are offered.

To import into a folder, select it in the model tree before opening Quick import: its model is
chosen at step 3, and the views go directly into that folder. You can still pick another model,
type another folder, or untick the folder to file the views in the matching folders. Elements and
relationships always go into the matching folders. With a folder outside Views, which can't hold
views, or the Views folder itself, only the model is chosen.

## The link

* The address for cloning over HTTPS: `https://github.com/my-org/my-model.git`.
* The address of the repository's web page, or of a branch or `.archimate` file in it
  (GitHub, GitLab, Gitea, Forgejo, Azure DevOps): `https://github.com/my-org/my-model/tree/release`.

SSH addresses (`git@...`) can't be used: the sign-in is a username and password or token.

**Branch or tag** wins over the link's branch. With neither, the repository's default branch is
read. The link and branch are remembered for next time.

## The sign-in

The sign-in kept in Archi's secure storage for the repository's host is used, the same one as
Sync patterns and Load file from git with Remember password. When there is none, the repository
is read without signing in; if the server refuses, the sign-in is asked once and kept. It is
asked again when the server refuses the one kept. coArchi keeps its own sign-in, which is not
used.

## What it reads

* **A model published with coArchi**: `model/folder.xml` at the top of the repository, with the
  elements, relationships and views in `model/` and the images in `images/`.
* Otherwise, an **`.archimate` file** anywhere in the repository. With several, you choose one.

Only the branch's last commit is fetched, into a temporary folder that is then deleted. Nothing
is written to the repository.

When a coArchi model refers to files the repository doesn't have (after a bad merge, for
example), the relationships, connections and figures concerned are left out, and the window and
the report say how many.

## What it imports

The import is that of Import into other model: elements already in the chosen model can be merged,
relationships that exist are reused, images and specializations are copied, and everything goes
into the matching folders (see [folder structures](folder-structures.md#folders-when-importing-into-another-model)).
With "Put the views in a new folder named:", a `/` makes a subfolder: `Sales/Orders`.

Edit > Undo in the chosen model removes the whole import.
