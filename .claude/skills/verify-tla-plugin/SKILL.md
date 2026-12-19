---
name: verify-tla-plugin
description: Drive the real USE shell with the TLA+ plugin jar (use-gui.jar -nogui, the plugin in lib/plugins) on a model and a command file, and judge the whole transcript, the exit status and the files left in the output folder against a reviewed expectation. Use after any change under plugins/TlaPlugin/, or when asked to confirm what the `tla` command prints, refuses, writes or deletes.
---

# Verify the TLA+ plugin in the USE shell

The USE home is `bazel-bin/use-assembly/use_home`, built by `bazel build //use-assembly:use_home` (the `use-gui.jar` and the plugin jars of `lib/`).

A user reaches the plugin through USE's shell. A run loads a model, feeds USE a command file, and records what the shell printed, the exit status, and the files under `out/`. Paths are relative to the repository root. `<evidence>` is a folder you choose outside the checkout.

A run counts only after `scripts/drive.sh` printed `PASS` for it. Do not judge a transcript by eye.

A run that names an output folder also writes `out/tla-verdict.json` since U15, and each journey's `expected-files.txt` lists it. The prose of the journeys below speaks of the spec files only. The `-q` exit status is the status of the outcome: 0 pass, 4 refusal, 5 timeout, 10 to 14 TLC's verdicts, and 2 for an error that USE reports itself.

## Launch

USE is a short-lived process here. Launch means build the plugin jar once per source change.

1. Build the USE home and test the plugin with Bazel. It needs Java 21.
	`bazel build //use-assembly:use_home`
	The USE home is `bazel-bin/use-assembly/use_home`. The plugin jar is `bazel-bin/use-assembly/use_home/lib/plugins/TlaPlugin.jar`.
	`bazel test //plugins/TlaPlugin/...`
	It compiles with Error Prone, runs `DriftTest`, the JUnit and ArchUnit tests and Checkstyle, and runs `//plugins/TlaPlugin:gate_test`, which is `plugins/TlaPlugin/gate.sh`. The gate takes no argument. Bazel gives it every input as a runfile, and it plants the Error Prone and Checkstyle sources itself.
2. Ready means that the doctor prints `doctor: worth driving`.

`drive.sh` builds a private USE home for each run with `scripts/use-home.sh`. It symlinks the USE home's entries and puts the plugin jar alone in `lib/plugins`, so the USE home you pass stays unchanged.

## Doctor

`.claude/skills/verify-tla-plugin/scripts/doctor.sh <USE home> <plugin jar> [tla2tools.jar]`

It checks Java 21, the USE jars, the plugin jar's `useplugin.xml` and `TlaCommand`, and that USE 7.5.0 starts with the plugin and answers `tla` with `TLA_USAGE`. With the third argument, it checks the pinned sha256 of `tla2tools.jar`. It changes no input.

## Drive

`.claude/skills/verify-tla-plugin/scripts/drive.sh <USE home> <plugin jar> <journey dir> <evidence> [tla2tools.jar]`

Each folder under `journeys/` is one journey. The header of `drive.sh` lists its files: `in/`, `in-repo`, `cmds`, `mode`, `expected.txt`, `expected-exit`, and `expected-files.txt`. The feature map in `features/README.md` says which journey proves which feature. To run all journeys, use this loop.

```sh
for j in .claude/skills/verify-tla-plugin/journeys/*/; do
	.claude/skills/verify-tla-plugin/scripts/drive.sh "$USE_HOME" "$PLUGIN_JAR" "$j" "$EVIDENCE" "$TLC_JAR"
done
```

To add a journey, write `in/`, `cmds` and `mode`, run `drive.sh` once, and read `transcript.txt`, `files.txt` and `exit` in the evidence folder against the spec. Copy them to `expected.txt`, `expected-files.txt` and `expected-exit` only after that reading.

## Evidence

`drive.sh` writes `<evidence>/<journey>/` with `cmds`, `transcript.raw`, the normalized `transcript.txt`, `files.txt`, `exit`, `verdict`, and one `.diff` per comparison. A spec-mode journey also keeps `quiet.raw` and `files-transcript-run.txt`. Normalization drops the JVM's `Picked up` lines and writes `<run>`, `<home>` and `<tla2tools.jar>` in place of the run folder, the private home, and the jar path.

