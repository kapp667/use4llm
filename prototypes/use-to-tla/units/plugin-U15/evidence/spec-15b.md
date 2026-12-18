# Spec 15b: the verdict file of a run without `-check` (#270)

Goal: the TLA+ plugin is never wrong in silence. Every `tla` run that names an output folder writes `tla-verdict.json`, and its `outcome` and `exit_status` name what happened. Today `tla out` without `-check` writes the spec, exits 0, and its verdict file says `internal_error` with status 2.

Files named below sit in `spec-15b-files/` next to this spec. The models are those of `spec-15-files/`. `$USE_HOME` is `bazel-bin/use-assembly/use_home` and `$TLC_JAR` is the pinned `tla2tools.jar`. Every run is `java -jar $USE_HOME/lib/use-gui.jar -H=$USE_HOME -nogui -nr -q <model> s.cmd`, unless a claim says "without `-q`". `measure.sh <USE home> <label>` runs every case below with and without `-q`.

## 1. Behavior today

Measured at the head of `claude/u15-1797534573` (`b86c3e05`; its code equals `92c08841`), on the Bazel-built home. Transcript: `measure-head.txt`.

| Model | `s.cmd` | `-q` exit | `out/` | `tla-verdict.json` |
| --- | --- | --- | --- | --- |
| `fire.use` | `tla out` | 0 | `Fire.cfg`, `Fire.tla` | `{"schema":1,"model":"Fire","outcome":"internal_error","exit_status":2}` |
| `fire.use` | `tla out`, `exit` | 0 | same | same |
| `inv.use` | `tla out` | 0 | `Inv.cfg`, `Inv.tla` | `{"schema":1,"model":"Inv","outcome":"internal_error","exit_status":2}` |
| `fire.use` | `tla -check -tlc $TLC_JAR out` | 0 | spec files | `{"schema":1,"model":"Fire","outcome":"pass","exit_status":0,"distinct_states":5,"initial_states":1,"actions":["Counter_new","Counter_tick"]}` |
| `refused.use` | `tla out` | 4 | none but the verdict file | `outcome` `refused`, `exit_status` 4, `refusals` `REAL_TYPE` at `A::r` and `UNKNOWN_OPERATION` at `A::bump` |
| `fire.use`, `out/Fire.tla` written by hand | `tla out` | 4 | the hand-written `Fire.tla` | `outcome` `refused`, `exit_status` 4, one `OUTPUT_NOT_GENERATED` refusal at `out/Fire.tla` |

Without `-q`, every run exits 0 and writes the same verdict file. The console of a `tla out` run that generates holds no `tla:` line.

`verify-tla-plugin-pipeline` does not judge the file of a generating run: `verdict_findings` returns early for `first == "lowered" and want_exit == 0`.

## 2. Behavior required

### Decision

Add the outcome `generated`, status 0, to the self-model's outcome table. Do not drop the verdict file. Shape's pipeline line "every run that names an output folder" writes a verdict file, and a refused `tla out` run already writes one (measured above). Dropping the file for a generating run would leave a CI job unable to tell "generated" from "the plugin never ran" by the folder alone.

Status 0 is shared with `pass`. The status cannot differ: `Reporter` logs nothing for a generating run, and USE's `-q` rule then gives 0. A shared 0 hides nothing, because only a run with `-check` gives `pass` and only a run without it gives `generated`. The invariant `OneStatusPerOutcome` keeps names unique and keeps statuses unique except for 0.

### Claims

Judge for every claim: the outcome table of shape "Outcomes and the verdict file" with the new row, applied by hand to the case, and USE's `-q` status rule. Each claim was measured on the tried diff of section 4 (`measure-fix.txt`), unless it names a test target.

