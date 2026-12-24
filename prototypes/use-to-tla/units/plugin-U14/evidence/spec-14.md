# U14 spec: every verdict states what it covers

Goal: the TLA+ plugin is never wrong in silence. Every pass of `tla -check` states what it covered. A run in which no step leaves the initial states is refused. The class a issues #256, #239, #233 item 1, #238, #252 (quantifier), #213 item 3, #241 and #220 item 4 close.

Base: `73a23166` on `TLA+`. Every output below was measured on the plugin that `bazel build //use-assembly:use_home` builds, with the pinned `tla2tools.jar`, unless a line says "read".

`<evidence>` is the evidence folder of the unit. `$USE_HOME`, `$TLC_JAR` and `$PLUGIN_JAR` are the USE home, the TLC jar and the plugin jar built from the commit under test.

## 1. Behavior today

Each probe is a model in `<evidence>/spec-14/`. `<evidence>/spec-14/run.sh $USE_HOME $TLC_JAR <model> <dir>` writes `script.cmd` with the one line `tla -check -tlc $TLC_JAR out`, runs `java -jar $USE_HOME/lib/use-gui.jar -H=$USE_HOME -nogui -nr <model> script.cmd` for the transcript, then the same with `-q` for the exit status. `runall.sh $USE_HOME $TLC_JAR <workdir>` runs every probe. The full output on the base is `<evidence>/spec-14/behavior-head.txt`, and on the tried diff `behavior-fix.txt`.

Do not put `exit` in `script.cmd`. With an `exit` line, a pass exits 1 under `-q` (measured on `fire.use`). Without it, a pass exits 0.

The probes: `fire`, `nostep`, `neverfire` and `selfloop` are the probes of `p2p/tla-plugin/evidence/u14-proto/probes.md`. Each is one class `Counter` with `n : Integer init: 0`, a step `tick()` with `self.n := self.n + 1` and `pre below: self.n < K`, an operation `reset()` with a body and no `@tla` key, and `inv Small: self.n <= 3`. `cars1.use` is `Cars.use` of the USE examples with `@tla(objects="1")` on `Car`. `quant.use` holds `s : Set(Integer)`, never set, and `inv AllPos: self.s->forAll(x | x > 0) or true`. `a238*.use` put `@tla(fair="weak")` on one element each. `late220.use` and `late220b.use` create a process object from a call.

| Probe | `Next` | Console on the base | Exit under `-q` | `out/` after the run |
| --- | --- | --- | --- | --- |
| `fire` | `Counter_new \/ Counter_tick` | nothing | 0 | `Fire.cfg Fire.tla` |
| `neverfire` (`K` = 0) | `Counter_new \/ Counter_tick` | nothing | 0 | `NeverFire.cfg NeverFire.tla` |
| `nostep` (no `step` key) | `FALSE` | nothing | 0 | `NoStep.cfg NoStep.tla` |
| `selfloop` (`same()` with `self.n := self.n`) | `C_same` | nothing | 0 | `SelfLoop.cfg SelfLoop.tla` |
| `cars1` | `FALSE` | nothing | 0 | `Cars.cfg Cars.tla` |
| `quant` | `C_new` | `Error: tla: TLC_OUTPUT_UNKNOWN QuantProbe: unknown TLC message 2111: Evaluating invariant AllPos failed.` then two `tla: deleted` lines | 2 | empty |
| `a238attr`, `a238pre`, `a238assoc`, `a238end` | `Counter_new \/ Counter_tick` | nothing: the key is dropped | 0 | the spec files |
| `a238post` | none | `Error: tla: POSTCONDITION Counter::tick: postcondition of Counter::tick is not supported.` | 2 | empty |
| `a238enum` | none | `Error: tla: ENUM_TYPE Color: enum Color is not supported.` | 2 | empty |
| `late220` | none | `Error: tla: LATE_PROCESS_CREATION C::mk: a step that can create an instance of the process class P (the process set is fixed in the initial state) is not supported.` | 2 | empty |
| `late220b` | none | `LATE_PROCESS_CREATION C::mk2: ...` and `UNKNOWN_STATEMENT C::mk: a call that ends the body of the procedure C::mk (a tail call) is not supported.` | 2 | empty |

