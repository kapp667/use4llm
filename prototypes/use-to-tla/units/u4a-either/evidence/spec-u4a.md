# Spec U4a: PlusCal `either` and `with` as native SOIL statements

Goal: a process step in USE that holds PlusCal's nondeterministic statements has exactly PlusCal's successor states, so that the translator can write `\/` for `either` and `\E v \in S` for `with`. USE never picks a branch or an element in silence.

Files of this spec are under `<evidence>`: `claims/` (models, command files, measured outputs, `run.sh`, `enum.sh`), `probes/` (the PlusCal judge), `triage.md` (the decision record), and `fix-1.diff` (the tried change, no tests).

Run a claim with `claims/run.sh <use-gui.jar> <model> <cmd>`. The script prepends `claims/setup.inc` (or the file that `SETUP` names) to the command file. `setup.inc` creates the pool `p` with `x = 0`, `free = Set{1, 2}`, `held = Set{}`, and the workers `w1` and `w2`.

## 1. Behavior today

On `TLA+` (e85ddb4), USE has no `either` or `with` statement. Loading `claims/choice.use` fails with a parse error at the `either` line (`claims/out-base-today.txt`, first line `choice.use:line 16:20 missing 'end' at 'await'`). The PlusCal spelling `either S1 or S2 end` (`claims/choice-or.use`) fails the same way. The nearest statements are deterministic. `for v in S do ... end` runs the body for every element, in order, and prints a warning for an unordered collection. `any` picks one element. Neither gives a set of successor states.

## 2. The semantics, settled by the PlusCal judge

Probe `probes/Choice.tla`: two processes `W \in {1, 2}` share `x = 0` and `held = {}`. The single step `A` is:

	A: either await x > 0; x := x - 1 or x := x + 2 end either;
	   with v \in Free \ held do held := held \union {v} end with;

`pcal.trans` gives `\/ (/\ x > 0 /\ x' = x - 1) \/ (x' = x + 2)` and `\E v \in Free \ held : held' = held \union {v}` (see `probes/Choice.tla`). TLC with `CHECK_DEADLOCK FALSE` finds 7 distinct states with `Free = {1, 2}` and 3 with `Free = {1}` (`probes/states.txt`):

| x | held | pc |
|---|------|----|
| 0 | {} | both at A |
| 2 | {1} | one at A, one Done (2 states) |
| 2 | {2} | one at A, one Done (2 states) |
| 1 | {1, 2} | both Done |
| 4 | {1, 2} | both Done |

With `Free = {1}` only the first row and the two `{1}` rows exist. The second step is disabled because its `with` range is empty.

The USE form:

- Syntax: `either S1 | S2 | ... end` (two or more branches) and `with v in S do T end`. Each branch and the body is a statement sequence, as in `if`. `either` and `with` stay ordinary identifiers. The `either` rule applies only when `either` is followed by a statement and `|`. The `with` rule applies only when `with` is followed by an identifier and `in`.
- `S` must have a `Set` type. Any other type is a compile error.
- Choice: `step p c1 c2 ...`. Each `either` and `with` that the step runs takes the next number, in the order they run. Numbers start at 1. For `either`, a number names a branch. For `with`, it names an element of `S` in USE's order for that set (the order that `?S` prints).
- A step that reaches a choice point with no number left fails, is undone, and lists the options. Running every list of numbers gives every successor of the step, and nothing else. A user or a test reaches the successor set by following the listed options.
- `write` prints the step with its numbers (`step w1 2 1`), so replay rebuilds the same run.
- A false `await` inside a branch or a `with` body does not block. It fails the step and undoes it. That choice has no successor, as in PlusCal. An `await` outside `either` and `with` keeps the U8 meaning.
- An empty `with` range fails the step and undoes it. The step is disabled, as in PlusCal.
- Outside a process step (an operation called with `!`, or a shell statement), `either` and `with` fail. They never pick.
- A step cannot end inside a branch or a `with` body. A label, a `goto` or a procedure call that ends the step there fails the step and undoes it.
- Nesting works: an `either` inside a branch takes the next number.