- G1. `fire.use`, `tla out`. Exit 0. `out/` holds `Fire.cfg`, `Fire.tla` and `tla-verdict.json`. The file is exactly `{"schema":1,"model":"Fire","outcome":"generated","exit_status":0}` and a newline: no `refusals`, no counts, no `actions`. Broken variant: the head (gives `internal_error`, 2).
- G2. `fire.use`, `tla out` then `exit`. Same as G1.
- G3. `inv.use`, `tla out`. Exit 0, `{"schema":1,"model":"Inv","outcome":"generated","exit_status":0}`. TLC does not run, so the invariant that fails after three steps is not reported. Broken variant: a fix that sets `pass` for a run without `-check` gives `pass` here, a claim that no check made.
- G4. G1 and G3 without `-q`. Exit 0, the same files.
- K1. Keep. `fire.use`, `tla -check -tlc $TLC_JAR out`. Exit 0, the `pass` file of section 1, byte for byte. Broken variant: a fix that sets `generated` after `checkWith` instead of before it gives `generated` here.
- K2. Keep. `refused.use`, `tla out`. Exit 4, no spec file, the `refused` file of section 1 with both refusals.
- K3. Keep. `fire.use` with a hand-written `out/Fire.tla`, `tla out`. Exit 4, the hand-written file unchanged, `refused` with one `OUTPUT_NOT_GENERATED` refusal.
- K4. Keep. Every other outcome of spec-15 keeps its file and status: `it_VerdictFileTest`, `it_TlaCommandTest` and the pipeline check's 7 outcome cases and timeout case pass on the tried diff.
- M1. Self-model. After init, `VerdictOutcome.allInstances()->size()` is 11. Sorted by name, then by status, the table reads `generated=0;pass=0;internal_error=2;partial_pass=3;refused=4;timeout=5;assumption_false=10;deadlock=11;invariant_violated=12;property_violated=13;evaluation_error=14;`. `check` passes. Target: `it_SelfModelUseTest`.
- M2. Self-model. A second outcome with status 4 still fails `OneStatusPerOutcome` (`it_SelfModelGeneratorTest`, `twoOutcomesWithTheSameStatusAreRefusedByTheInvariantOfTheModel`, unchanged). The mutant `outcome-duplicate-status` of `verify-tla-plugin-model` still fails it (replay passed).
- M3. Generated enum. `VerdictOutcome` lists `GENERATED("generated", 0)` first, then `PASS("pass", 0)`, then the other nine in status order. `unit_DriftTest` passes on the regenerated file.
- P1. Pipeline judge. For each case of `pipeline_check.py` with a loaded model, constants set, a writable folder and no hand-written file (2 cases, `existing=absent` and `existing=generated`), the verdict file equals `{"schema": 1, "model": "ConstProbe", "outcome": "generated", "exit_status": 0}` as a dict. `OUTCOME_STATUS` gains `"generated": 0`. On the head the patched check fails with exactly these 2 findings (`pipeline-head.txt`). On the tried diff it passes all 24 cases, 24 scope cases, 7 outcome cases and the timeout case (`pipeline-fix.txt`).

Gate line: no row is added to `coverage.tsv`, so `claims live=72 pending=4 failed=0 surviving-mutants=0` stays.

## 3. Where the change goes

Root cause, read: `TlaCommand` keeps the run's outcome in a field that starts at `INTERNAL_ERROR` (`TlaCommand.java` line 44, and `reset()` line 86). `run()` sets an outcome only through `refuse` or `checkWith`. After `SpecWriter.write` succeeds (line 113), a run without `-check` skips `checkWith` (line 114), so the default `INTERNAL_ERROR` reaches `writeVerdict`. The table had no row for this success, so no correct value existed to set.

Components: Shell (`TlaCommand`), Port types (`VerdictOutcome`, generated), the self-model (`tla-plugin.use`, `generate.cmd`), and shape's outcome table. No port signature changes.

## 4. Smallest change

Tried at `b86c3e05`. Diff: `fix-15b.diff`, split into `fix-15b-main.diff` (outside `src/test`) and `fix-15b-test.diff`.

1. `tla-plugin.use`: add `o := new VerdictOutcome; o.name := 'generated'; o.status := 0;`. Change `@tla(objects="10")` to `"11"`. In `OneStatusPerOutcome`, replace `o.status <> self.status` with `(self.status = 0 or o.status <> self.status)`. The class comment says "an outcome of tla" and names the two 0 rows.
2. `generate.cmd`: the outcome query sorts by name, then by status (`->sortedBy(o | o.name)->sortedBy(o | o.status)`), so the two 0 rows have a fixed order.
3. `VerdictOutcome.java`: regenerated, with `GENERATED("generated", 0)` before `PASS`.
4. `TlaCommand.run`: set `outcome = VerdictOutcome.GENERATED;` right after `SpecWriter.write` succeeds and before `if (args.check())`. `checkWith`, `refuse` and the `PluginError` catch overwrite it as before.
5. `shape.md`: a `generated` row after `pass`, and the sentence on shared statuses names the 0 exception.
6. `pipeline_check.py`: the judge of claim P1.

Tests that change (`fix-15b-test.diff`):
- `SelfModelGeneratorTest.theGeneratedVerdictOutcomeHoldsTheTenOutcomesOfTheSpecInStatusOrder` becomes `theGeneratedVerdictOutcomeHoldsTheElevenOutcomesOfTheSpecInStatusOrder`, with `GENERATED generated 0` first in the expected list.
- `SelfModelUseTest.afterInitTheModelHoldsTheTenOutcomesOfTheVerdictFileAndTheMethodsOfSpecWriter` becomes `...Eleven...`. It expects `-> 11 : Integer`, sorts by name then status, and expects `generated=0;pass=0;` at the head of the table string.

The test writer adds the new behavior tests of G1, G3 and K1 to `it_VerdictFileTest` or `it_TlaCommandTest`; the tried diff adds none.

Run on the tried diff, `--config=ci`, measured: `//plugins/TlaPlugin:unit`, `:gate_test`, `:it_VerdictFileTest`, `:it_TlaCommandTest`, `:it_SelfModelGeneratorTest`, `:it_SelfModelUseTest` and `:it_ModelConformanceTest` exit 0 (7 of 7 pass). The skill replays `//plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin`, `..._verify-tla-plugin-model` and `..._verify-tla-plugin-pipeline` exit 0. Before the test edits, `it_SelfModelGeneratorTest` and `it_SelfModelUseTest` failed on the counts only, and `unit_DriftTest` passed.

## 5. Found, not fixed

- `verify-tla-plugin-model/SKILL.md` says the U15 class `VerdictOutcome` has 10 objects. Its upkeep at the next sync moves it to 11.