The proof standard is the real user path: the shell command, never a call into the plugin's classes. A journey proves a side effect with the sha256 of every file under `out/`, not with the transcript alone.

## Cleanup

`drive.sh` deletes its run folder and its private home when it exits, also on a failure. It never deletes `<evidence>`. It starts no process that outlives it.

## Read a failure

- `transcript.diff` shows a changed, missing or extra line. A changed refusal message is a failure, even when the code is the same.
- `files.diff` shows a file that was written, deleted or changed against the expectation.
- `exit.diff` shows the exit status. In spec mode it comes from the `-q` run.

When the change was intended, read the spec of the change and the new transcript, then update the expectation in the same commit as the code. Do not change an expectation to make a run pass.

## Shown to fail

On a copy of the repository built in a scratch folder and never committed, `TlaCommand.clear` lost its `SpecWriter.clear` call. On that jar, `generated-deleted` fails with `files.diff` listing the two generated files that stay, and `output-unwritable` fails with the `OUTPUT_UNWRITABLE` line missing. The other six journeys of that run pass on both jars. All eight pass on the unbroken jar. The ninth journey, `self-model-refused`, was added later and was run on the unbroken jar only.

Since U16 the journeys `check-stops-before-tlc` and `self-model-refused` print one `tla: slice removed=...` line that lists each element of the self-model that the plugin does not lower, with its refusal code or the removed element it depends on. `self-model-refused` ends in `GENERATED_PARTIAL`, and `check-stops-before-tlc` reaches TLC on the slice. Since U18a it ends in `PARTIAL_PASS` with exit 3, because `Run::start` ranges over its Boolean parameters and its five actions label an edge. Before U18a it ended in `ONLY_INITIAL_STATES`, because `Run::start` was removed and no action was left. The journey names keep their older wording. The paragraph below describes the earlier whole-model refusal. When the model gained the `effects` attribute and the R7, R10 and R14 invariants, both journeys failed on their old expectation. In each, `transcript.diff` listed the same 8 new lines and nothing else, and every new line is an explicit refusal. Both expectations now hold the 8 lines. The other eight journeys passed unchanged on the jar that the gate builds at this commit. U12 lowers a settings step with parameters, so the refusal of `Run::start` now names its parameter: `a parameter of a settings step with no domain: loaded of Run::start is not lowered yet`. Both transcripts changed in that one line, which is still an explicit refusal.

The journey `constants-check-passes` fails on a jar whose emitter drops `UNCHANGED`. `.claude/skills/verify-tla-plugin-steps/make-broken-jar.sh` builds that jar. The spec is not written, so `files.diff` lists the missing `ConstProbe.cfg` and `ConstProbe.tla`. The journey passes on the unbroken jar.

## Live check of a violated property and a deadlock

The journey `property-violated` loads `e1-counter-three.use`. Its `isThree` is an `eventually` property, and the counter stops at 2, so the property fails. `tla -check` prints `Error: tla: PROPERTY_VIOLATED Eventually_Counter_isThree after 3 steps` and exits 13 under `-q`. The spec and its cfg stay in `out/`, proved by sha256.

The journey `deadlock` loads `s5-s5-deadlock.use`. Its `@tla(init=..., checkDeadlock="true")` turns deadlock checking on. After two `inc` steps and two `tick` steps, no step is enabled. `tla -check` prints `Error: tla: DEADLOCK after 4 steps` and exits 2.

Both journeys were driven on the jar of the U4 change. Their expectations were read against claims C7 and C5 of the U4 spec before they were copied.

## Live check of the settings steps

The journey `constants-check-passes` loads `probe-constants.use`, sets `N = 3, K = Set{1, 2}`, and runs `tla -check`. It passes when the shell prints the scope line and no error line, exits 0, and leaves `ConstProbe.tla` and a `ConstProbe.cfg` with `CHECK_DEADLOCK FALSE`, proved by sha256.

The reachable values of `n` come from `scripts/reachable.sh <tla2tools.jar> <out dir> ConstProbe Counter_n Counter`. It dumps TLC's states of the generated spec and prints `0,1,2,3`.

