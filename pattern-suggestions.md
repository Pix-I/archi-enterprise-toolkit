# Suggest application patterns

Archi Toolbox > **Suggest application patterns...** (also in the plugin's menu in Archi's
menu bar) suggests, for each application service, the three
[application patterns](patterns.md#application-patterns) closest to it in meaning, not by
exact words. The architect decides: nothing is changed in the model until a suggestion is
accepted.

Everything runs inside Archi, with the Java standard library only: no other library, no
network.

## Trying it

1. Build and install the plugin: the sample patterns model (`sampleconfig/model/patterns.archimate`)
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

* **Services**, one per line: `name: documentation` (the documentation is optional). It opens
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

## The lists

Both are plain text files, in `config/model/pattern-suggestions/` (samples in
`sampleconfig/model/pattern-suggestions/`). Lines starting with `#` are comments.

* `synonyms.txt`: one group per line, terms separated by commas, the first naming the group:

  ```
  archive, retention, long-term storage, record keeping, preservation
  ```

  Terms are normalised and stemmed as the texts are, so `archive` already covers archiving
  and archived. A term in two groups counts in the first (the status line says so).
* `stop-words.txt`: words to leave out, one or more per line (spaces or commas).

They are read when the window opens and at each Refresh, from the config folder the plugin
was built from, so a changed line counts without a rebuild. On a computer without that
folder, the copies built into the plugin are used (the status line says which).

## Not in this version

Embedding models (a later upgrade, once this proves useful), learning from the architect's
decisions, and matching relationships or other element types.
