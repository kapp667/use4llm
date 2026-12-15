# U7 spec: `either` and `with` in process steps, `any` as `AnyOf`

Goal: the TLA+ plugin is never wrong in silence. U7 lowers `either` and `with` inside process steps, nested as `u7-lock.use` nests them, lowers `any` with its three-way meaning, and refuses 2.16 to 2.19 with an explicit message.

Paths are repository paths. `H` (handover) is `p2p/tla-plugin/handover`. Evidence files sit next to this spec. Every result below was measured on the Bazel-built plugin at the U6 head unless it is labelled otherwise.

## 0. Data shape

IR additions, all in `api/Ir.java`:

```
record Either(List<Branch> branches) implements Stmt          // stands only in a process step
record Branch(Optional<Expr> await, List<Stmt> stmts)        // await opens the branch or is absent
record With(LocalRef v, Expr range, Optional<Expr> await, List<Stmt> stmts) implements Stmt   // range: a Set
record AnyOf(LocalRef v, Expr s, Expr body, String where) implements Expr  // where: "<element>: <OCL text> has several matches"
BoolKind += IMPLIES     SetKind += MINUS, INCLUDING     QuantKind += EXISTS
```

Lowering. `BodyLowering.cut` (process mode only) turns `MEitherStatement` into one `Either` whose every branch holds its own statements followed by the rest of the step. `MWithStatement` becomes a `With` the same way. This is the continuation style that U5 and U6 use for `If`. An `await` at the head of a branch or a `with` body goes into the `await` field. Anywhere else an `await` stays refused (`AWAIT_NOT_FIRST`). A choice outside process mode reaches `statement()`, which refuses it with `CHOICE_OUTSIDE_PROCESS`.

Emission, in `Emitter.run` (TLA+):

- `Either` becomes `((await1 /\ run(b1 ++ rest)) \/ (run(b2 ++ rest)) ...)`.
- `With` becomes `(range # Undef /\ (\E w__v \in range : (await /\ run(body ++ rest))))`. The `# Undef` guard appears only when the range can be undefined. It matches U6, where a USE step that fails is a disabled step.
- `AnyOf` becomes `AnyOf({it__v \in S : (body) = TRUE}, "<where>")`, wrapped in `IF S = Undef THEN Undef ELSE` when `S` can be undefined.
- `Prelude` gains one line: `AnyOf(matches, where) == IF matches = {} THEN Undef ELSE IF \E a, b \in matches : a # b THEN Assert(FALSE, where) ELSE CHOOSE x \in matches : TRUE`.
- `IMPLIES` becomes `UOr(UNot(a), b)`. `MINUS` becomes `(s \ x)` and `INCLUDING` becomes `(s \cup {x})`, each guarded on an undefined set operand. `EXISTS` becomes `\E`.

Component boundaries, from `shape.md`: `read` (adapter: `BodyLowering`, `ExprLowering`, `StateLowering`) produces the IR, `api` (`Ir`) carries it, and `core` (`Emitter`, `Prelude`) prints it. No port signature changes. USE gains two getters on `MWithStatement` (`getVarName()`, `getRange()`), because the plugin cannot read the variable or the range today (read: `use-core/.../soil/MWithStatement.java`, only `getBody()` is public). That is a change to USE, so the lead routes it through `use-change.md`.

## 1. Behavior today

Command: `tla -check -tlc <tla2tools.jar> out`, then `exit`, run with `java -jar use-gui.jar -H=<home> -nogui -nr [-q] <model> script.cmd`. The `pick.use` text was measured by `hidden/live-check.sh` on the U6 head.