## 3. Behavior required

Claims 1 to 13 use `claims/choice.use`. Expected lines are exact, measured on the tried change (`claims/out-try-*.txt`).

1. Successor set. `claims/enum.sh <use-gui.jar>` runs every schedule and prints the distinct states. Expected: `distinct: 7` for `Set{1, 2}` with the states of the table above (`0 {} w1=A w2=A`, `2 {1} w1=A w2=done`, `2 {1} w1=done w2=A`, `2 {2} w1=A w2=done`, `2 {2} w1=done w2=A`, `1 {1,2} w1=done w2=done`, `4 {1,2} w1=done w2=done`), and `distinct: 3` for `Set{1}`. See `claims/out-try-enum.txt`.
2. Missing choice at `either`, command `step w1`: `Error: The step needs a choice at `either': 1 for await (self.p.x > 0); self.p.x := (self.p.x - 1), 2 for self.p.x := (self.p.x + 2). The step of w1 is undone.`
3. Disabled branch, `step w1 1` and `step w1 1 1`: `Error: Await `(self.p.x > 0)' is false: the chosen branch is disabled. The step of w1 is undone.`
4. Missing choice at `with`, `step w1 2`: `Error: The step needs a choice at `with v in (self.p.free - self.p.held)': 1 for 1, 2 for 2. The step of w1 is undone.`
5. Out of range, `step w1 2 3`: `Error: Choice 3 at `with v in (self.p.free - self.p.held)' is not between 1 and 2. The step of w1 is undone.`
6. Too many choices, `step w1 2 1 1`: `Error: Step of w1 used 2 of its 3 choices. The step of w1 is undone.`
7. A choice that is not a number, `step w1 2 x`: `Error: A choice of step must be a number.`
8. After claims 2 to 7 nothing changed: `?Tuple{x = p.x, held = p.held}` gives `-> Tuple{x=0,held=Set{}} : Tuple(x:Integer,held:Set(Integer))`, and `step` lists `Process w1 at label A.` and `Process w2 at label A.`.
9. A full step, `step w1 2 1`: `Process w1 is done.`, then `Tuple{x=2,held=Set{1}}`. Then `step w2 1 1`: `Process w2 is done.`, then `Tuple{x=1,held=Set{1,2}}`.
10. Replay: `write` after claim 9 ends with the lines `step w1 2 1` and `step w2 1 1`. Claims 2 to 10 are `claims/errors.cmd`, output `claims/out-try-errors.txt`.
11. Empty range, with `SETUP=setup-one.inc` and `claims/empty.cmd`: after `step w1 2 1`, the command `step w2 2 1` gives `Error: The range of `with v in (self.p.free - self.p.held)' is empty: the step is disabled. The step of w2 is undone.` Then `Tuple{x=2,held=Set{1}}`, and `step` lists `Process w1 is done.` and `Process w2 at label A.` (see `claims/out-try-empty.txt`).
12. Outside a step, `claims/misc.use` with `claims/misc.cmd`: `!c.pick()` gives `Error: `either' runs only in a process step, which names its choice.`. `!with v in Set{1} do c.n := v end` gives ``Error: `with v in Set {1}' runs only in a process step, which names its choice.``
13. A label in a branch, same run: `step c 2` gives `Error: A step cannot end inside either or with. The step of c is undone.` and `c.n` stays 0. `step c 1` gives `Process c at label D.` and `c.n = 1`. `step c` then gives `Process c is done.` and `c.n = 11`. See `claims/out-try-misc.txt`.
14. Not a Set, `claims/badwith.use`: loading fails with `badwith.use:17:4: The range of with must be a Set, found `Sequence(Integer)'.`
15. Keeps working: the identifiers `either` and `with` (`claims/ident.cmd` on `claims/misc-plain.use`): the output on the tried change equals the output on `TLA+` (`claims/out-base-ident.txt`, `claims/out-try-ident.txt`, `?either + with` gives `-> 3 : Integer`).
16. Keeps working: every ShellIT transcript, those of the await, process, procedure and refinement pairs `t216` to `t236` included, is unchanged. `step p` with no number on a step without `either` or `with` behaves as before.

