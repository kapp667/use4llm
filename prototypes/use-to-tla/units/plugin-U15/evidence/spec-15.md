# Spec 15: one exit status per outcome, and a verdict file

Goal: the TLA+ plugin is never wrong in silence. After U15 a CI job tells each outcome of `tla -check` apart from the exit status of a `use -q` run alone, and reads the same outcome from `tla-verdict.json`, with no console text. USE never reports success wrongly: every `-q` exit status that `develop` gives today stays the same, except the one that #232 shows is wrong.

Files named below sit in `spec-15-files/` next to this spec. `$TLC_JAR` is the pinned `tla2tools.jar`, and `$USE_HOME` is `bazel-bin/use-assembly/use_home`. Every run is `java -jar $USE_HOME/lib/use-gui.jar -H=$USE_HOME -nogui -nr -q <model> <script>`, unless the claim says "without `-q`".

## 1. Behavior today

Measured at the head of `claude/u15-1797534573` (`5cd63c97`, code equal to `82b59eb9`).

| Model | Script | `-q` exit | Files in `out/` |
| --- | --- | --- | --- |
| `fire.use` (pass) | `check.cmd` | 0 | `Fire.cfg`, `Fire.tla` |
| `fire.use` | `check-exit.cmd` (same, then `exit`) | 1 (#232) | `Fire.cfg`, `Fire.tla` |
| `fire.use` | `check.cmd`, then `!create x : NoSuchClass` | 2 | `Fire.cfg`, `Fire.tla` |
| `inv.use` (invariant `Small` false after 3 steps) | `check.cmd` | 2 | `Inv.cfg`, `Inv.tla` |
| `refused.use` (`Real` attribute) | `check.cmd` | 2 | none |
| `prop3.use` (three `eventually` properties) | `check.cmd` | 2. The console line reads `PROPERTY_VIOLATED Eventually_C_isOne, Eventually_C_isThree,, Eventually_C_isTwo` (#206) | spec files |
| `deadlock.use` | `check.cmd` | 2 | spec files |
| `evalerr.use` (failed `assert`) | `check.cmd` | 2 | spec files |
| `onlyinit.use` (`ONLY_INITIAL_STATES`) | `check.cmd` | 2 | none |
| `unbounded.use` | `timeout.cmd` | 2: `-timeout` is a usage error (`TLA_USAGE`) | none |

No run writes a verdict file. Five plugin outcomes share status 2 with every USE error, measured.

#209, read from the prototype's evidence (`timeout.txt`, a scratch build that kept the head's `TlcRunner` and accepted `-timeout 5`): `unbounded.use` printed nothing and wrote no file until an outer `timeout 45` killed it at 45 s. The cause is that `TlcRunner.check` reads TLC's whole output (`readAllBytes`) before it calls `waitFor`, so the bound never fires.

#224 item 1 is #232 with a script that holds only `exit`.

## 2. Behavior required

The outcome table. The self-model holds it, and the build generates the enum `org.tzi.use.tla.api.VerdictOutcome` from it.

| `outcome` | `-q` status | When |
| --- | --- | --- |
| `pass` | 0 | TLC found no error and distinct states exceed initial states |
| `internal_error` | 2 | `PluginError` (`INTERNAL_ERROR`) |
| `partial_pass` | 3 | Reserved for U16. No code path produces it in U15 |
| `refused` | 4 | Any refusal but `TLC_TIMEOUT`, `ONLY_INITIAL_STATES` included |
| `timeout` | 5 | `TLC_TIMEOUT` |
| `assumption_false` | 10 | `AssumptionFalse` |
| `deadlock` | 11 | `Deadlock` |
| `invariant_violated` | 12 | `InvariantViolated` |
| `property_violated` | 13 | `PropertyViolated` |
| `evaluation_error` | 14 | `EvaluationError` |

The `-q` status rule (claim n-5): 2 when an error with no status was logged, else the largest status reported, else 1 when the final check failed, else 0. Without `-q`, every run keeps exit 0.

The verdict file `out/tla-verdict.json`: one JSON object on one line with a trailing newline, keys in this order. `schema` (1), `model` (the USE model name, or `null` when no model is loaded), `outcome`, `exit_status` (the outcome's status). A run with TLC's "no error" adds `distinct_states`, `initial_states` and `actions` (the names that `Next` joins, in order). A violation adds `violated` (a list of names, when the verdict has names) and `steps`. An evaluation error adds `message`. A refusal or a timeout adds `refusals`, a list of objects with `code`, `site` and `message`. `ONLY_INITIAL_STATES` has both the counts and `refusals`.

### Claims

Each claim gives input, command, expected exit status, expected `out/` contents, judge and broken variant. Each claim was measured on the tried diff of section 4, by a shell run or by the named test target, unless it says "not run".

**USE (n-5).** Judge: the status rule above, applied by hand to each case. Broken variant: a `Log` that keeps the last status reported instead of the largest (fails U3 and U4).

- U1. `ShellIT` exit case, model `m.use` of `testfiles/exitcode`, a script that ends with an explicit `exit` after a valid state: exits 0. At the head it exits 1. This is the test that fails on the parent.
- U2. A script that holds only `q`, or only `quit`, exits 0 on `fire.use` (measured).
- U3. A script whose state fails an invariant, then `exit`: exits 1 (`f.cmd` on `inv.use`, measured 1).
- U4. An unknown shell command, then `exit`: exits 2 (measured on `fire.use`).
- U5. A script that holds only `exit`, on a model that loads: exits 0 (`g.cmd` on `inv.use`, measured 0; #224 item 1).
- U6. The output of a script that ends with `exit` does not change: the explicit `exit` prints no check lines. Every `testfiles/shell/tNNN` pair of `ShellIT` passes unchanged. (A first try that ran the `check` command on `exit` printed "checking structure..." and broke 233 of these pairs, measured. The claim matters.)
- U7. Not run. `Log.error(message, status)` for a status from 3 to 125 prints `Error: <message>` exactly as `Log.error(message)` does. A status below 3 or above 125 throws `IllegalArgumentException`, and nothing is printed.
- U8. Not run as a test, measured end to end in P11. The rule, as a pure function of three facts (an error with no status was logged, the largest status, the final check passed): (false, 0, true) gives 0. (false, 0, false) gives 1. (true, 12, true) gives 2. (false, 4, false) gives 4. (false, 12, true) gives 12. A sequence that reports 4 and then 12 gives 12, and 12 then 4 gives 12 (the broken variant gives 4).
- U9. Keep working: every existing exit case of `ShellIT.exitCodeOfQuietRun` keeps its status (29 cases, listed in the test: 2 for refused commands, missing scripts, bad suites and failed `opexit`; 1 for a failed check or a model that does not load; 0 for a valid state or an empty script; 0 without `-q`).

**Plugin (n-6).** Judge: TLC's own verdict on the same files (the `tla:` refusal line or TLC's message, which the transcript without `-q` shows), and the outcome table. Broken variant: a writer that records every outcome as `pass` with status 0 (fails P2 to P7).

- P1. `fire.use`, `check.cmd`: exit 0. `out/` holds `Fire.cfg`, `Fire.tla`, `tla-verdict.json` with `outcome` `pass`, `exit_status` 0, `distinct_states` 5, `initial_states` 1, `actions` `["Counter_new","Counter_tick"]`.
- P2. `inv.use`, `check.cmd`: exit 12. `tla-verdict.json`: `invariant_violated`, 12, `violated` `["Small"]`, `steps` 3.
- P3. `refused.use`, `check.cmd`: exit 4. `out/` holds only `tla-verdict.json`: `refused`, 4, `refusals` with codes `REAL_TYPE` (site `A::r`) and `UNKNOWN_OPERATION` (site `A::bump`). No `.tla` or `.cfg` file (claim b-7 still holds).
- P4. `prop3.use`, `check.cmd`: exit 13. `violated` is the three names `Eventually_C_isOne`, `Eventually_C_isThree`, `Eventually_C_isTwo`. Without `-q`, the console line joins them with `, ` exactly once (#206).
- P5. `deadlock.use`: exit 11, `deadlock`, `steps` 4.
- P6. `evalerr.use`: exit 14, `evaluation_error`, `message` `Counter::tick: assertion 'too big' failed`.
- P7. `onlyinit.use`: exit 4, `refused`, counts 1 and 1, `actions` `[]`, one refusal `ONLY_INITIAL_STATES`. `out/` holds only `tla-verdict.json`.
- P8. A stale `tla-verdict.json` in `out/` is replaced by the run's own (measured on `inv.use`, exit 12). A run that stops with an internal error leaves `internal_error`, 2, and never the stale file (not run).
- P9. When the output folder cannot be written (`OUTPUT_UNWRITABLE`), the run exits 4 and writes no verdict file. A usage error (`tla` with no folder) exits 4 and writes no file. `TlaCommandIoFailureTest` F1a and F1b pass unchanged.
- P10. Without `-q`, `inv.use` with `check.cmd` exits 0 (`h.cmd`, measured 0).
- P11. Two outcomes in one script: `inv.use` checked, then `open refused.use` and a check into another folder, exits 12 (`a.cmd`, measured). An invariant run followed by a failed final check exits 12 (`b.cmd`). A usage refusal followed by a failed final check exits 4 (`c.cmd`). A USE error before an invariant run exits 2 (`e.cmd`). All measured.
- P12. Keep working: `fire.use` with `check.cmd` then `!create x : NoSuchClass` exits 2, as at the head.
- P13. `GeneratedSpec.actions()` lists the names that `Next` joins in order, `Terminating` included, and is empty when `Next` is `FALSE`. Every scope line of `TlaCommandTest` U14_S1 to S5 stays the same.

**Timeout (n-7).** Judge: the wall clock and the process table. Broken variant: the head's `TlcRunner`, which reads TLC's output before it waits.

- T1. `unbounded.use`, `timeout.cmd`: exit 5 within 10 s (measured 5.7 s), `tla-verdict.json` `timeout`, 5, one refusal `TLC_TIMEOUT` with message `TLC ran past 5 seconds`. No `.tla` or `.cfg` is left, and no TLC process is left (`pgrep` on the run's temporary folder finds none).
- T2. Not run. `TlcRunner.check` called directly with `TlcRunOptions(false, 5)` on a spec with no bound returns `Refused(TLC_TIMEOUT)` within 10 s. On the head's runner it hangs: give the test a 15 s preemptive limit, so it fails on the parent.
- T3. `-timeout 0`, `-timeout -1`, `-timeout x` and a trailing `-timeout` are usage errors (`TLA_USAGE`, exit 4, measured). Without `-timeout` the bound stays 600 s. The usage text becomes `usage: tla [-check] [-tlc <jar>] [-timeout <seconds>] <outDir>`.

**Self-model.** Judge: USE's `check` on the object diagram after `Plugin::build`.

- M1. Measured by `DriftTest` and `SelfModelUseTest`, broken variant not run. The object diagram holds 10 `VerdictOutcome` objects with the table above, and the invariant `OneStatusPerOutcome` holds: each status is 0 or in 2 to 125, and names and statuses are unique. Broken variant: two outcomes with status 4 fail it.
- M2. The `Run` step `refuse()` sets `exitCode` to 4, and `RefusedLeavesNoSpec` requires 4.
- M3. `SpecWriter` declares `writeVerdict(RunVerdict, Path) : Outcome<Path>` and `deleteVerdict(Path) : Outcome<List<Path>>`, both static. `DriftTest` passes on the committed generated files.

Gate line: U15 adds no row to `coverage.tsv`, so `claims live=72 pending=4 failed=0 surviving-mutants=0` stays (plan: "the gate line stays at live 72").

## 3. Where the change goes

USE (`playbooks/use-change.md`, Full USE weight):

- `use-core/src/main/java/org/tzi/use/util/Log.java`: a new public `error(String, int)` that prints like `error(String)`, does not set the "error reported" flag, and records the largest status. A new public `quietExitStatus(boolean finalCheckPassed)` and a package-private pure `quietExitStatus(boolean, int, boolean)` that holds the rule. `error(String)` and `isErrorReported()` do not change.
- `use-gui/src/main/java/org/tzi/use/main/shell/Shell.java`: `cmdExit` takes its `-q` code from `Log.quietExitStatus(lastCheckResult())` (the head's block at lines 700 to 712). In `processLine`, the `q`/`quit`/`exit` branch (line 368) runs the final check first under `-q`, with its output sent to a null writer, when a system is loaded. The root cause of #232 is that `fLastCheckResult` starts `false` (line 102), and the final `check` runs only at the end of the script (lines 196 to 219), so an explicit `exit` reads a check that never ran.

Plugin, against `shape.md`:

- Self-model `plugins/TlaPlugin/model/tla-plugin.use`: class `VerdictOutcome` (`name`, `status`, `@tla(objects="10")`), its 10 objects in `Plugin::build`, invariant `OneStatusPerOutcome`, the two `SpecWriter` methods (`Method` objects becomes 13), `refuse()` sets 4, and the new usage text. `model/generate.cmd` gains a 7th query, the outcome table. `SelfModelGenerator` reads 7 answers and writes `api/VerdictOutcome.java` (constants in status order, each with `json()` and `status()`); `DriftTest` adds the file. Regenerated: `RefusalCode.java` (usage text), `port-signatures.tsv`, `entries.tsv`, `useplugin.xml`.
- `api`: new record `RunVerdict(Optional<String> model, VerdictOutcome outcome, Optional<NoError> counts, List<String> actions, List<String> violated, Optional<Integer> steps, Optional<String> message, List<Refusal> refusals)`. `GeneratedSpec` gains a 4th component `List<String> actions`. `PropertyViolated` holds `List<String> names` (non-empty) in place of `String name`.
- `core/Emitter`: records each action name where it adds a disjunct to `Next` (create, call, process, call records, `Terminating`) and passes the list to `GeneratedSpec`.
- `store/SpecWriter`: `deleteVerdict` and `writeVerdict` (temporary file, then an atomic move; an I/O failure is `OUTPUT_UNWRITABLE`). The file's first line is no generated header, so `clear` never deletes it.
- `shell/Reporter`: each refusal through `Log.error(line, 4)`, or 5 for `TLC_TIMEOUT`; each TLC verdict through `Log.error(line, outcome.status())`; `INTERNAL_ERROR` stays `Log.error(line)`. `Reporter.actions` and its `Next ==` regex are deleted (#268 item 6). The `PROPERTY_VIOLATED` line joins `names()` with `, `.
- `shell/TlaCommand`: after the arguments parse, it deletes the stale verdict file, runs, records the outcome and its facts, and writes the verdict file unless a refusal is `OUTPUT_UNWRITABLE`. A failed `clear` counts as a refusal of the run. `-timeout <seconds>` (an integer of at least 1) feeds `TlcRunOptions`.
- `tlc/TlcRunner`: TLC's output is read on a daemon thread; `waitFor(timeout)`; on expiry it destroys the process's descendants and the process, waits for it, and refuses `TLC_TIMEOUT`. The bound is the option itself, not the option plus 5. The plural property line splits on `, `, ` and ` and `, and ` into a list.
- `shape.md`, as text: line 7 and the Reporter contract (line 470) say status 2 today; they become the outcome table. The `SpecWriter` block (line 68) and the port table (line 88) gain the two methods. Line 20 gains the verdict file. Line 491 gains `-timeout`.

## 4. Smallest change

The tried diff is `fix-15.diff` (40 files, +442 −98), split into `fix-15-use.diff` (`use-core` and `use-gui`, 104 lines) and `fix-15-plugin.diff`. It applies to `5cd63c97` with `git apply`. Measured on it, with `--config=ci`:

| Target | Result |
| --- | --- |
| `//use-gui:it_ShellIT` | PASSED (every `testfiles/shell` pair and all 29 exit cases) |
| `//use-core:unit` (53 test targets) | PASSED |
| `//plugins/TlaPlugin:unit` (`DriftTest`) | PASSED |
| `//plugins/TlaPlugin:gate_test` | PASSED |
| `it_ModelConformanceTest`, `it_ArchitectureTest`, `it_ArchRulesTableTest`, `it_ComponentTableTest`, `it_RefusalContractTest`, `it_CoverageTest`, `it_TlaCommandIoFailureTest`, `it_TlcRunnerTest`, `it_TlcRunnerStepsTest`, `it_SpecWriterTest`, `it_SpecWriterIoFailureTest`, `it_TemporalVerdictTest`, `it_LivenessClaimsTest` | PASSED |
| `it_TlaCommandTest`, `it_StepsShellTest`, `it_LivenessShellTest`, `it_CallRecordClaimsTest`, `it_ProcessClaimsTest`, `it_RefinesClaimsTest`, `it_SelfModelUseTest`, `it_SelfModelGeneratorTest` | FAIL, each only on an expectation that U15 changes on purpose. `tests-to-update.txt` lists every failing test method with its message |

The expectations that change, by kind:

- A `-q` exit of 2 becomes the outcome's status: 4 for each refusal (`C6`, `C7` of `CallRecordClaimsTest`, `C7` to `C9`, `C12` of `ProcessClaimsTest`, `C10` of `LivenessShellTest`, `P20` of `TlaCommandTest`), 11, 12, 13 or 14 for a TLC verdict (for example `T4` of `StepsShellTest` becomes 14, `C2` of `RefinesClaimsTest` becomes 13).
- `LivenessShellTest.C1` expects 1 for a passing run whose script ends with `exit`. That 1 is #232; it becomes 0.
- A listing of `out/` gains `tla-verdict.json` (`TlaCommandTest` U14_S1 to S5, `SelfModelUseTest.thePluginRefusesItsOwnModel...`).
- `SelfModelUseTest`: the refused `Run` exits 4, not 2.
- `SelfModelGeneratorTest`: eight generated files, not seven; its help-text edit and its signature-row edit key on text that U15 changes; `selfmodel/expected-*.tsv` fixtures gain the new rows.
- Callers of `new GeneratedSpec(...)` in the harness (`*Changes.java`, `StepRun`, `CollectionClaims`, `support/Specs`) pass `spec.actions()`, or `List.of()` for a hand-made spec. Callers of `PropertyViolated.name()` read `names()`. These moves are in the tried diff.

Not run on the tried diff: `it_ClaimHarnessTest` (267 s; the plan keeps it out of per-commit checks), the other claim tests, the skills.

Commit order the role split allows (no commit changes both `src/main` and `src/test`):

1. USE test: `ShellIT` cases U1, U2, U3, U4, U5, and a new `use-core` test class `LogTest` in `org.tzi.use.util` for U7 and U8 (copy the style of `ReportTest`; add the class to the build with `bazel run //tools/buildgen`). On the parent, U1 exits 1 where 0 is expected, and `LogTest` does not compile, because `Log.error(String, int)` does not exist.
2. USE code: `Log` and `Shell` as section 3 says.
3. Self-model, generator and generated files (`src/test` holds the generator: a test-side commit for the generator and fixtures, then a main-side commit for the model and generated files).
4. `GeneratedSpec.actions` and `PropertyViolated.names`: a main commit that keeps the 3-argument `GeneratedSpec` constructor delegating with an empty list, a test commit that moves the callers, then a main commit that deletes the 3-argument constructor and `Reporter.actions`.
5. to 8. The verdict file, the statuses and the timeout, as the plan's commits 5 to 8, with claims P1 to P13 and T1 to T3 and the test updates above.

## 5. Later close step

What each must show, one line each.

- Commit 1, `corpus.py` columns `verdict`, `verdict_exit`, `readable`: at the parent, 44 rows `refused` with `exit_q` 2 and `readable` no, and `ruff check` passes on the file.
- Skills commit: a new formal skill for n-5 passes over every script of at most three events and fails on the `Log` that keeps the last status; a `verify-use` journey shows U1 and U5; `verify-tla-plugin-pipeline` judges P1 to P7 and T1 and fails on the pass-only writer and on the head's runner; the `verify-tla-plugin` journeys and `pipeline_check.py` expect 4 for a refusal; `verify-tla-plugin-model` expects `exitCode` 4 in its `steps` case and its mutant `step-wrong-exit` still fails; `ci/verification-sync.sh` covers the new files.
- Corpus rerun: 44 of 44 rows `readable` yes, 44 rows `exit_q` 4 with `verdict` `refused`, 0 rows whose `codes` change, and every other column the same as at the parent.

## 6. Found, not fixed

- #254, the unused limit codes: removing `POWERSET_LIMIT` and `FUNCTIONS_LIMIT` breaks the claim harness. `coverage.tsv` rows a-13 and a-20 (live, U12) name them as `Refused(POWERSET_LIMIT, -)` and `Refused(FUNCTIONS_LIMIT, -)`, and `ClaimParser` reads them with `RefusalCode.valueOf` (line 92), which throws on a removed code. The plan's "no code outside the self-model and `RefusalCode` names them" is false. U15 keeps both codes; the fix changes two live claims and belongs to a unit that reruns `it_ClaimHarnessTest`.
- `prop3.use` reports `steps` 0 for each `eventually` violation (also at the head). The counterexample is the initial state with stuttering, so 0 is consistent, but no probe judges it.
- `ASSUMPTION_FALSE` (status 10) has no shell probe: USE checks `assume` before `tla` runs. A `TlcRunner.parse` fixture is the only judge.
- Under `-q`, the transcript holds none of the plugin's `Error: tla: ...` lines, at the head and on the tried diff (measured). The console of a `-q` run names no outcome, so the verdict file and the status are its only readers.