| Model | Transcript (errors) | `-q` exit |
| --- | --- | --- |
| `H/models/a/pick.use` | `UNKNOWN_STATEMENT Worker::run: statement MWithStatement is not supported.`, `UNKNOWN_OPERATION Pool::picked: operation implies(Boolean, Boolean)`, `UNKNOWN_EXPRESSION Pool::emptyMatch: expression ExpAny`, the same for member, okDefined (`ExpExists`), bagOne, bagNone and bagUndefined | 2 |
| `H/models/b/u4a-choice.use` | `UNKNOWN_STATEMENT Worker::run: statement MEitherStatement is not supported.` (inferred: the `default -> unknown(s)` row; the -q exit 2 was measured, the text was lost) | 2 |
| `H/models/b/refuse-either-outside.use` | `UNKNOWN_STATEMENT World::setup: statement MEitherStatement is not supported.` (wrong code; inferred as above, -q exit 2 measured) | 2 |

Root causes, one per missing part:

- `BodyLowering.cut` and `statement` have no row for `MEitherStatement` or `MWithStatement`. Both fall to `default -> unknown(s)`.
- `ExprLowering.lower` has no row for `ExpAny` or `ExpExists`.
- `ExprLowering.stdOp` has no row for `implies`, for `-` on two Sets, or for `including`.
- `StateLowering.operation` returns `Optional.empty()` for an operation with no role, so an `either` in a helper operation of a process class passes in silence (#214, measured below as claim C6 before the fix).

## 2. Behavior required

New gate line: `claims live=40 pending=36 failed=0 surviving-mutants=0`. Add `U7` to `closed-units.txt`. The coverage rows a-14, b-41 and n-2 become live.

Each claim below gives its model, its expected output and its judge, and names the broken variant it kills. The models without an `H/` prefix are in `models/`. `variants.py` writes them from `u4a-choice.use`, and the test writer copies them into `plugins/TlaPlugin/src/test/resources/models/`. Without `-q`, the transcript is the `script.cmd>` lines plus the lines listed.

| # | Claim / row | Model | Expected | Judge | Broken variant it kills |
| --- | --- | --- | --- | --- | --- |
| C1 | a-14 | `H/models/a/pick.use` | No `Error` line. `out/Pick.tla` and `out/Pick.cfg` are written, and the cfg has `CHECK_DEADLOCK TRUE` and the 7 invariants. TLC on them: `Model checking completed. No error has been found.`, 8 distinct states, and 8 distinct `(Pool_s, Pool_ok, Pool_n)` of `Pool_1` | `H/judges/a/Pick.tla` (8 distinct states, measured). Its cfg has deadlock checking off. #217 wants it on: with `CHECK_DEADLOCK TRUE` the judge reports `Deadlock reached` after 8 states (measured, `judge/pick/`), so the test writer adds a terminal stutter `\/ (UNCHANGED vars /\ <all pcs Done>)` to its `Next` (inferred fix, not run) | `AnyOf` that gives `0` instead of `Undef` with no match. TLC reports `Invariant emptyMatch is violated by the initial state` (measured, `mutants/a14/`) |
| C2 | n-2 | `H/models/b/u4a-choice.use` | No `Error` line. TLC on the generated spec with deadlock checking on reports no error and 7 distinct states. The full states `(Pool_x, Pool_held, pc of Worker_1, pc of Worker_2)` equal the judge's `(x, held, pc[1], pc[2])` (see the list below) | `judge/ChoiceJudge.tla`, hand-written PlusCal from inventory 1.17, workers ordered by name. 7 distinct states, no error, deadlock checking on (measured). USE's side is a BFS of `step <worker> <choice>...`, as in `verify-tla-plugin-process` (not run by the spec writer) | An `Either` that takes its first branch only. TLC reports `Deadlock reached` and 1 state, so the sets differ (measured, `mutants/n2/`) |
| C3 | b-41, 2.16 | `H/models/b/refuse-either-outside.use` | `Error: tla: CHOICE_OUTSIDE_PROCESS World::setup: an either outside a process step is not supported.`, exit 2, no `out/` | refusal text | `DisableRule(CHOICE_OUTSIDE_PROCESS)` |
| C4 | 2.16, `with` | `refuse-with-init.use` | `Error: tla: CHOICE_OUTSIDE_PROCESS World::setup: a with outside a process step is not supported.`, exit 2 | refusal text | the same |
| C5 | 2.16, call records | a settings step with `@tla(concurrent=...)` whose body holds `either` | `CHOICE_OUTSIDE_PROCESS <Class>::<op>: an either outside a process step is not supported.` (inferred from the code path, `cut` in non-process mode reaches `statement()`, not run) | refusal text | the same |
| C6 | 2.17, #214 | `refuse-either-helper.use` (`Worker::bump()` holds `either`, no role) | `Error: tla: CHOICE_OUTSIDE_PROCESS Worker::bump: an either or a with outside a process step is not supported.`, exit 2. Before the fix there was no `Error` line at all (measured, the silent case) | refusal text | `StateLowering` without the `refuseChoice` call |
| C7 | 2.18, label | `refuse-label-in-either.use` | `Error: tla: UNKNOWN_STATEMENT Worker::run: a label or a goto inside an either branch (a step cannot end inside either or with) is not supported.`, exit 2 | pluscal.md rule 20 | `inChoice` that always passes |
| C8 | 2.18, goto | `refuse-goto-in-with.use` | `Error: tla: UNKNOWN_STATEMENT Worker::run: a label or a goto inside a with body (a step cannot end inside either or with) is not supported.`, exit 2 | the same | the same |
| C9 | 2.18, non-Set range | `refuse-with-sequence.use` | USE refuses before the plugin runs: `The range of with must be a Set, found 'Sequence(Integer)'.` (measured). The plugin has no row for it, so the test only checks that the model does not load | USE's compiler | none in the plugin |
| C10 | 2.19, 4.4 toy | `any-three-matches.use` (`self.p.x := self.p.free->including(3)->any(y \| y > 0)`) | `Error: tla: EVALUATION_ERROR Worker::run: self.p.free->including(3)->any(y : Integer \| (y > 0)) has several matches`, exit 2 | inventory 1.18 | `AnyOf` that picks with `CHOOSE` when there are several matches |
| C11 | Formal: `with` in an `either` branch, `await` opening a branch | `nested-with-in-either.use` | No `Error` line, and TLC reports no error. The judge is a PlusCal probe of the same body, compared as in C2 (not written yet) | PlusCal probe | `Either` that drops the branch `await` |
| C12 | keeps working | every `verify-tla-plugin` journey | `PASS`. Seven journeys change their expected files. The spec hash changes for the new `Prelude` line, and the self-model refusal lists lose `implies` (now lowered) and show the next unsupported operation instead (diff in `fix-7-tests.diff`) | the driver | not applicable |

C2's state list, both sides (measured):

- `(0, {}, A, A)`
- `(2, {1}, A, Done)`
- `(2, {1}, Done, A)`
- `(2, {2}, A, Done)`
- `(2, {2}, Done, A)`
- `(1, {1, 2}, Done, Done)`
- `(4, {1, 2}, Done, Done)`

Perf, from the plan's Perf line. 6.6 binds at 8 states for C1. 6.5 binds at 7 full states for n-2, the count measured above. Every mutant run goes through `StepRun.bounded` or an equivalent with a timeout. A TLC failure, a parse error or a timeout counts as no kill: the first try at the n-2 mutant ended in a parse error, which proves nothing (`mutants.sh`).

Formal. `verify-tla-plugin-process` gains these bodies:

- an `either` with a branch-opening `await`;
- a `with` over `free - held`;
- a `with` inside an `either` branch.

Its USE side runs `step p <choice>...` over every choice index.

## 3. Where the change goes

- `read/BodyLowering.java`: `cut()` gets rows for `MEitherStatement` and `MWithStatement` when `process` is set. New helpers `opening`, `inChoice`/`endsStep` (2.18), and `refuseChoice`/`holdsChoice` (2.17). `statement()` gets two `CHOICE_OUTSIDE_PROCESS` rows.
- `read/ExprLowering.java`: new methods `exists` and `any`. `any` accepts a Set, a Bag literal (lowered to the set of its elements, because `any` reads no count), or an undefined Bag. `stdOp` gets `implies`, Set `-` and `including`.
- `read/StateLowering.operation`: an operation with no role and a body calls `BodyLowering.refuseChoice`, unless it is the init operation.
- `api/Ir.java`, `core/Emitter.java`, `core/Prelude.java`, as in section 0.
- `use-core/.../soil/MWithStatement.java`: the two getters.
- `build/baseline/entries/TlaPlugin.jar.txt`: `Ir$AnyOf`, `Ir$Branch`, `Ir$Either`, `Ir$With`.
- The test side: `.claude/skills/verify-tla-plugin/journeys/*`, `closed-units.txt`, the harness cases for a-14, b-41 and n-2, and the new models.

## 4. Smallest change and the tried diff

`fix-7.diff` covers `src/main` and holds 6 plugin files and 1 USE file. `fix-7-tests.diff` holds the journeys and the entries baseline. Both apply with `git apply --check` to the U6 head. The whole tried change is 15 files, +260 and -43.

Runs on the tried diff:

| Command | Exit | Result |
| --- | --- | --- |
| `bazel build //use-assembly:use_home` | 0 | built |
| `bazel test //plugins/TlaPlugin/... //use-assembly:release_entries_test` | 3, then 0 | 34 of 36 passed. Then `it_TlaPluginSkillsIT` and `release_entries_test` passed after the journey and entries refresh |
| `hidden/live-check.sh` on the U6 head | 1 | `FAIL the tla command did not check pick.use` |
| `hidden/live-check.sh` on the tried diff | 0 | `PASS NoError with 8 states of (s, ok, n)` |

What was not run: the harness cases and `gate.sh` at `live=40`, because the test writer writes them. Today H12 still asserts `live=37`.

## 5. Decisions the plan leaves to the unit

| Decision | Chosen | Rejected and why |
| --- | --- | --- |
| Type of a process statement | `Either` and `With` as `Stmt` variants. `Lowering` and `Emitter` keep them in process steps | `shape.md`'s `ProcessStep`/`ProcessStmt` split. U5's lowering copies the rest of a step into each `If` arm, so an `If` arm after a choice holds the choice and the split type cannot be built without undoing that design. `shape.md` already holds the nested shape (`Branch` and `With` hold statements that may be choices), so the plan's "Depends on" shape change is in place (read: `shape.md` lines 300 to 311) |
| Code for 2.18 | `UNKNOWN_STATEMENT` with a text that names the case | A new code, `LABEL_IN_CHOICE`. It needs the self-model, the generator and the `verify-tla-plugin-model` upkeep, and no coverage row asks for it |
| `with` over a non-Set | No plugin row | USE's compiler already refuses it (C9). A plugin row would be dead code |
| An undefined `with` range | Disables the step | TLC's enumeration error. U6 already models a failing USE step as a disabled one |
| `AnyOf` placement | Always in the `Prelude`, like `FirstFree` | Printing it only when it is used: more logic to save one line |
| A Bag in `any` | A literal lowers to a Set of its elements, an undefined Bag lowers to `Undef`. Any other Bag is refused | A Bag type in the IR: no claim needs it |

## 6. Found, not fixed

- USE's `-q` exits 1 after loading `pick.use` or `u4a-choice.use` with only `exit` in the script, so a passing `tla -check` cannot be told from this by the `-q` exit code (measured).
- `INCLUDING` passes its set operand twice to `guarded`, so the spec repeats the test: `(held = Undef) \/ (held = Undef)`. It is harmless.
- The several-match message prints `null->any(...)` for `oclUndefined(Bag(Integer))->any(...)`, because USE's `toString` of `ExpUndefined` prints `null`.
- `H/judges/a/Pick.cfg` has deadlock checking off, and the judge deadlocks when it is on (#217, measured).
- `brief-common.md` says the Java files use CRLF. On this branch they use LF (measured with `file`).