## Live check of processes

The journey `process-lowered` loads `u9a-locked.use`, a lock taken by `await` and shared by two `process run()` operations. `tla -check` prints only the scope line and exits 0. `Locked.tla` and `Locked.cfg` stay, which the sha256 sums prove. TLC on that folder finds no error in 17 distinct states (measured). The journey `process-refused` loads `refuse-late-await.use`, where an `await` follows an assignment in a process step. `tla out` prints `AWAIT_NOT_FIRST Inc::run: ...` and exits 4, and no spec file is written. Both expectations were read against the U6 spec before they were copied. On a jar whose `Emitter` leaves `Terminating` out of `Next` (`verify-tla-plugin-process/make-broken-jar.sh`), `process-lowered` fails. The run exits 11 with a deadlock line, and the spec files differ from the expected sha256. `process-refused` is unaffected. Both pass on the unbroken jar, as do the other 16 journeys. The formal check of what the lowered process means is `verify-tla-plugin-process`.

## Live check of choices

The journey `choice-lowered` loads `pick.use`, whose process adds elements to a set with `with` and picks one with `any`. `tla -check` prints only the scope line and exits 0. `Pick.tla` and `Pick.cfg` stay, which the sha256 sums prove, with `CHECK_DEADLOCK TRUE` in the cfg. TLC on that folder finds no error in 8 distinct states of `(s, ok, n)` (measured). The journey `choice-refused` loads `refuse-either-outside.use`, where `World::setup` holds an `either` outside a process step. `tla out` prints `CHOICE_OUTSIDE_PROCESS World::setup: an either outside a process step is not supported.` and exits 2. No file is written.

Both expectations were read against the U7 spec before they were copied. On a jar whose `Prelude` gives `0` instead of `Undef` to `AnyOf` when no element matches, `choice-lowered` fails. The run exits 12 with `INVARIANT_VIOLATED emptyMatch after 0 steps`, and the spec files differ from the expected sha256. On a jar whose `BodyLowering` has no row for `MEitherStatement`, `choice-refused` fails. The transcript has `UNKNOWN_STATEMENT World::setup: statement MEitherStatement is not supported.` in place of the refusal. Each journey passes on the other broken jar and on the unbroken one. Both broken jars were compiled in a scratch folder, and the checkout stayed unchanged. The formal check of what a lowered `either` or `with` means is `verify-tla-plugin-process`.

## Live check of procedures

The journey `procedure-lowered` loads `u9b-proc.use`, where two processes call the procedures `acquire`, `add` and `release` of one lock. `tla -check` prints only the scope line and exits 0. `Proc.tla` and `Proc.cfg` stay, which the sha256 sums prove. TLC on that folder finds no error in 39 distinct states (measured), the count of the PlusCal probe `Proc.tla`. The journey `procedure-recursive-refused` loads `refuse-recursive-procedure.use`, where `Lock::rec` can call itself. `tla out` prints `RECURSIVE_PROCEDURE Lock::rec: ...` and exits 2, and no file is written.

Both expectations were read against the U8 spec before they were copied. On a jar whose `Emitter` returns from a procedure to the end of the process (`verify-tla-plugin-process/make-broken-jar.sh ... return-done`), `procedure-lowered` fails. The run exits with the status of TLC's verdict, not 0, and the spec files differ from the expected sha256. `procedure-recursive-refused` passes on that jar. Both pass on the unbroken jar. The formal check of what a lowered call and return mean is `verify-tla-plugin-process`.

## Live check of refinement

The journey `refines-violated` loads `u9c-wrong.use`, two processes that take a lock by `await` under `refines atomic` with no map. `tla -check` prints `Error: tla: PROPERTY_VIOLATED Refines after 1 steps` and exits 13. `Wrong.tla`, `Wrong.cfg` and the atomic module `WrongAtomic.tla` stay, and the sha256 sums show it. The journey `refines-non-process-step` loads `u9c-bump.use`, with a settings step `Counter::bump` under `refines atomic`. `tla out` prints `REFINES_NON_PROCESS_STEP Counter::bump: ...` and exits 2, and no file is written.

