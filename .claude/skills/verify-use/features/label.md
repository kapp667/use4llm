# Label statement

A user writes `label L: stmt` before a SOIL statement, in an operation body or at the shell. The label names the statement and changes nothing that the statement does. An operation with labels ends in the same state as the same operation without them. USE refuses a label on a label, a label with no statement and a name used twice in one operation. `info model` prints each label on its own line.

## Sub-features

- `label-transparent` gives a labelled operation the same end state as its unlabelled twin.
- `label-shell` runs `!label w: r.n := 7` at the shell like `!r.n := 7`.
- `label-nested` refuses `label a: label b: stmt` and leaves the state unchanged.
- `label-bare` refuses `label x:` with no statement and leaves the state unchanged.
- `label-duplicate` refuses to load an operation that uses one name twice.
- `label-print` makes `info model` print labels at the indent of their statement.

## How to get to it (user POV)

- Write `label L:` before a statement inside a `begin ... end` operation body in a `.use` model.
- Type `!label L: <statement>` at the USE shell or in a command file.
- Type `info model` to read the model back.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`. Its label check proves that the jar knows labels.

- **Transparent operation.** Call `incBy`, which has labels, and `incByPlain`, which has the same body without labels. Run `drive.sh .claude/skills/verify-use/journeys/label <evidence>/label`. The transcript shows `-> 103 : Integer` after `incBy(3)` and `-> 104 : Integer` after `incBy(1)`, and `?r.n = p.n` gives `-> true : Boolean` both times.
- **Shell label.** The same journey runs `!label w: r.n := 7`. The next `?r.n` gives `-> 7 : Integer`.
- **Nested label.** The same journey runs `!label a: label b: r.n := 1`. USE prints ``<input>:1:0: Label `b' cannot carry a second label``, and `?r.n` still gives `-> 7 : Integer`.
- **Bare label.** The same journey runs `!label x:`. USE prints ``<input>:1:0: Label `x' is not followed by a statement``, and `?r.n` still gives `-> 7 : Integer`.
- **Printed labels.** The same journey ends with `info model`. The output shows `label init:`, `label loop:`, `label write:`, `label big:` and `label small:` at the indent of their statements, and `incByPlain` has no label.
- **Duplicate name.** Run `drive.sh .claude/skills/verify-use/journeys/label-duplicate <evidence>/label-duplicate`. USE prints ``model.use:11:4: Label `a' is used twice in the same operation`` and exits with status `1`.
- **Proof.** Both runs print `PASS`, and `<evidence>/label/verdict` and `<evidence>/label-duplicate/verdict` hold `PASS`.

## Gotchas

- `label` is not a reserved word. An attribute, a variable or an operation named `label` still works, so a journey about a name clash must check the value too.
- `label 3: stmt` is not a label. USE reads it as an assignment and prints `missing :=`, so the error text differs from the label refusals.
- The shell prints nothing after a statement that succeeds. Only the `?` query after it shows the effect.
- A label refusal at the shell leaves USE running with exit status `0`. Only the duplicate name, which is found while the model loads, gives exit status `1`.
- `info model` prints `while (i < k) do ` with a trailing space. Keep it in `expected.txt`.
