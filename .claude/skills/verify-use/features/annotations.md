# Annotations

A modeller writes an annotation `@name(key="value", ...)` before the element that it describes. USE keeps every annotation, and `info model` prints it before its element. An element takes each annotation name once, and an annotation takes each key once. USE refuses a repeated name or key at its position and loads no model from that file.

## Sub-features

- `annotation-repeated` starts USE on a model that repeats a name twice and a key once. USE prints one error per repeat and exits with status `1`.
- `annotation-repeated-quiet` starts the same run with `-q`. USE prints nothing and exits with status `1`.
- `annotation-repeated-open` opens a file with a repeated name, then a file with a repeated key, in a running shell. The loaded model, its annotations and its object stay.
- `annotation-repeated-open-quiet` opens the file with the repeated name in a `-q` run, which exits with status `2`.

## How to get to it (user POV)

- Write an annotation before the model, an enumeration, a data type, a signal, a class, an association class, an association, an association end, an attribute, an operation, an invariant, a precondition or a postcondition.
- Start USE on the model, or type `open <file>` in a running shell.
- Type `info model` to read the annotations back.
- Type `constraints -load <file>` to load invariants with annotations. `//use-gui:it_ShellIT` drives the refusal there, and no journey does.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`.
- The two `open` journeys hold the refused files next to `model.use`.

- **Refused at start.** Run `drive.sh .claude/skills/verify-use/journeys/annotation-repeated <evidence>/annotation-repeated`. The transcript is the banner and three errors. The first is ``model.use:3:21: Annotation `@view' is repeated. An element takes each annotation once.`` The third `@view` of the class gives the second error, at `3:49`. The key gives ``model.use:6:32: Key `colour' is repeated in annotation `@view'. An annotation takes each key once.`` The two values of `colour` are equal, and USE refuses them too. No command of the file runs.
- **Refused by open.** Run `drive.sh .claude/skills/verify-use/journeys/annotation-repeated-open <evidence>/annotation-repeated-open`. Each `open` prints its errors and `done`, with no `Model ...` line. After each one, `?a.isUndefined()` still gives `-> false : Boolean`.
- **Kept.** In the same journey, `info model` then prints `model Annotated` with `1 object total in current state.` It prints `@view(colour="red", Colour="blue")` and `@doc()` before `associationclass Pair between`, and both `@view` and `@View` before `class Lamp`. The same `@view(colour="red")` stands at two ends and two attributes.
- **Quiet runs.** `annotation-repeated-quiet` prints `PASS` with status 1. `annotation-repeated-open-quiet` prints `PASS` with status 2. Both transcripts are empty.
- **Proof.** Each run prints `PASS` and `verdict` holds `PASS`.

For the promise over every short list of names and keys at every place, run `verify-annotations`.

## Gotchas

- Lines start at 1 and columns at 0. The position is that of the repeated identifier, not of the `@`.
- `open` prints the absolute path of the file. `drive.sh` drops the path of the run folder, so `expected.txt` holds the file name only.
- USE prints `done` after a refused `open` too. The line `Model <name> (...)` is the sign that the model is loaded.
- Without `-q`, a refused `open` leaves the exit status at `0`.
- `info model` prints neither data types nor signals, so it does not show their annotations.
- `info model` does not keep the order of the text, and two names such as `@Doc` and `@doc` can change places between two runs. Choose names whose order is stable for a journey.
- A repeat in an imported file prints its error, then the error of the `import` statement. The importing model does not load, and the exit status is `1`.