At the `TlcRunner` port, with the files that `tla out` writes for `<evidence>/hidden/models/locked.use` (a `refines atomic` model):

| Files | `TlcRunner.check` |
| --- | --- |
| As written | `Ok[value=NoError[distinct=17, generated=1, graph=Optional.empty]]`. The field named `generated` holds the initial-state count (#239) |
| `LockedAtomic.tla` with its `Next ==` line replaced by `Next == FALSE`, header kept | not `OUTPUT_MIXED` (#233 item 1) |
| `Locked.tla` edited the same way, header kept | not `OUTPUT_MIXED` |

`it_CoverageTest` fails on the base: `ArrayIndexOutOfBoundsException: Index 4 out of bounds for length 3` at `CoverageTest.planUnits`. The two-column table `| U14 | n-3, n-4 |` in the U14 section of `plan.md` matches the row pattern `\| U[0-9]+ \|.*` of the unit table. See decision D2.

## 2. Behavior required

The scope line has exactly this form, one space between fields:

```
tla: scope actions=<A|none> left_alone=<L|none> invariants=<I|none> properties=<P|none> distinct_states=<d> initial_states=<i>
```

- `A`: the name of each disjunct of the `Next ==` line of the generated main module, in the order of that line, joined by `,`. A disjunct `(\E r \in S : Op(r))` gives `Op`. `Next == FALSE` gives `none`.
- `L`: each operation of `LoweredModel.leftAlone()` as `Class::op`, sorted, joined by `,`. An operation is left alone when it gives no action of `Next`, has no OCL expression body (not a query), is not the model's `init` operation, and is not a procedure of a `process` operation.
- `I` and `P`: the names of the `INVARIANT` and `PROPERTY` lines of the generated cfg, in cfg order.
- `d` and `i`: `NoError.distinct()` and `NoError.initial()`, TLC's distinct-state and initial-state counts.

The line goes to the console through `Reporter`, never through `Log.error`. It is printed after every `NoError` of `tla -check`, before any refusal. When `d == i`, the shell then refuses the run with `ONLY_INITIAL_STATES` and clears the spec files like any refusal. `TlcRunner` itself does not refuse it.

`ONLY_INITIAL_STATES` template: `TLC found {} distinct states, all of them initial, so the invariants were checked on the initial states only; {}`. The second argument is `Next declares no action` when `A` is `none`, else `no action of Next leads to a new state`. Site: the model name.

Claims. `run` means `run.sh` with `tla -check -tlc $TLC_JAR out`. Exit is under `-q`.

| # | Input | Expected console (whole transcript, minus prompts) | Exit | `out/` | Judge | Broken variant |
| --- | --- | --- | --- | --- | --- | --- |
| S1 (n-3) | `fire.use` | `tla: scope actions=Counter_new,Counter_tick left_alone=Counter::reset invariants=Small properties=none distinct_states=5 initial_states=1` | 0 | `Fire.cfg Fire.tla` | The `Next ==` line of `out/Fire.tla`, the cfg, and TLC run alone on the same files (5 distinct, 1 initial, per `probes.md`) | A `Reporter` that drops the last action name |
| S2 (n-4) | `nostep.use` | `tla: scope actions=none left_alone=Counter::reset,Counter::tick invariants=Small properties=none distinct_states=1 initial_states=1`, `Error: tla: ONLY_INITIAL_STATES NoStep: TLC found 1 distinct states, all of them initial, so the invariants were checked on the initial states only; Next declares no action`, `tla: deleted out/NoStep.cfg`, `tla: deleted out/NoStep.tla` | 2 | empty | TLC's distinct and initial counts on the same files | A `TlaCommand` without the `ONLY_INITIAL_STATES` check |
| S3 (n-4) | `selfloop.use` | `tla: scope actions=C_same left_alone=none invariants=none properties=none distinct_states=1 initial_states=1`, `Error: tla: ONLY_INITIAL_STATES SelfLoop: ... ; no action of Next leads to a new state`, two `tla: deleted` lines | 2 | empty | As S2 | As S2 |
| S4 (n-4, the run with more states) | `neverfire.use` | `tla: scope actions=Counter_new,Counter_tick left_alone=Counter::reset invariants=Small properties=none distinct_states=2 initial_states=1` | 0 | `NeverFire.cfg NeverFire.tla` | As S2: 2 distinct, 1 initial | A check written `distinct <= initial + 1` must refuse it |
| S5 (live, #256) | `cars1.use` | `tla: scope actions=none left_alone=Car::increaseMileage invariants=MileageNotNegative properties=none distinct_states=1 initial_states=1`, `Error: tla: ONLY_INITIAL_STATES Cars: ...; Next declares no action`, `tla: deleted out/Cars.cfg`, `tla: deleted out/Cars.tla` | 2 | empty | As S2 | As S2 |
| S6 (#239) | `TlcRunner.check` on the files of `locked.use` | `NoError[distinct=17, initial=1, graph=Optional.empty]` | | | The record component is `initial`, and `TlcRunnerTest`'s `new NoError(1, 1, Optional.empty())` keeps its meaning | `NoError.initial` filled from TLC's generated count, which is 2 on a loop (read, the comment that commit 2 removes) |
| S7 (#233 item 1) | Fresh `Locked` files, then `LockedAtomic.tla` with `Next == FALSE` in its body and its header kept | `Refused` with `OUTPUT_MIXED`, site `Locked`, TLC not started | | unchanged | SHA-256 of the bodies (each file after its first line, main then atomic then cfg) against the header digest | A check that compares the headers only |
| S8 (#233 item 1) | The same edit in `Locked.tla` | `OUTPUT_MIXED` | | unchanged | As S7 | As S7 |
| S9 (#238) | `a238attr`, `a238pre`, `a238post`, `a238assoc`, `a238end`, `a238enum` | One line `Error: tla: SETTING_WRONG_ELEMENT <site>: @tla key 'fair' is not allowed on <kind>; it belongs on a class or an operation without result`, with `<site>` and `<kind>`: `Counter::n` an attribute; `Counter::tick::below` a precondition; `Counter::tick::p` a postcondition; `Self` an association; `Self::a` an association end; `Color` an enumeration | 2 | empty | The settings table: no key row names these kinds | A `SettingsParser` that skips one of the six walks |
| S10 (#238, keeps working) | `fire.use` | S1 | 0 | S1 | S1 | none |
| S11 (#252) | `quant.use` | `tla: scope actions=C_new left_alone=none invariants=AllPos properties=none distinct_states=2 initial_states=1` | 0 | `QuantProbe.cfg QuantProbe.tla` | USE's `check` on the state after `!create c:C` reports `AllPos` OK, because `c.s->forAll(x \| x > 0)` is `null` | A quantifier written without the `IF set = Undef` guard: `TLC_OUTPUT_UNKNOWN ... 2111` |
| S12 (#213 item 3) | `ClaimHarness.run` with a claim that holds on the plugin and throws on its mutant | `claims live=1 pending=0 failed=1 surviving-mutants=0` | | | The harness contract: an error is no kill | The base harness, where the exception escapes `run` |
| S13 (#213 item 3) | The live claims `b-34` (`StepClaims`) and `b-30` (`LivenessClaims`) with the mutant `stringForNumber` of `ClaimHarnessTest.H13` | `holds` throws `AssertionError` (inferred from `ClaimHarnessTest.H13`, which measures it for `b-44`; not run on the tried diff) | | | `StepRun.checked` fails on a refusal or a TLC failure | The base: `holds` returns false, which reads as a kill (read) |
| S14 (#220 item 4, keeps working) | `late220.use`, `late220b.use` | The base lines of section 1 | 2 | empty | The U6 rule 2.4 | none: records that the item does not reproduce |
| S15 (keeps working) | Every target of `//plugins/TlaPlugin:unit`, `:it`, `:gate_test` | PASSED | | | | |

S6 to S8 run at the `TlcRunner` port, as `TlcRunnerTest` does. S12 and S13 run in `ClaimHarnessTest`, `StepClaimsTest` and `LivenessClaimsTest`.

New gate line: `claims live=72 pending=4 failed=0 surviving-mutants=0`. It does not change. n-3 and n-4 are judged by `TlaCommandTest` and by the formal skill of commit 16, not by `ClaimHarness`: the harness mutation types (`ProgramChange`, `SpecChange`, `DisableRule`) cannot plant a broken `Reporter` or `TlaCommand`, and the unit table of `plan.md` gives U14 "Live after 72". See D2.

What the closing commits must show, one line each:

1. Commit 1, `corpus.py`: the run gives 3 rows `pass` with `exit_q` 0 and `scope` no, and 41 rows `refused`, as `evidence/u14-proto/corpus-base.tsv`; `ruff check` passes.
2. Commit 14, `steps_check.py` (#241): an `error` case fails when TLC stops on an `Assert`, a new `make-broken-jar.sh` variant that asserts on an `error` case fails with `--limit 40`, and the real jar passes with `--limit 40`.
3. Commit 16, skills: `verify-tla-plugin-pipeline` judges S1 to S5 for 0, 1 or 2 settings steps, a step enabled or not, 0 or 1 invariant and 0 or 1 operation left alone, and fails on both broken variants of S1 and S2. The `verify-tla-plugin` journeys whose pass now prints a scope line are updated. `verify-tla-plugin-expr` widens its scope to S11's quantifier.
4. Commit 17, corpus rerun: `Cars.use`, `CallSequence.use` and `RecursiveOperations.use` are refused with `ONLY_INITIAL_STATES`, no row has `exit_q` 0 without `scope` yes, and the other 41 rows keep their `status` and `codes`. With the decision of section 3, `RecursiveOperations.use` gives `left_alone=none`, because `fac` and `recurse` are queries. The prototype printed them.

## 3. Where the change goes

Components and files, by `shape.md`. No port signature changes. `port-signatures.tsv` names no record component.

| Commit | Component | File | Change |
| --- | --- | --- | --- |
| 2 | api | `api/NoError.java` | Rename the component `generated` to `initial`. One reader in main: `TlcRunner.check`, the `dumpGraph` path |
| 3 | self-model, api | `model/tla-plugin.use`, `api/RefusalCode.java` | One `Refusal` object `ONLY_INITIAL_STATES` with the template of section 2, the enum constant between `NO_MODEL` and `ORDERED_END`. `unit_DriftTest` checks the generated file |
| 5 | api | `api/LoweredModel.java` | `record LoweredModel(Ir.Model model, Settings settings, List<OpRef> leftAlone)`, copied in the compact constructor |
| 5 | read | `read/StateLowering.java`, `read/Lowering.java` | `StateLowering.lower` returns `LoweredModel`. `run()` collects each operation where `operation(cls, op)` gives no action, with no expression body and not `init`, then removes the procedures of each `Ir.Processes`. `Lowering` returns it when no refusal was noted |
| 5 | shell | `shell/Reporter.java` | `static List<String> actions(GeneratedSpec)` and `static void scope(NoError, List<String>, LoweredModel, GeneratedSpec)` |
| 5 | shell | `shell/TlaCommand.java` | `checkWith` takes the `LoweredModel` and `GeneratedSpec` of `run`. On `NoError`: scope line, then the `ONLY_INITIAL_STATES` refusal when `distinct == initial` |
| 7 | tlc | `tlc/TlcRunner.java` | `OUTPUT_MIXED` also when the main header digest differs from the SHA-256 of the bodies |
| 9 | read | `read/Target.java`, `read/SettingsParser.java` | Six new `Target.Kind` values with no key row, and a walk over attributes, pre and postconditions, associations, association ends and enumerations |
| 11 | core | `core/Emitter.java` | The `Ir.Quant` branch of `ex` guards an undefined collection |
| 13 | test harness | `harness/ClaimHarness.java`, `StepClaims.java`, `LivenessClaims.java`, `LivenessClaimsTest.java`, `StepClaimsTest.java`, `StepRun.java` | See section 4 |

Root causes, each with the file and line on the base and the evidence that ties it to the symptom:

- #256 and the missing scope: `TlaCommand.checkWith` (line 86) calls `Reporter.verdict`, and `Reporter.verdict` (lines 29 to 41) has no branch for `NoError`. So a pass prints nothing, and nothing compares `distinct` with the initial count. Evidence: `nostep` and `cars1` exit 0 with `Next == FALSE`.
- #239: `TlcRunner.parse` line 286 builds `NoError(distinct, initial, ...)`, and line 120 copies `done.generated()`. Both paths carry the initial count, so the name is the fault, not the value. Evidence: `distinct=17, generated=1` on `Locked`, where TLC reports more than 1 generated state.
- #233 item 1: `TlcRunner.check` lines 94 to 97 compare the digest of the main header with the digest of the cfg header. Nothing reads the bodies, and the atomic file is not read at all. Evidence: S7 and S8 on the base.
- #238: `SettingsParser.parse` lines 35 to 54 visit the model, classes, operations and class invariants only. A key on any other element is never read. Evidence: `a238attr` exits 0 with the spec written. The settings table already refuses a key on a known element of the wrong kind (`SettingsTable.apply` line 137), so the fix routes the other elements through it.
- #252 quantifier: `Emitter.ex`, the `Ir.Quant` branch (line 1275), writes `\A x \in set : ...` with no guard, while the `AnyOf` branch two blocks above guards `set = Undef`. TLC then evaluates `x \in Undef` and stops with message 2111. Evidence: S11 on the base.
- #213 item 3: `StepRun.verdict` returns empty on a refusal or a TLC failure, and the `catch (AssertionFailedError)` blocks of `StepClaims.apply` and `LivenessClaims.apply` return false for a mutant. `ClaimHarness.run` does not catch an exception of the mutant run. Read.

## 4. Smallest change

In plain words:

1. Rename `NoError.generated` to `initial` and drop the comment that explains the old name.
2. Add the refusal `ONLY_INITIAL_STATES` to the self-model and the generated enum.
3. `LoweredModel` carries the operations left alone, computed in `StateLowering.run`. `TlaCommand` prints the scope line after a `NoError` and refuses the run when TLC's distinct count equals its initial count. The action names come from the `Next ==` line of the generated module. Names never come from TLC's output.
4. `TlcRunner.check` recomputes the SHA-256 of the three bodies and refuses `OUTPUT_MIXED` when it differs from the header digest.
5. `SettingsParser` hands every `@tla` key on an attribute, a precondition, a postcondition, an association, an association end or an enumeration to `SettingsTable.apply`, with a `Target.Kind` that no row accepts. The table then refuses it with `SETTING_WRONG_ELEMENT` and the kinds that the key belongs on.
6. `Emitter` writes a quantifier over a collection that can be undefined as `(IF (set) = Undef THEN Undef ELSE (\A x \in set : ...))`, as `AnyOf` does.
7. `StepClaims` and `LivenessClaims` call `StepRun.checked`, lose their `catch` blocks, and `LivenessClaims.counter` takes its spec with `orElseThrow`. `StepRun.verdict` is deleted, `StepRun.tlc` stays (`CollectionClaims` uses it). `StepClaimsTest` moves its three calls to `checked`. `ClaimHarness.run` counts a mutant run that throws as `failed`.

Test commits:

- Commit 4, `TlaCommandTest`: the probes `fire`, `nostep`, `neverfire` and `selfloop` as resources under `src/test/resources/models/`, run through the shell. Assert S1 to S4 line for line. On the parent: no scope line, and `nostep` passes.
- Commit 6, `TlcRunnerTest`: S7 and S8 on files that `SpecWriter` writes for a refinement model, edited below the header. On the parent: a `PropertyViolated` or `NoError` verdict. The same commit changes `support/Specs.fromResource` so that the digest of its files is `Env.sha256Hex(tla + cfg)`, the digest SpecWriter would write. Without that, every `fromResource` case of `TlcRunnerTest` and `TlcRunnerStepsTest` is refused `OUTPUT_MIXED` on commit 7 (measured: both targets failed with `OUTPUT_MIXED` on `OneState`, `Violated`, `AssertFails` and `AssumeFalse`). The fixture change passes on the parent.
- Commit 8, `SettingsParserTest`: S9 at the `ReadTestPort`, refusal code and site. On the parent the attribute, precondition, association and association end cases read `Ok`.
- Commit 10, `ExprClaimsTest`: S11 at the shell or through `StepRun.checked`. On the parent: `TLC_OUTPUT_UNKNOWN`.
- Commit 12, `ClaimHarnessTest`, `StepClaimsTest`, `LivenessClaimsTest`: S12 and S13. On the parent S12 throws out of `run`, and S13's `holds` returns false (read).
- Commit 15, `ProcedureRefusalsTest`: S14. `late220b` also gets the `UNKNOWN_STATEMENT` tail-call refusal, so assert that the list contains `LATE_PROCESS_CREATION` at `C::mk2`. It passes on the parent.

Tried diff: `<evidence>/fix-14.diff`, 714 lines, on `73a23166`. It holds commits 2, 3, 5, 7, 9, 11 and 13, plus the `Specs.fromResource` fixture of commit 6. It holds no test of commits 4, 6, 8, 10, 12 or 15.

Run on the tried diff:

| Command | Exit | Result |
| --- | --- | --- |
| `bazel build //use-assembly:use_home @tla2tools//file` | 0 | |
| `runall.sh` on every probe | | `<evidence>/spec-14/behavior-fix.txt`: every line of S1 to S5, S9, S11 and S14 |
| `bazel test --config=ci //plugins/TlaPlugin:unit //plugins/TlaPlugin:it //plugins/TlaPlugin:gate_test` before the fixture change | 3 | 46 of 49 pass. `it_TlcRunnerTest` and `it_TlcRunnerStepsTest` fail with `OUTPUT_MIXED` on the hand-written fixtures. `it_CoverageTest` fails as on the base. `it_ClaimHarnessTest`, `it_ClaimRunPart0Test` to `it_ClaimRunPart2Test`, `it_StepClaimsTest`, `it_LivenessClaimsTest`, `it_TlaCommandTest`, `it_SettingsParserTest`, `it_ExprClaimsTest`, `it_StepsShellTest`, `it_LivenessShellTest` and `unit_DriftTest` pass, so no live mutant errors under the #213 rule |
| `bazel test --config=ci //plugins/TlaPlugin:it_TlcRunnerTest //plugins/TlaPlugin:it_TlcRunnerStepsTest` after the fixture change | 0 | 2 of 2 pass |
| `bazel test --config=ci //plugins/TlaPlugin:it_CoverageTest` on the base commit | 3 | The same `ArrayIndexOutOfBoundsException` |
| `<evidence>/hidden/live.sh` on the base | 1 | 15 `FAIL` lines, `<evidence>/hidden/live-head.txt` |
| `<evidence>/hidden/live.sh` on the tried diff | 0 | `PASS live`, `<evidence>/hidden/live-fix.txt` |

Decisions:

- D1. The action names come from the `Next ==` line of `GeneratedSpec.main()`, not from `LoweredModel`. The emitter builds that line from its own list of names, and processes and call records appear there as `(\E r \in S : Op(r))`. Recomputing the names from the IR would copy the emitter's naming rules into the shell. Adding the list to `GeneratedSpec` would change 13 test call sites that build a `GeneratedSpec`, in a code commit. The decision row "names come from the `LoweredModel` and the cfg, never from TLC's output" keeps its point: no name comes from TLC.
- D2. n-3 and n-4 stay out of `coverage.tsv`, and the gate line stays `live=72`, as the unit table of `plan.md` says. The two-column table `| Unit | Claims |` with the row `| U14 | n-3, n-4 |` in the U14 section breaks `it_CoverageTest` on the base. The table is rewritten so that no line matches `\| U[0-9]+ \|` outside the unit table, before any code commit.
- D3. Queries are not left alone, per the decision row. So `RecursiveOperations.use` prints `left_alone=none`, where the prototype printed `Rec::fac,Rec::recurse`.
- D4. A `step="call"` key on an operation with no body gives no action and is now listed in `left_alone`. It is still not refused. See section 5.

## 5. Found, not fixed

- `it_CoverageTest` fails on the base `73a23166`: the U14 claims table in `plan.md` matches the unit-table pattern of `CoverageTest.planUnits` (measured). See D2.
- A `use -q` run whose command file ends with `exit` exits 1 on a pass (measured on `fire.use`). A command file that ends with `exit` therefore makes a pass look like a failed `check` under `-q`.
- `StateLowering.operation` returns no action and no refusal for an operation with `step="call"` and no body (read, the branch `!(role instanceof SettingsStep) || !op.hasStatement()`). After U14 the scope line names it in `left_alone`, but the run still passes.
- `late220b.use` gets `UNKNOWN_STATEMENT` for a call that ends a procedure body, next to the `LATE_PROCESS_CREATION` it was written for (measured). It is a second refusal, not a wrong answer.
- `ONLY_INITIAL_STATES` with one state reads "1 distinct states". The template has no singular form.
