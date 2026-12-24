# Model constants and assume

A model declares constants and assumptions at its top level: `constants N : Integer, K : Set(Integer)` as indented `Name : Type` lines, and `assume Name: expr`. The values are given once, in the shell, by `constants N = 3, K = Set{1,2}`. Until then the shell refuses every command that evaluates something. A set of values that makes an assumption false is refused by the assumption's name, and no value is kept. USE never runs a model on values that break its assumptions.

## Sub-features

- `constants-declare` loads a model with constants and assumptions, and a model without them is unchanged.
- `constants-give` gives all values at once, and `?N` and `?K` print them with their types.
- `constants-blocked` refuses `?`, `!` and `check` before the values are given, with one error line.
- `constants-assume` refuses a false assumption by name and keeps no value.
- `constants-fixed` refuses a second `constants` command and an assignment to a constant, and the value stays.
- `constants-reset` makes `reset` forget the values, so a new `constants` command works.

## How to get to it (user POV)

- Write `constants` with `Name : Type` lines and `assume Name: expr` in the `.use` file.
- Type `constants N = 3, K = Set{1,2}` at the USE shell, then use `N` and `K` in any expression.
- Type `reset` to give new values.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`. The jar must be built from a checkout that has model constants.

- **Run.** `drive.sh .claude/skills/verify-use/journeys/constants <evidence>/constants` must print `PASS`. The model has `N : Integer`, `K : Set(Integer)`, `assume Positive: N > 0` and `assume InRange: K->forAll(x | x < N + 10)`.
- **Blocked.** Before `constants`, `?N`, `?1 + 1`, `!create a : Account` and `check` each print ``Error: The model constants N, K have no values. Give them first with the command `constants'.`` and no `->` line.
- **False assume.** `constants N = 0, K = Set{1}` prints ``Error: Assumption `Positive' is false: (N > 0)``. The next `?1` is still refused as above. `constants N = 3, K = Set{20}` prints ``Error: Assumption `InRange' is false: K->forAll(x : Integer | (x < (N + 10)))``.
- **Values.** After `constants N = 3, K = Set{1,2}` the command prints nothing. `?N` gives `-> 3 : Integer`, `?K` gives `-> Set{1,2} : Set(Integer)`, `?N + K->size()` gives `-> 5 : Integer`.
- **Assignment.** `!N := 8` prints ``<input>:1:0: Model constant `N' cannot be assigned.`` and `?N` still gives `-> 3 : Integer`.
- **Fixed.** A second `constants N = 4, K = Set{1}` prints ``Error: The constants already have values. Use `reset' to give new values.`` and the values stay.
- **Reset.** After `reset`, `?N` is refused again. `constants N = 5, K = Set{7,8}` works, and `?N` gives `-> 5 : Integer`, `?K` gives `-> Set{7,8} : Set(Integer)`.
- **No constants.** `drive.sh .claude/skills/verify-use/journeys/constants-none <evidence>/constants-none` must print `PASS`. Its model has none: queries, statements and `check` work at once, and `constants N = 1` prints ``Error: The model declares no constants.``
- **Proof.** Each run prints `PASS` and `verdict` holds `PASS`.

For the promise over every combination of values in a small scope, run `verify-constants`.

## Gotchas

- Error lines of the shell start with `Error:`. The assignment error comes from the SOIL compiler and starts with `<input>:1:0:` instead. A refusal is not an exit status: USE exits `0`.
- `constants` and `assume` are soft keywords. Classes, attributes and shell variables of those names still work.
- Giving values in a state that holds objects is refused with `Constants can only be given values in the empty state.` The journey reaches the "already have values" error first, so it does not drive that one.
- The assumption text in the error is the compiled expression, so spacing and type annotations differ from the source.