Both expectations were read against the U9 spec before they were copied. Each journey was run on a jar built in a scratch folder (`verify-tla-plugin-refines/make-broken-jar.sh`, which leaves the checkout unchanged). On the `settings` variant, whose atomic `Spec` is `[][TRUE]_vars`, `refines-violated` fails: the run exits 0 and the three files differ from the expected sha256. On the `refusal-off` variant, where `ModelAnalysis` skips the refusals under refines atomic, `refines-non-process-step` fails: the run exits 0 and writes the three files of `Bump`. Each journey passes on the other broken jar and on the unbroken one. The formal check of what a refinement verdict means is `verify-tla-plugin-refines`.

## Live check of ENABLED

The journey `enabled-refused` loads `refuse-enabled-body.use`, the lock toy whose step `Rel` assigns `self.oclIsEnabled()`. `tla out` prints four lines and exits 4, and no spec file is written. The first is `ENABLED_OUTSIDE_INVARIANT W::run: ...` for the step. The next three are `ENABLED_OF_REFUSED_STEP Lock::<invariant>: ...` for `SomeoneCanMove`, `EnP1` and `EnP2`, because each reads `oclIsEnabled()` of the refused process. The journey `enabled-invariant-violated` loads `u7-lock.use`, whose invariants read `oclIsEnabled()` under `exists` over `W.allInstances()`. `tla -check` prints `INVARIANT_VIOLATED EnP2 after 1 steps` and exits 12. After `p1` takes the lock, `p2` is blocked at `Acq`, so `EnP2` is false. `Lock.tla` and `Lock.cfg` stay, which the sha256 sums show.

Both expectations were read against the U10 spec before they were copied. Each journey was run on a jar built in a scratch folder (`verify-tla-plugin-process/make-broken-jar.sh`, which leaves the checkout unchanged). On the `enabled-true` variant, where `Emitter` writes `TRUE` for `ENABLED`, `enabled-invariant-violated` fails: TLC reports `DEADLOCK after 4 steps` in place of the violation, and the spec files differ from the expected sha256. On the `enabled-outside` variant, where `ExprLowering` skips the refusal of `oclIsEnabled()`, `enabled-refused` fails: the first line reads `UNKNOWN_OPERATION W::run: operation oclIsEnabled(W) is not supported.` Each journey passes on the unbroken jar. The formal check that `oclIsEnabled()` equals `ENABLED` in every state is `verify-tla-plugin-process`.

## Live check of what a pass covers

The journey `scope-line-pass` loads `u14-fire.use`, a `Counter` class with `step="new"`, a step `tick` and an operation `reset` with no `@tla` key. `tla -check -tlc` prints `tla: slice removed=none omitted=Counter::reset(not_run)`, then `tla: scope actions=Counter_new,Counter_tick invariants=Small properties=none never_enabled=none distinct_states=5 initial_states=1`, then `PARTIAL_PASS the run did not cover Counter::reset`, and exits 3 (U16: the run reaches TLC on the whole spec but does not cover the operation that has no `@tla` key). `Fire.tla` and `Fire.cfg` stay, which the sha256 sums prove.

The journey `only-initial-refused` loads `u14-cars1.use`, `Cars.use` of the USE examples with `@tla(objects="1")` on `Car`. Its `Next` is `FALSE`, so TLC checks the one initial state. `tla -check -tlc` prints the scope line with `actions=none` and `distinct_states=1 initial_states=1`, then `Error: tla: ONLY_INITIAL_STATES Cars: TLC found 1 distinct states, all of them initial, so the invariants were checked on the initial states only; no action of Next leads to a new state`, then two `tla: deleted` lines. It exits 4 and `out/` holds only `tla-verdict.json`. The base printed nothing and exited 0 on this model.

Both models are copies, in each journey's `in/`, of the test models of `TlaCommandTest`. The Bazel target reads no Java test resource, so `in-repo` cannot name them. Each expectation was read against the U14 spec before it was copied. Each journey was run on a jar built in a scratch folder with `.claude/skills/verify-tla-plugin-steps/make-broken-jar.sh`. On the `dropaction` variant, where the scope line drops the last action name, `scope-line-pass` fails, and the line reads `actions=Counter_new`. On the `noinitial` variant, where `TlaCommand` does not refuse a run with only initial states, `only-initial-refused` fails, because the run exits 0 and the files stay. Each journey passes on the other broken jar and on the unbroken one.

