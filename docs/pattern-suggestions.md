# Suggest application patterns

Archi Toolbox > **Suggest application patterns...** (also in In progress in Archi's
menu bar) suggests, for each application service, the three
[application patterns](patterns.md#application-patterns) closest to it in meaning, not by
exact words. The architect decides: nothing is changed in the model until a suggestion is
accepted.

Everything runs inside Archi, with the Java standard library only: no other library, no
network.

## Trying it

1. Build and install the plugin: the sample patterns model (`sampleconfig/model/patterns/patterns.archimate`)
   has ten application patterns in Views > Application patterns.
2. Open `samples/application-services.archimate` in Archi: ten application services, each with
   a documentation.
3. Select the model (or some services, or the view showing them) and run Archi Toolbox >
   Suggest application patterns.... The **Sample services** button fills in the same ten
   services without opening the model.

*Archiving service* gets *Records retention*: neither text has a word of the other, but the
synonym list puts `archive` and `retention` in one group. Remove that line from
`synonyms.txt`, press **Refresh**, and the suggestion goes.

## The window

* **Services** (outside a view, see [On a view](#on-a-view)), one per line: `name: documentation` (the documentation is optional). It opens
  with the selected application services (elements, figures, or those in the selected
  folders and views), else every application service of the model. A line whose name is an
  application service of the model brings that service's documentation when it has none.
  **Model's services** lists the model's application services, **Sample services** the
  sample ones.
* **The suggestions**: under each service, its three best application patterns, with a
  **score** from 0 to 1 and the **matched terms**, each with its part of the score (the parts
  add up to the score). A term written differently on each side shows both:
  `archive (archiving ~ retention) 0.10` means the service's "archiving" and the pattern's
  "retention" are the synonym group "archive". The service's row lists its words no pattern
  has. Select a suggestion to see it term by term, with the pattern's documentation.
* **Accept** (or double-click) links the service to the pattern in the model, as one undo
  step: an association named "follows pattern" from the application service to a grouping
  named after the pattern (in the Other folder, with the property `application-pattern` and
  the pattern's documentation). The service, or the grouping, is the model's one of that
  name (case and extra spaces ignored), else a new one. An association already there is not
  added twice.
* **Dismiss** hides the suggestion while the window is open; the next pattern takes its place.
* **Refresh** reads the synonym and stop-word files again and matches the services anew.

## On a view

Run on a view (its figures or its background selected in the open view, or the view selected
in the model tree), the window works on that view; its title names it.

* It lists only the **application services drawn on the view**: the selected ones when
  figures are selected, else all of them. Refresh reads the view again.
* **New service** (with **Add**, or Enter): type a service the view doesn't have yet, as
  `name: documentation` (the documentation is optional). It is listed with its suggestions,
  marked *(new)*, or *(in the model, not on the view)* when the model has an application
  service of that name (its documentation is then used when none is typed).
* **Accept** links the service to the pattern as above and, with **Draw the pattern on the
  view** ticked (the default), draws the pattern on the view, all as one undo step:
  * a new service is created (or the model's one of that name taken) and drawn in a row
    below the view;
  * the pattern is applied with the service as its `{source}`: its elements are the model's
    ones of that type and name, else new ones, with its relationships; they are drawn in a
    row below, under the service (an element already on the view is not drawn again);
  * a service drawn connected to it gets its applications (the components realizing it,
    drawn on the view) linked to the pattern's applications with the same relationship
    type and direction.

  The status line says what was created. Unticked, Accept only links, as outside a view.

Generate applies application patterns the same way to the services of a new application view:
see [generate.md](generate.md#application-patterns-in-connect).

The status line says how many services and patterns were matched, in how many milliseconds,
and which files the lists were read from.

## How it matches

Each service's text is its name and documentation; each pattern's is its name and
documentation. Both become terms the same way:

1. accents are dropped, the text is put in lower case, and everything but letters and digits
   becomes a space (`long-term` is `long term`); one-letter words and numbers go;
2. each word is stemmed with the Porter algorithm: `archiving`, `archived` and `archival` all
   become `archiv`, `notifications` and `notification` become `notif`;
3. the words of a synonym group (or runs of words: `long term storage`) become the group's
   term, the longest run first;
4. stop words, and words with their stem, go.

Then TF-IDF and cosine similarity: a term weighs (1 + ln tf) × idf in a text, with
idf = ln((1 + N) / (1 + df)) + 1 over the N application patterns, so a term every pattern
has counts little. A service word no pattern has gets the highest idf: it is not matched, but
it lowers the score, so a long documentation full of other things scores less than a short,
focused one. The score is the cosine of the two weight vectors; each shared term's part is
its product of weights over the two lengths. Patterns scoring 0 are not suggested.

Matching a few hundred services takes a few milliseconds.

### Access channel

An application pattern can be for some access channels only: give its view or grouping the
access channel property (`propertyName` of `config/model/set-values/access-channel.json`), e.g.
`access-channel = customer, employee`.

* A service with an access channel is only offered the patterns for one of its channels, and
  those without any. `customer` fits `customer.app` too.
* A service **without** an access channel, or only typed in the window, is offered every
  pattern: nothing says it is for another channel.
* The scores don't change: the channel only leaves patterns out. The window shows the channels
  in square brackets, and how many patterns were left out for a service.
* Generate picks its pattern the same way, except for a service that already follows a pattern
  (Accept): that choice is kept whatever the channel.

Propose application services for a process doesn't use the channel: it matches process steps.

## The lists

Both are plain text files, in `config/model/patterns/pattern-suggestions/` (samples in
`sampleconfig/model/patterns/pattern-suggestions/`). Lines starting with `#` are comments.

* `synonyms.txt`: one group per line, terms separated by commas, the first naming the group:

  ```
  archive, retention, long-term storage, record keeping, preservation
  ```

  Terms are normalised and stemmed as the texts are, so `archive` already covers archiving
  and archived. A term in two groups counts in the first (the status line says so).
* `stop-words.txt`: words to leave out, one or more per line (spaces or commas).

They are read when the window opens and at each Refresh, from the config folder the plugin
was built from, so a changed line counts without a rebuild. On a computer without that
folder, the lists saved there by Preferences are used, else the copies built into the plugin
(the status line says which).

### Editing them in Archi

Preferences... (the Archi Toolbox vX.Y.Z menu) > **Pattern matching**, or **Edit lists...** in the
Suggest application patterns window, has a sub-tab for each list:

* **Synonyms** and **Stop words**: the file's text, with a live check under it (how many
  groups or words; a term in two groups; a group of a single term; it scrolls when long).
  Above the text, **Reload from file** drops the changes, **Use the plugin's copy** puts back
  the copy built into the plugin, and a line says where the list was read from.
* **Try a text**, under the sub-tabs: type a service's name or documentation to see the terms
  it is matched with, with the lists as edited (e.g. `archiving -> archive (synonym)`), and
  the words left out.

OK saves the lists that changed, in `config/model/patterns/pattern-suggestions/` when the build's
config folder is on this computer, else in Archi's workspace (for this computer only).
Cancel, or closing the window, asks before dropping changes. Opened from Suggest application
patterns, OK also refreshes the suggestions.

## Not in this version

Embedding models (a later upgrade, once this proves useful), learning from the architect's
decisions, and matching relationships or other element types.
