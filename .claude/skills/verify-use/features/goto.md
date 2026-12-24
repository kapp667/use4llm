# Goto statement

`goto L;` in an operation body moves control to the statement `label L: stmt` of the same body, forward or backward, also into a `while` body or an `if` branch. Execution continues from the label as if control had reached it normally. The compiler refuses an unknown label, a label of another operation, a label inside a `for` loop or a nested block with declarations, and a `goto` outside an operation body. The word `goto` stays usable as a name.

## Sub-features

- `goto-jump` jumps forward over a statement, and backward to build a loop.
- `goto-into` jumps into a `while` body and into an `if` branch whose condition is false.
- `goto-refused` refuses the misuses at load time or in the shell, each with its position.
- `goto-name` keeps `goto` free as an attribute, an operation and a shell variable.

## How to get to it (user POV)

- Write `label L: stmt` and `goto L` inside an operation body in the `.use` file.
- Type `!goto L` or a `begin ... goto L ... end` block at the shell to see the refusal.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`. The jar must be built from a checkout that has `goto`.

- **Run.** `drive.sh .claude/skills/verify-use/journeys/goto <evidence>/goto` must print `PASS`.
- **Forward.** `!c.skip()` sets n to 1, jumps over `n := 99` and adds 1. `?c.n` gives `-> 2 : Integer`.
- **Backward.** After `!c.n := 7`, `!c.count()` prints nothing. Its postcondition `n = 3 and n@pre = 7` holds, so `@pre` is the value at entry. `?c.n` gives `-> 3 : Integer`.
- **While and if.** `!c.nested()` then `?c.n` gives `-> 5 : Integer`. A goto from a `while` body to the label on the `while` restarts it, and a goto out of it lands after it.
- **Into a branch and a loop.** `!c.intoBranch()` gives `-> 14 : Integer`, `!c.intoWhile()` gives `-> 112 : Integer`.
- **Skipped local.** `!c.skipVar()` leaves the declared local undefined, so `?c.n` gives `-> null : OclVoid`.
- **Shell.** `!goto L` prints ``<input>:1:0: goto `L' is allowed only in an operation body``. The block `!begin label L: c.n := c.n + 1; goto L end` prints the same message at `<input>:1:31`. Nothing ran.
- **Name.** `?c.goto` after `!c.goto := c.goto(41)` gives `-> 42 : Integer`. `!goto := 3` then `?goto` gives `-> 3 : Integer`.
- **Load errors.** `goto-unknown`, `goto-otherop` and `goto-intofor` must each print `PASS`. The model does not load and the exit status is `1`. The errors are ``Unknown label `Nowhere' in goto``, ``Unknown label `A' in goto`` (the label belongs to another operation) and ``goto `In' cannot jump into a for loop or a nested block with declarations``. Each is reported at the `goto`, under the line that names the failing operation.
- **Proof.** Each run prints `PASS` and `verdict` holds `PASS`.

For the promise over every small body of labels and gotos, run `verify-goto`.

## Gotchas

- A compile error in an operation body prints the operation line first. The position of the `goto` is on the second line.
- The `for` journey also prints a USE warning about iterating over a non-ordered collection. It is not the goto error.
- A goto loop without end hangs like `while true do ... end`. The journeys have none.
- A label inside a `begin declare ... end` block of the body is refused like one inside a `for`. No journey and no formal check drives it.