The seven journeys that pass a `tla -check` (`constants-check-passes`, `labelled-body-lowered`, `process-lowered`, `choice-lowered`, `procedure-lowered`, `expr-core-checked` and `map-checked`) each gained the one scope line. `choice-lowered` and `map-checked` also have other `Pick` and `MapAttr` files, because a quantifier over a collection that can be undefined is now written `IF set = Undef THEN Undef ELSE ...` (#252). Their distinct-state counts, 8 and 12, did not change.

## CI entry

`ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>` runs the check with no agent. In CI, `TlaPluginSkillsIT` of `plugins/TlaPlugin/checks` runs it as the Bazel test `//plugins/TlaPlugin/checks:it_TlaPluginSkillsIT`, one dynamic test per skill folder.

1. Build the inputs.
	`bazel build //use-assembly:use_home`
2. From the repository root, run the check on the shipped distribution with absolute paths, which the doctor needs. `<tla2tools.jar>` is the pinned jar that Bazel downloads.
	`u="$PWD/bazel-bin/use-assembly/use_home"`
	`.claude/skills/verify-tla-plugin/ci.sh "$u" "$u/lib/plugins/TlaPlugin.jar" <tla2tools.jar> <work dir>`

`ci.sh` exits 1 when the check fails. It exits 2 with `missing input: <path>` when the USE home, the plugin jar or `tla2tools.jar` is absent.

## Live check of expressions

The journey `expr-refused` loads `barepow.use`. `tla out` prints the one line `BARE_POW C::barePow: operation pow(Integer, Integer), whose result is a Real, is not supported.`, exits 4 and writes no spec file. The journey `expr-core-checked` loads `core.use`, the model of 27 invariants over the standard OCL operations. `tla -check -tlc` prints only the scope line and exits 0. `Core.tla` and `Core.cfg` stay, which the sha256 sums prove. TLC on that folder finds no error in 4 distinct states (measured).

Both expectations were read against the U11 spec before they were copied. Each journey was run on a jar built in a scratch folder, and the checkout stayed unchanged. On a jar whose `ExprLowering` refuses `pow` with `UNKNOWN_OPERATION` in place of `BARE_POW`, `expr-refused` fails on that line. On a jar whose `Prelude` defines `UXor` as `a = b`, `expr-core-checked` fails: the run exits with the status of TLC's verdict, not 0, and the files under `out/` differ from the expected sha256. Each journey passes on the unbroken jar. The formal check of what a generated expression means is `verify-tla-plugin-expr`.

## Live check of collections and limits

The journey `map-checked` loads `map.use` from `p2p/tla-plugin/handover/models/a/`, whose `pc` is a `Map(Integer, String)` that the step `step(k, v)` updates with `put`. `tla -check -tlc` prints only the scope line and exits 0. `MapAttr.tla` and `MapAttr.cfg` stay, which the sha256 sums prove. TLC on that folder finds no error in 12 distinct states (measured), the count of a hand-written function-set judge. The journey `powerset-limit` loads `powerset-limit.use` from the same folder, whose invariant calls `Set{1..17}->powerset()`. `tla -check -tlc` prints the one line `Error: tla: EVALUATION_ERROR powerset() of a set with 17 elements would have 2^17 elements; the limit is 16 elements.` and exits 14. The spec and the cfg stay in `out/`, as after any TLC verdict. USE prints the same text for `? Set{1..17}->powerset()->size()`.

The expectations were read against the U12 spec before they were copied. Each journey was run on a jar built in a scratch folder with `.claude/skills/verify-tla-plugin-expr/make-broken-jar.sh`, and the checkout stayed unchanged. On the `map-get-defined` variant, where `MapGet` gives `"a"` for a key outside the map, `map-checked` fails. The run prints `INVARIANT_VIOLATED missing after 0 steps` and exits 12. On the `powerset-unguarded` variant, where `PowersetGuard` never refuses, `powerset-limit` fails. The run prints no error line and exits 0, because TLC computes the 131,072 subsets. Each journey passes on the unbroken jar. The formal check of what a generated collection expression means, and of each limit at 16, 17, 65,536 and 65,537, is `verify-tla-plugin-expr`.

## Coverage record

| File | Covered part |
|---|---|
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/shell/TlaCommand.java` | `performCommand`, `run`, `refuse`, `clear` and its refusal, the argument parser and the usage error (its usage line only: the deleted verdict file is judged by `verify-tla-plugin-pipeline`) |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/shell/Reporter.java` | the refusal, `deleted` and `internal` lines, the scope line and the status of each refusal |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/store/SpecWriter.java` | `clear`, `generatedFiles`, `unwritable`, the generated header and the verdict file |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read` | the `NO_MODEL` and `CONSTANTS_UNSET` refusals, `Lowering`, and the lowering refusals that the journeys print (`StateLowering`, `BodyLowering`, `ExprLowering`, `Refusals`) |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | the spec and cfg written for `probe-constants.use`, proved by the sha256 of the files of `constants-check-passes`, and `ENABLED` in an invariant, proved by the sha256 of the files of `enabled-invariant-violated` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/ModelAnalysis.java` | the refusals `REFINES_NON_PROCESS_STEP`, printed by `refines-non-process-step`, and `ENABLED_OF_REFUSED_STEP`, printed by `enabled-refused` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/tlc/TlcRunner.java` | the report of a violated refinement, printed by `refines-violated`, and the distinct-state and initial-state counts that the scope line prints |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/RefusalCode.java` | every refusal message the journeys print. The file is generated from the self-model |
| `plugins/TlaPlugin/model/tla-plugin.use` | the input of the journey `self-model-refused`, which `drive.sh` copies from the repository |

Sync commit: `64c3278a`. Round 2 of U18a (`5d8191be`) changed `StateLowering` and `Emitter`: the parameters of a settings step keep the declaration order, and a Boolean parameter with no setting ranges over `{FALSE, TRUE, Undef}` with a possibly undefined local. Two journeys changed, and each change is the new behavior, not a regression. `check-stops-before-tlc` explores 330 distinct states of the self-model, where it explored 83, because each of the four Boolean parameters of `Run::start` now has three values. Its transcript, its verdict hash and its generated files change with that count. `self-model-refused` keeps its transcript, and the hashes of its generated files change with the domains of `Run::start`. `map-checked` keeps its transcript and its verdict, and the hashes of `MapAttr.tla` and `MapAttr.cfg` change: `step(k : Integer, v : String)` listed `p__v, p__k` in the order of a `HashMap` (inferred from the hashes of the names), and now lists `p__k, p__v`, the declaration order. Each journey passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin`, PASSED in 67.8 s). No live pass ran: no source change touched a feature file, and every journey passes. Before it, the sync commit was `a2db247b`. U18a changed `Emitter` and `StateLowering`. A Boolean parameter with no `param_<name>` setting ranges over `{TRUE, FALSE}`, so `Run::start` of the self-model is no longer removed. Three journeys changed, and each change is the new behavior, not a regression. `check-stops-before-tlc` and `self-model-refused` print one `tla: slice removed=...` line without `Run::start(UNKNOWN_MODEL_ELEMENT)`. `check-stops-before-tlc` reaches TLC with the five actions of `Run`, ends in `PARTIAL_PASS` with exit 3 where it ended in `ONLY_INITIAL_STATES` with exit 4, and writes `TlaPlugin.tla` and `TlaPlugin.cfg`, so its `expected-files.txt` lists them. `self-model-refused` keeps `GENERATED_PARTIAL`, and the hashes of its generated files and its verdict change. The plugin writes a settings step with a parameter as a step operator, so the text of `map.use` in `map-checked` changes, whose step `step(k, v)` has parameters. Its transcript and verdict hash are the same, and only the hashes of `MapAttr.tla` and `MapAttr.cfg` change. Each journey passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin`, PASSED in 57.7 s). Before it, the sync commit was `4c26f9cf`. A refusal that writes `out/tla-verdict.json` with `EMPTY_SLICE` now also writes a `slice` list, one entry per element of the model with its status and code, so `choice-refused` has a new `expected-files.txt` hash. The list holds the nine elements of `refuse-either-outside.use` (three classes, three attributes of `Pool`, `Worker::p`, `Worker::run` translated, `World::setup` removed with `CHOICE_OUTSIDE_PROCESS`), read against claim C16c-5 before the hash was copied. Each TLC edge label is cut at its first `(`, and every step operator of a call record or process set is a key of `GeneratedSpec.sources`, so a labelled call record or process that fires is no longer reported never enabled: `labelled-body-lowered` loads `u8-loop.use`, failed on `8cd48105`, and passes. All 30 journeys pass on the jar of `4c26f9cf`. `verify-tla-plugin-pipeline` judges the never-enabled outcome. Before it, the sync commit was `6c33a283`. U16 replaces the whole-model refusal by a slice. Every run that reads a model prints one plain `tla: slice removed=... omitted=...` line, the scope line says `never_enabled=` where it said `left_alone=`, and a model with a refusal tied to one element now writes a partial spec and exits 3 with `GENERATED_PARTIAL`, `PARTIAL_PASS` or reaches TLC. A model with no runnable slice refuses with `EMPTY_SLICE`. 23 of the 30 journeys changed: 15 only by the slice line, the scope line and the spec hashes, and 8 by their status, as `await-in-block-refused`, `enabled-refused`, `expr-refused` and `process-refused` (exit 4 to 3, a spec written), `scope-line-pass` (exit 0 to 3), `choice-refused` (a leading `EMPTY_SLICE` line), and the two self-model journeys. Each new transcript, exit status and file list was read against the U16 spec before it was copied. The seven journeys that did not change are `constants-unset`, `generated-deleted`, `hand-written-kept`, `no-model-keeps-generated`, `no-model-parse-error`, `output-unwritable` and `usage`. `verify-tla-plugin-slice` judges what the slice means, and `verify-tla-plugin-pipeline` the statuses. Before it, the sync commit was `60426394`. A usage error now deletes `tla-verdict.json` in every word of the line that may name a folder, and writes none. The journey `usage` drives `tla`, `tla -x out` and `tla -tlc` with no `out/` folder, so it has no stale file to delete, and its transcript and files are the same as before. No other journey prints a usage line. The journeys do not cover the deletion, so the skill adds no journey: `verify-tla-plugin-pipeline` covers it with six usage cases and a broken jar, and `features/tla-command.md` now states the rule. All 30 journeys pass on the jar of `60426394`. Before it, the sync commit was `91ebaa76`. #270 (`091cc235`) changed the verdict file of a run that writes the spec and does not call TLC from `internal_error` to `generated`, status 0, and added the outcome `generated` to the self-model. No journey lists the content of the verdict file, only its name in `expected-files.txt`, and the journey `self-model-refused` reads the self-model. All 30 journeys pass on the jar of `091cc235`. `91ebaa76` after it only drops comments in the covered Java files, so it needs no rerun. Before it, the sync commit was `57755125`. U15 gives each outcome its own `-q` exit status and writes `out/tla-verdict.json` for every run that names an output folder. The 14 journeys that end in a refusal or a TLC verdict changed their `expected-exit` (4 for a refusal, 11 to 14 for TLC's verdicts), and the 28 journeys that leave `out/` changed their `expected-files.txt` by the verdict file. `usage` and `self-model-refused` changed their transcripts by the `-timeout` option and by the self-model's new class. All 30 journeys pass on the U15 jar. The verdict files themselves, and the statuses of every outcome, are judged by `verify-tla-plugin-pipeline`. Before it, the sync commit was `cef14962`, after `983ba30a`, where U14 added the scope line and the journeys `scope-line-pass` and `only-initial-refused`. To see whether the covered code changed since the sync commit, run this command.

```sh
git diff <sync commit> -- plugins/TlaPlugin/src/main/java/org/tzi/use/tla/shell plugins/TlaPlugin/src/main/java/org/tzi/use/tla/store/SpecWriter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/RefusalCode.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/ModelAnalysis.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/tlc/TlcRunner.java plugins/TlaPlugin/model/tla-plugin.use
```

When it shows a change, read the change, run every journey, and update an expectation only for an intended change. Then move the sync commit.
