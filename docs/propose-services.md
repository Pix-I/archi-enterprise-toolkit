# Propose services

Archi Toolbox > **Propose services...** (also in In progress in Archi's menu bar) adds the
steps of a business process to the model and proposes, for each step, the application
services that could support it. The services are the
[application patterns](patterns.md#application-patterns) of the patterns model: there is no
other list to keep. Nothing is changed in the model until **Apply**.

## Where the steps come from

The steps are one editable list, one per line and in order: `name: documentation` (the
documentation is optional). It opens with what is selected, and you can type more:

| Selected | Business process | Steps |
| --- | --- | --- |
| one business process | that process | the business processes it is composed of |
| several business processes (or folders and views holding them) | the one composed of all the others, if any | the others |
| a view, or figures that are not processes | as above, with every process on the view | as above |
| anything else | empty | empty: type them |

Steps read from the model are listed in the order of their triggering and flow
relationships. A line naming a business process of the model (case and extra spaces ignored)
stands for that process, marked *(in the model)*, and its documentation is left as it is; any
other line is *(new)*. The same name twice counts once. Deleting a line only leaves the step
out: nothing is deleted from the model.

## The proposals

Under each step are up to three services, with their **score** (0 to 1) and the matched
terms. The step's **name** is compared with each pattern's name and documentation, as Generate
does for `applicationPatterns`: the matching of
[Suggest application patterns](pattern-suggestions.md#how-it-matches), with the same synonym
and stop-word lists (**Edit lists...** opens them, **Refresh** reads them again). The step's
documentation is not used.

A service is proposed only when it scores at least the **Minimum score** (0.35, as in
Generate). Otherwise the step says **No good match** and names the closest pattern, which can't
be ticked. Lower the minimum score to see weaker matches, or add a synonym. With the sample
patterns:

| Step | Proposed |
| --- | --- |
| Store scanned documents | Document management (0.70) |
| Notify customer | Notification hub (0.47) |
| Check identity | Identity and access management (0.39) |
| Sign in | no good match (the closest, Identity and access management, scores 0.27) |
| Pay invoice | no good match |

The best service of each step is ticked, unless the step already has an application service
serving it. Tick the ones to keep, untick the others. Unticking a step leaves it out, with its
services. A step without a service is still added.

## What Apply does

All in one step: Edit > Undo removes everything it added.

* **The steps**: a business process for each new one. With a **Business process** named, the
  model's one of that name (else a new one) is composed of the steps. A composition or
  aggregation already there is kept.
* **Their order**, with **Link the new steps in order** ticked: each step triggers the next
  one, when at least one of the two is new. Steps that were both in the model are left as they
  are, so a new step put between two linked ones doesn't remove their link.
* **The services**: an application service named after the pattern, with the pattern's
  documentation, serving the step. The model's one of that name is used when there is one, and
  a service accepted for several steps is created once. It is marked as following the pattern,
  as Accept in Suggest application patterns does: an association to a grouping named after the
  pattern. Unticking a service that already serves the step doesn't remove it.
* **On the view**, when run on one and **Draw on the view** is ticked: the process, steps and
  services it doesn't show yet go in rows below everything, each service under its step, with
  their relationships. What is already drawn stays where it is.

The pattern's own applications are not drawn: this is the business side. Generate an
application view from this one and, since each service follows its pattern, Generate
[applies it](generate.md#application-patterns-in-connect) when its rule has
`applicationPatterns`.

A relationship ArchiMate doesn't allow is left out, and the status line says so. The window
doesn't block Archi and stays open after Apply; applying the same list again adds nothing.

Preferences... > Features > **Propose services** hides the menu entries.
