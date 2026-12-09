# Verdict of the USE to TLA+ prototype

This file closes the prototype under step 1 of `.claude/skills/prototype-to-production/playbook.md`. It states the hypothesis, the verdict, and the runs that back each number. The owner decides from it what goes to production.

## Hypothesis

`prototypes/use-to-tla/TLA-PROTOCOL.md`, section "Toward a USE that contains TLA+'s modeling subset", states the widened goal:

> The owner widened the goal: a USE language that contains TLA+'s modeling subset, so a spec at the full modeling power of TLA+ and PlusCal compiles from a USE model.

The section "Goal" of the same file sets the judge:

> Fidelity is then judged against the transformed USE, whose semantics we define on purpose. It is also judged against a reference that does not depend on USE: the same probe written by hand in TLA+ or PlusCal.

The hypothesis is that the generated spec means what the transformed USE does, for every in-scope construct of the inventory in `prototypes/use-to-tla/analysis/tla-inventory/tla-inventory.tsv`.

## Verdict

**partial.** On every probe the prototype measured, USE, the generated spec and a hand-written TLA+ or PlusCal judge agree, and a broken translator fails the comparison. The verdict is not `proved` for two reasons. First, one in-scope construct of the inventory, `ENABLED`, is not complete. Second, the known limits listed in "What stays unproven" still stand.

## Rerunnable claims

CI on `TLA+` runs `prototypes/use-to-tla/ci/tla-ci.sh`. The `tla` job passed at the head of `origin/TLA+`, commit `0412c090cbe8cf429c8d13e2ff918967bb60ec80`, on 2026-12-08 (job 147804964316 of run 48158681633). Check it with this command:

```
gh api repos/kapp667/use4llm-plugins/commits/0412c090cbe8cf429c8d13e2ff918967bb60ec80/check-runs
```

The USE fork's `TLA+` CI is green at commit `a7888fcda9571ba1990fc2391d1175a078fbf134` in run 48130348402. The `build`, `skill-checks` and `shared` jobs succeeded, and the `publish-latest-develop` job was skipped. Check it with `gh api repos/kapp667/use4llm/commits/a7888fc/check-runs`. The hidden checks of U9a, U9b and U9c pass on that commit, as `u9-hidden-rerun.md` records.

Every script path below is under `prototypes/use-to-tla/analysis/`. Each script exits 0 only when its comparison holds and its mutant fails. In the table, "judge" means the hand-written TLA+ or PlusCal spec of that unit.

| Claim | Number | Rerun |
| --- | --- | --- |
| Each inventory probe translates with 0 refusals and TLC parses the generated spec, as the inventory rows say | All probe rows match their `tla_today` cell | `tla-inventory/probe.sh` then `tla-inventory/probe_check.py`, CI steps `probe` and `probe_check` |
| S1 sequence operators agree with USE and the judge | A mutant with an off-by-one `SubSeq` bound fails | `phase-s/run-s1.sh`, CI step `s1` |
| S2 tuples as records agree with USE and the judge | A mutant that swaps the field names fails | `phase-s/run-s2.sh`, CI step `s2` |
| S3 `flatten`, Integer power and Bag literals agree with USE and the judge | Two mutants fail | `phase-s/run-s3.sh`, CI step `s3` |
| S4 an unlabelled call inlined as a PlusCal macro agrees with USE and the judge | Same number of (n, m, k) states; a mutant that swaps the arguments fails | `phase-s/run-s4.sh`, CI step `s4` |
| S5 `VIEW`, `ACTION_CONSTRAINT`, `CHECK_DEADLOCK` and `<<A>>_v` give the judge's TLC verdict | Same verdict and same state count per key; two mutants fail | `phase-s/run-s5.sh`, CI step `s5` |
| S6 a real-time bound as a clock attribute matches a hand-written clock spec | Same TLC verdict | `phase-s/run-s6.sh`, CI step `s6` |
| U3a `assert` stops the same call in USE, the generated spec and the judge | A translator that drops the assert misses the stop | `phase-s/run-u3a.sh`, CI step `u3a` |
| U1 `powerset` as `SUBSET` agrees with USE and the judge | TLC stops with `Assert` above 16 elements; a mutant that drops the empty set fails | `phase-s/run-u1.sh`, CI step `u1` |
| U2 constants and `assume` give USE's verdict for the same values | A translator that drops `ASSUME` fails | `phase-s/run-u2.sh`, CI step `u2` |
| U3b `goto` reaches the same values of n in USE, the generated spec and the judge | A translator that drops the goto fails | `phase-s/run-u3b.sh`, CI step `u3b` |
| Issue 193 a jump back to the label that opens a body | Same 6 states of (n, k); the old behaviour reaches 2 states and fails | `phase-s/run-193.sh`, CI step `i193` |
| `await` at the top level of a body | 3281 schedules of 8 actions; same 12 states of (n, started, got); a mutant reaches n = -1 and fails | `phase-s/run-await.sh`, CI step `await` |
| U8 `await` at any depth of one body | Same 13 states for a looping consumer and same 6 states for an await in an if branch; two mutants fail | `phase-s/run-u8.sh`, CI step `u8` |
| U9a `process` and `fair process` translate from the native declaration | The script reports U9a OK on five toys | `phase-s/run-u9a.sh`, CI step `u9a` |
| U9b a labelled callee in a process step is a PlusCal procedure | Same 39 and 19 states | `phase-s/run-u9b.sh`, CI step `u9b` |
| U9c `refines atomic` gives `INSTANCE ... WITH` and `PROPERTY Refines` | TLC and USE give the judges' verdicts on the lock with and without the map, and on the race | `phase-s/run-u9c.sh`, CI step `u9c` |
| U4a `either` and `with` as a union of branches and a union over the range | Same 7 and 3 states | `phase-s/run-u4a.sh`, CI step `u4a` |
| U4b `any` as `CHOOSE` on one match, `Undef` on none, a TLC error on several | Same 8 states; an empty match is `Undef` on both sides | `phase-s/run-u4b.sh`, CI step `u4b` |
| U7 `p.oclIsEnabled()` in an invariant as `ENABLED` of p's step | Same values in the same 9 states of `Lock.tla`; 5 states of `LockFail.tla` | `phase-s/run-u7.sh`, CI step `u7` |
| U5 `Map(K, V)` as a TLA+ function | Same 12 values in 12 distinct states; `get` on a missing key is undefined and `Undef` | `phase-s/run-u5.sh`, CI step `u5` |
| U6 `s->functions(t)` as `[s -> t]` | The script exits 0 | `phase-s/run-u6.sh`, CI step `u6` |
| E3 the initial state written in the model | The script exits 0 | `phase-e/run-e3.sh`, CI step `e3` |
| G1 a locked transfer by two callers | Same 15 abstract states as the PlusCal judges (`analysis/coverage.tsv`, row 5) | `phase-g/run-g1.sh`, CI step `g1` |
| D2 to D4b the `Split` stage, quiescent invariants and the first `refines atomic` | Each script exits 0 | `phase-d/run-d2.sh`, `run-d3.sh`, `run-d4a.sh`, `run-d4b.sh`. Not in CI |
| E1 and E2 fairness, temporal properties, environment and bounds as annotations | Each script exits 0; E1 compares with `Counter.tla` | `phase-e/run-e1.sh`, `run-e2.sh`. Not in CI |