## 4. Root cause

USE has no statement for a choice. `SoilBase.gpart` `singleStat` has no rule for `either` or `with`, and `MSystem.runProcessStep` runs one deterministic path. The OCL rule `conditionalOrExpression` (`OCLBase.gpart:139` to `145`) takes every `or` after an expression, so `or` cannot separate SOIL branches.

## 5. Smallest fix

Tried in `fix-1.diff`: 9 files, 363 lines added, 9 removed. `ASTStatement.java` and `SoilBase.gpart` use CRLF line endings, and the diff keeps them.

- `SoilBase.gpart`: rules `eitherStat` and `withStat`, chosen by the predicates `(keyEither stat BAR)=>` and `(keyWith IDENT 'in')=>`. `keyEither` and `keyWith` are identifier predicates, as `keyAwait` is.
- New `ASTEitherStatement` and `ASTWithStatement`: compile each branch, or the body with `v` typed as the element type of the `Set`, as `ASTConditionalExecutionStatement` and `ASTIterationStatement` do.
- New `MEitherStatement` and `MWithStatement`: build the option list, ask `MSystem.choose` for an index, and run the branch between `MSystem.enterBranch` and `MSystem.exitBranch`. A `MProcessStep.Yield` or `MGotoStatement.Jump` out of a branch becomes an error.
- `MSystem`: a queue of choices that is set for the time of `runProcessStep` and null otherwise, `choose`, and a branch depth. After the step, unused choices fail the step through the same restore path as a broken refinement.
- `MProcessStep`: parse `step p c1 c2 ...`, refuse a choice that is not a number, and print the full command as its shell command.
- `MAwaitStatement.execute`: inside a branch, a false await is an error, not a block.
- `ASTStatement.collectResumableAwaits`: an await inside `either` or `with` never blocks, so the check "await is not allowed inside a for loop" must not refuse it.

Tests to copy: the ShellIT pairs of U9a (`use-gui/src/it/resources/testfiles/shell/t216.use` and `.in` to `t224`) for the transcripts, and `use-core/src/test/java/org/tzi/use/parser/soil/ProcedureOperationTest.java` for the compile errors.

Measured on the tried change: `mvn -pl use-core test` passes (443 tests, 0 failures), and ShellIT passes (248 tests, 0 failures). Claims 1 to 15 were measured on the tried change. `claims/enum.sh` prints `distinct: 7` and `distinct: 3`.

## 6. For the translator unit (U4b and later)

- Read `either S1 | S2 end` as `\/ S1' \/ S2'`, one disjunct per branch. A branch that starts with `await c` becomes `/\ c` in its disjunct.
- Read `with v in S do T end` as `\E v \in S : T'`.
- The judge is `probes/Choice.tla` with both configurations: 7 and 3 distinct states, the table in section 2.
- The broken variant drops one branch of the `either`. Without `x := x + 2`, no step is enabled and the judge finds 1 state. Without the `await` branch, it finds 6 states. Both counts are inferred, not measured.

## 7. Left out, refused with a message

- Labels, `goto` and procedure calls inside a branch or a `with` body. PlusCal allows labels inside `either`. The refusal happens when a step runs, not when the model loads.
- `either` and `with` outside a process step.
- `with` over a `Bag`, a `Sequence` or an `OrderedSet`.
- `CHOOSE` (unit U4b).

## 8. Found, not fixed

- `for v in S do ... end` over an undefined `S` does nothing and reports no error (`MIterationStatement.execute`, `if (val.isUndefined()) return null;`).
