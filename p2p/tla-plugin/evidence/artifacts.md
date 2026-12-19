# Artifacts of the USE to TLA+ prototype

This table is step 2 of `.claude/skills/prototype-to-production/playbook.md`. It puts each artifact of the prototype work in one bin: stays, throwaway or knowledge. Step 3 takes the knowledge rows. Step 7 re-verifies the stays rows.

Repos: `plugins` is kapp667/use4llm-plugins at `TLA+`. `fork` is kapp667/use4llm at `TLA+`, head `a7888fc`. Paths under `prototypes/use-to-tla/` are written from that folder. "Log row N" is line N of `tla-protocol-log.tsv`.

A change to USE is in stays only when its row names the role-split commits, a passing run of its hidden checks on the implementation, its verification skills and the review. Fork CI at `a7888fc` passed the jobs `build`, `skill-checks` and `shared` in run 48130348402. That run covers every stays row of the fork. The review of each change is the lead's diff read and hidden-check run, plus the CI of its fork PR where one exists.

| Artifact | Repo | Bin | Evidence |
| --- | --- | --- | --- |
| D1, the SOIL statement `label L: stmt`, with `LabelledStatementTest`, ShellIT t163 to t169, `verify-label-transparency` | fork | stays | Tests 3ed049d, code 9769a41, skills 9f9dc8a and 8066f5d, use4llm#25. Hidden checks 9 of 9 (log row for D1 implementer, `TLA-PROTOCOL.md` box D1). `verify-label-transparency` passes 30 seeds and fails on two broken variants |
| U3a, the SOIL statement `assert`, with `AssertStatementTest`, ShellIT t170 to t174, `verify-assert-transparency` | fork | stays | Tests 8f1e911, code 8bff234, merge 1933996, skills 0f52f96. Hidden checks 5 of 5 (log, U3a close row). 100 seeds, 577 failing calls, two broken variants fail |
| U1, `Set(T)->powerset()`, with `ExpPowersetTest`, `verify-powerset` | fork | stays | Tests fb86123, code 426ab78, merge a8b1021, skills a5f3ab0. Hidden checks 6 of 6 (log, U1 close row). 128 sets, 2187 subsets, a variant without the empty set fails |
| U2, model constants and `assume`, with `ModelConstantsTest`, `verify-constants` | fork | stays | Tests 1bb0839, code 1c6ce41, merge ff6687d, skills bcca207 (merge 6930c3f). 8 hidden checks pass after the lead widened check h2 (log, U2 close row). 128 cases, two broken variants fail |
| U3b, the SOIL statement `goto L`, with `GotoStatementTest`, `verify-goto` | fork | stays | Tests dfd0853, code d88ff90, skills d65160a, merge d1a667a. Hidden checks 5 of 5 (log row 78). 7352 cases, two broken variants fail |
| Await slice, `await cond` at the top level and the shell command `resume N`, with `AwaitStatementTest`, `verify-await` | fork | stays | Tests 3d5ce3e, code 9a393d2, skills ad8aa70, merge d9df17f. Hidden checks 4 of 4 (merge message). `verify-await` covers 3279 schedules (log row 83) |
| U8, `await` at any depth of one operation body | fork | stays | Tests 05ce668, code 566da9c, skills 076370b, merge 03dbaef. Hidden checks 6 of 6, ShellIT 227 of 227 (merge message) |
| U4a, the SOIL statements `either` and `with`, with `EitherWithTest`, ShellIT t237 to t241 | fork | stays | PR use4llm#44: tests 47f621b, bb4c289, baf168b, code c994c39 and 0a8965c, skills b269e5b. Hidden checks 8 of 8 (PR body). It runs on the process steps of U9a, a stays row |
| U7 and U7b, `p.oclIsEnabled()` | fork | stays | PR use4llm#46: tests e5201c3 and 7d6df14, code 6a05336, skills 9abb44f, hidden checks 6 of 6 (PR body). PR use4llm#50: tests a625139, code b636868, skills ba2390c, hidden checks pass (log row 132). It reads the process steps of U9a |
| U5, `Map(K, V)` with its literal, `get`, `keys` and `put`, `verify-map` | fork | stays | PR use4llm#51: tests b1f8db3, code 7cb54cc, skills 005c54d. Hidden checks pass, 265 fork tests pass (log row 139). `verify-map` covers 80 maps and 2400 queries, a `put` that drops keys fails |
| U6, `s->functions(t)` | fork | stays | PR use4llm#52: tests d1c657b, code 570e41c, skills 84dfc1b. Hidden checks 8 of 8 (log row 144) |
| `verify-use`, the journey skill that drives the real USE shell | fork | stays | Added in 9f9dc8a for D1, extended by the skills commit of each unit above. `skill-checks` passes in run 48130348402 |
| `verify-process`, schedules of process steps compared with TLC's states | fork | stays | Added in 8f8b6b1 for U9a, extended by U4a, U7, U7b and U9c. It is the verification skill of the stays rows U4a and U7. Its U9a to U9c journeys check stays code |
| U9a, `process` operations and the shell command `step p`, with `ProcessOperationTest` | fork | stays | Role split holds: tests 8005e3d, code 9e5f065, skills 8f8b6b1, merge 78aaef1. No passing run of `units/u9a-process/hidden/run.sh` is on file. `base-run.txt` holds only the failing base run. Log row 90 cites the suites and skill checks only. Hidden checks rerun at fork a7888fc in step 2: 6 of 6, ALL PASS (u9-hidden-rerun.md) |
| U9b, PlusCal procedures called from a process step, with `ProcedureOperationTest` | fork | stays | Tests faec869, code 9ba7da7, skills 30ed9d0, merge f8e9f7c. No passing hidden-check run on file (log row 101 cites suites and skill checks). Hidden checks rerun at fork a7888fc in step 2: 6 of 6, ALL PASS (u9-hidden-rerun.md) |
| U9c, `refines atomic` and `map C::a = e`, with `RefinementTest`, ShellIT t231 to t236 | fork | stays | PR use4llm#42: tests 804114e, code 1b0926f, skills 5220e38. The PR body cites suites and skill checks, no hidden-check run. Hidden checks rerun at fork a7888fc in step 2: 5 of 5, ALL PASS (u9-hidden-rerun.md) |
| `ci/check-role-split.sh`, `ci/skill-checks.sh`, `ci/verification-sync.sh` | fork | knowledge | Gates of step 7 for a change to USE: tests and code in separate commits, every verification skill passes, every formal skill in sync |
| `ci/tla-base-check.sh`, `githooks/pre-push`, `.claude/hooks/tla-pr-target.py`, `.claude/hooks/ask-only-allowed.py`, fork `.claude/settings.json` and `.gitignore` edits | both | throwaway | Guards of the `TLA+` branches. They lift when the owner merges the work |
| Fork edits to `ci/hygiene.sh`, `ci/shared-files.txt`, `.github/workflows/maven.yml` | fork | throwaway | CI wiring for `TLA+`. Built outside step 7. The fix of plugins#189 crosses as an open-issue row |
| `TLA-PROTOCOL.md`, `tla-protocol-log.tsv` | plugins | knowledge | The plan, the ticked steps and every decision with its class |
| `RESUME.md`, `README.md` | plugins | knowledge | Setup, unit list and measured cost per unit |
| `TLA-HYPOTHESIS.md`, `REPORT.md` | plugins | knowledge | Conclusions of 2026-11-26 and 2026-11-28, each claim labelled |
| `PLAN.md` | plugins | throwaway | Plan from the proof of concept to operations, superseded by `analysis/roadmap.md` |
| `analysis/*.md`, `analysis/notation-arena/` | plugins | knowledge | Gaps, sources, synthesis, notation choice, phase write-ups, roadmap, recommendations |
| `analysis/coverage.tsv` | plugins | knowledge | The 14-notion table. Stale since phase 2, row 7 still says "No await statement" |
| `analysis/coverage.py`, `analysis/tla-inventory/coverage.py`, `probe.sh`, `probe_check.py` | plugins | throwaway | Scripts that run the translator or score its output. `tla-inventory/coverage.py` exits 1 (plugins#206, #211, #222) |
| `analysis/tla-inventory/tla-inventory.tsv`, `extract.tsv`, `extract.py` | plugins | knowledge | 91 constructs read from `tla2tools.jar`, 81 in scope, each with its judge. `extract.py` reads the jar only and runs no translator code |
| `analysis/tla-inventory/probes/*.use` | plugins | knowledge | One USE model per construct, the inputs of the step 3 checks |
| `analysis/phase-*/*.settings`, `ops-probe/settings/`, `ops-probe/civstat-generated.tsv` | plugins | throwaway | Translator settings files and generated output |
| `ops-probe/README.md` | plugins | knowledge | The encoding table: object pool, `Undef`, actions, frame, `pre` as a conjunct |
| `translator/plugin/` | plugins | throwaway | The translator code (`Ops`, `Split`, `Translator` and the commands) |
| `translator/scripts/`, `run.sh`, `all.sh`, `build.sh`, `results/`, `action-probes/`, `probes/` | plugins | throwaway | Corpus runner, mutants, replays and their generated TSV results |
| `ci/tla-ci.sh`, `ci/save-unit.py`, `ci/readme-units.py`, `ci/tla-refs.sh`, `ci/decision-rates.py`, `ci/forklock`, `.github/workflows/tla.yml` | plugins | throwaway | Scripts and CI that run or record the prototype |
| `ci/tests-on-tried-diff.sh` | plugins | knowledge | Gate between the test writer and the implementer. Typed expected lines failed twice without it (log row 133) |
| Pinned tools: `tla2tools.jar` release `tla2tools-2.0-2026-11-28` with its sha256, USE 7.5.0 | plugins | knowledge | Pins in `.github/workflows/tla.yml`. A rolling upstream v1.8.0 is the trap the pin avoids |
| `units/*/briefs/` for the spec, tests, implementation and skills of a change to USE, and `units/review-1/` | plugins | knowledge | The briefs that built the stays rows, and the fixes of plugins#195 to #197 |
| `units/*/briefs/brief-translator-*.md`, translator `brief-fix-*.md`, `units/phase1/`, `.claude/skills/use-mode/briefs/brief-tla-translator.md` | plugins | throwaway | Briefs of the translator agent. They name translator code |
| `units/*/evidence/` specs, `triage.md`, `claims/`, `fix-plan.md`, measured outputs, `units/label/evidence/` | plugins | knowledge | Decisions, refusal boundaries and claims of each unit |
| `units/*/evidence/fix-1.diff`, `patch*.py` | plugins | throwaway | Tried diffs and patch scripts |
| `units/*/evidence/review-round-1.md`, `scope-round-1.md` | plugins | knowledge | Findings of the blind checks, the source of the defect classes |
| `units/*/hidden/` | plugins | knowledge | Hidden checks of each change to USE, kept from the production test writer |
| `.claude/skills/tla-reference/` | plugins | knowledge | Checked TLA+, PlusCal and TLC rules. `check.sh` runs each example on the pinned jar |
| `.claude/agents/tla-reviewer.md` | plugins | knowledge | The blind check and its defect classes. Its prototype-level setting does not cross |
| `.claude/skills/use-mode/SKILL.md` and its `*-use` briefs | plugins | knowledge | The three-role method that step 7 uses for a change to USE |
| Open issues: plugins#190, #191, #198, #199, #204, #206 to #208, #211 to #214, #216, #217, #220, #222, #223, fork#27 to #29, #35 to #41 and #43 | both | knowledge | Listed in `p2p/tla-plugin/evidence/verdict.md` and in the unit close rows of the log |
| `p2p/tla-plugin/evidence/verdict.md` | plugins | knowledge | Step 1 verdict, partial |
| judges | plugins | knowledge when `independent`, throwaway when `restates the code`, per judge in judges-a.tsv and judges-b.tsv | Hand-written `.tla` and PlusCal judges, goldens and comparison scripts, including `analysis/phase-*/`, `ops-probe/` and `units/*/evidence/probes/` |

## Rows per bin

| Bin | Rows |
| --- | --- |
| stays | 16 |
| throwaway | 10 |
| knowledge | 20 |
| judges | 1 |