## Claimed, not rerunnable

These numbers come from the records. No `run-*.sh` script or CI job of this repository reruns them as stated.

- The inventory score, 80 of 81 in-scope constructs complete (`RESUME.md`). The command `python3 -I prototypes/use-to-tla/analysis/tla-inventory/coverage.py` exits 1 before it scores, because the two PlusCal process rows cite no file and line (issues 206, 211 and 222). With that check skipped, the script prints 80 of 81, and the one row missing is `ENABLED` (measured on 2026-12-08). CI does not run this script. CI runs `analysis/coverage.py`, the older table of 14 notions.
- The fork's verification skills: `verify-assert-transparency` (100 seeds, 577 calls that fail on an assert), `verify-powerset` (128 sets, 2187 subsets), `verify-constants` (128 cases), `verify-goto` (7352 cases), and the hidden checks of U3a, U1, U2 and U3b. They run through `ci/skill-checks.sh` in kapp667/use4llm. This file cites no green run of that repository.
- The USE 7.5 measurements in the protocol section "Measurements so far". They describe the old USE and do not bear on the verdict.

## What stays unproven

- `ENABLED`, row 60 of `analysis/tla-inventory/tla-inventory.tsv`, reads `use_today none` and `tla_today no-form`. U7 added `p.oclIsEnabled()` in an invariant only, and the translator refuses it anywhere else (`RESUME.md`, U7). The row was not updated after U7, so the score cannot tell whether the invariant form is meant to count.
- The fairness of the environment's own steps (`step new`) cannot be stated. Source: `TLA-PROTOCOL.md`, "Proof-of-concept verdict", known limits.
- The checks are bounded by TLC's finite pools and domains. Source: the same line.
- The first refinement check (D4b) covers bodies that write objects in one segment only. U9c covers process steps. No run shows a non-process call with two or more segments refining. Sources: the same line, and row 13 of `analysis/coverage.tsv`.
- A TLC run whose initial states are empty reports "No error has been found". Source: `TLA-PROTOCOL.md`, phase 2, "Found on the way and not fixed".
- Several forms are refused with a message, not translated: a `Map` comprehension and the empty map (U5), recursion and result types in procedures (U9b), an `await` inside a nested block (U8), and `any` with several matches, which stops TLC (U4b). Each refusal is deliberate. Each still narrows "full modeling power".
- `analysis/coverage.tsv`, the table of 14 notions that CI checks, predates phase 2. Its row 7 still says "No await statement". Its partial cells are not a measure of the current state.

## Open issues that touch the verdict

In kapp667/use4llm-plugins:

- 190: the `tla` command refuses model constants. `tlaops` translates them.
- 191: the probe `calls.use` fails to translate.
- 198: a label written before an `await` still makes a step boundary that USE runs through.
- 199: a `VIEW` next to `CHECK_DEADLOCK` may hide a deadlock.
- 204: the U9b judges miss nested calls, returns to a loop label and a goto after a call.
- 206, 211 and 222: `coverage.py` exits 1 on the PlusCal process rows.
- 207: a `refines` map written over several lines breaks the segment model.
- 208: `run-u9c.sh` has no map that reads the state through `self`.
- 212: no probe separates an await or a `with` range read after an assignment in the same step.
- 213: `run-u4a.sh` compares projected state counts.
- 214: `either` or `with` in a non-process operation of a process class is neither refused nor written.
- 216: USE's `any` and TLC's `CHOOSE` may pick different elements.
- 217: the U4b judge runs with the deadlock check off.

In kapp667/use4llm, the fork that the judges run:

- 27: USE exits 0 after a command file in which a statement failed.
- 28: `check` reports 0 failures when an invariant's evaluation throws.
- 29: init and derive expressions turn an evaluation exception into an undefined value.
