# Bazel migration: workflow

Goal: the whole build of kapp667/use4llm moves from Maven to Bazel in one wave, with no dual build.
Every part of the Bazel build that an algorithm can derive from the Maven model is generated, not
written by hand. The four conditions of the plan's "P13 result" section become checks.

This file is the workflow, a graph of phases. It is not the migration plan and does not cut PRs.
The plan follows on the owner's go, in phase W5. The inventory it rests on is `phase-a.md`. The
tool survey is `tools.md`. The classification of every plugin execution is
`executions-classified.tsv`.

## Frame

### Finish predicate

The migration is done when every point holds on one commit of `TLA+`, each checked by a script
whose output is kept:

1. No `pom.xml`, `mvnw` or `.mvn/` is tracked. No active script calls Maven. No build file
   (`.github/`, `ci/`, `use-assembly/`, POMs, Bazel files) names `kapp667/use4llm-plugins`.
2. The generator, run on the frozen build model, reproduces every generated Bazel file byte for
   byte. CI reruns it and fails on a diff.
3. Every Surefire and Failsafe test case of the Maven base runs under Bazel with the same verdict.
   Every gate fails on its cheapest planted fault.
4. The entry lists of the four jars and of the `use-bin` zip match the Maven base, except for a
   listed set of entries such as `META-INF/maven/*`.
5. An undeclared read fails, two cold builds give byte-identical jars and zip, and a no-op build
   runs 0 actions.
6. `verdict`, the nightly run and a release dry run are green.

The four conditions add four checks:

| Condition | Check | Planted fault |
| --- | --- | --- |
| CI keeps a disk or remote cache between runs | The second CI run on one commit reports cache hits for the steps check | The cache step removed |
| `java` and `python3` come from Bazel toolchains | A build passes with neither on `PATH` | `java` and `python3` restored on `PATH` and the toolchains removed |
| The steps chunks cover every body | A check fails when a body is in no chunk | One body dropped from the chunk list |
| The hermetic sandbox runs on Linux CI | An undeclared read fails in CI | The sandbox flags removed |

### Size

Measured on `7aaaca11` unless marked. `phase-a.md`, section 9, has the sources.

| Item | Count |
| --- | --- |
| Modules (`pom` / `jar`) | 12 (3 / 9) |
| Plugin executions under `-Pchecks,oracle`: generated / rule written once / dropped | 63 / 32 / 81 of 176 |
| Rules written once | about 11 (inferred) |
| External artifacts | 89 coordinates, 7 `system` jars, 7 JavaFX jars with an OS classifier, 9 artifacts at two versions |
| Main Java files / test classes | 1,228 / 231 |
| Workflows / jobs / Maven steps | 6 / 14 / 6 |
| Active scripts calling Maven / prototype scripts calling Maven | 15 / 35 |
| Verify skills to rewire | 16 of 17, and `verify-build` rewritten |

### Blockers

Ranked by how much each can change the workflow. `phase-a.md` has the evidence.

1. Upstream USE stays on Maven. Once the POMs are gone, the generator needs another input.
2. Bazel drops three checks in silence unless a rule keeps them: the JPMS module check,
   Error Prone 2.41.0 and Lombok under Turbine. W1b found a mechanism for each.
3. JUnit and junit run at two versions each.
4. CI checks are written against Maven's output layout.
5. The prototype left an `experimental_` sandbox flag and host `java` and `python3`.

Settled without a block:

- Targets are one library per Maven module, taken from the POM. W1a measured that package
  targets in use-core form 19 dependency cycles, so Gazelle adds nothing the POM does not give.
- The release builds on Linux, with the Linux JavaFX natives. The owner keeps no Windows task
  (log row `2026-12-11T16:40:00Z`). W1c measured that the published zip already comes from a
  Linux runner and that the Windows release job never passed (issue #152).
- The ModelValidator POM goes with every other POM. The owner's freeze
  covers the ModelValidator's code, and its code and its 7 `system` jars do not change. Log row
  `2026-12-11T16:05:01Z` has the reasons.

Constraint for the plan: the ruleset requires a green `verdict` on every PR to `TLA+`, and the
owner ruled out a dual build. W5 must say how the units reach `TLA+` under both rules.

### Procedure

use-mode governs, then the project playbook `prototype-to-production`, then pstack. A change to a
file from `develop`, which includes every `pom.xml`, `use-core` and `use-gui`, takes the three roles
of use-mode's `playbooks/use-change.md`. The P13 judges run once, at W7, and never in CI.

## Workflow graph

```mermaid
flowchart TD
	W0["W0 Inventory and tool survey (done)"]
	W1a["W1a Gazelle on Bazel 8 (done)"]
	W1b["W1b Checks Bazel drops (done)"]
	W1c["W1c Release platform (done)"]
	W2["W2 Generator and parity, TlaPlugin first (done)"]
	O["Owner decisions"]
	W3["W3 Handover as checks (done)"]
	W4["W4 Production shape"]
	W5["W5 Unit plan, on the owner's go"]
	W6["W6 Build units"]
	W7["W7 Differential check"]
	W8["W8 Retire Maven and the prototype"]
	W0 --> W1a & W1b & W1c & W2
	W1a -.->|target granularity| W2
	W1c --> O
	W1a & W1b & W2 --> W3
	W3 --> W4
	O --> W4
	W4 --> W5 --> W6 --> W7 --> W8
```

W1a, W1b, W1c and W2 run in parallel. Each is a one-shot experiment on a
throwaway branch. Its evidence is kept, and none of it enters CI. The dashed edge means W2 starts
with module targets taken from the POM alone, and adds a Gazelle variant only when W1a passes.

| Phase | pstack skill or playbook | Question it settles | Check | Depends on |
| --- | --- | --- | --- | --- |
| W0 | `figure-it-out` phase A, `principle-prove-it-works` | What the Maven build holds, and which tools exist | `phase-a.md`, `tools.md`, `executions-classified.tsv`, regenerated by `tools/effpom.py` and `tools/classify.py` | Nothing. Done |
| W1a | Prototype playbook | Can Gazelle make per-package targets on Bazel 8.4.2 next to generated parsers and plugins loaded by reflection, or do targets stay per module? | use-core builds, and a second Gazelle run changes nothing | W0. Done: module targets build use-core on Bazel 8.4.2; package targets fail on 19 cycles, so Gazelle is not used. |
| W1b | Prototype playbook, `principle-prove-it-works` | Can Bazel keep the JPMS module check, Error Prone 2.41.0 and Lombok under Turbine? | Each kept check fails on its planted fault: a `module-info` that reads a missing module, an unused variable, a Lombok getter called from another target | W0. Done: each of the three checks has a Bazel mechanism that fails on its planted fault. |
| W1c | Prototype playbook | Can a Linux build fetch the Windows JavaFX classifier and give the zip of the last release? | The zip's entry list equals the published release asset's list. Done: the published zip was built on Linux, and the owner keeps no Windows task | W0. Done: the published zip is a Linux build, and the owner keeps no Windows task. |
| W2 | Prototype playbook, `principle-build-the-lever`, `principle-sequence-verifiable-units` | Can the smallest generator turn the build model into `MODULE.bazel` and `BUILD.bazel` with parity against Maven? | For TlaPlugin, then every module: the same compile and test classpath, the same test cases run, the same classes in the jar. The parity check fails when one dependency is removed from the POM. A diff against the hand-written BUILD files of PR #149 explains every gap | W0. The target part follows W1a. Done: parity on the TLA+ plugin, 331 of 331 test cases, and a removed dependency fails it. |
| W3 | `prototype-to-production` steps 1 to 3, `show-me-your-work`, `principle-encode-lessons-in-structure`, `principle-test-behavior-not-implementation` | Which prototype parts stay, which are thrown away, and which become knowledge. Which check proves each point of the finish predicate | Each predicate check and each condition check fails on the Maven base or on its planted fault. `check-run.py` passes on the run's decision log | W1a, W1b, W2. Done: verdict partial; 17 check runs give their expected exit code; `run/` holds the log, the checks and the inventory. |
| W4 | `prototype-to-production` steps 4 and 5, `architect`, `arena` only if two shapes stay open, `principle-redesign-from-first-principles`, `principle-foundational-thinking`, `principle-type-system-discipline`, `principle-boundary-discipline` | The input of the generator once the POMs are gone, the target layout, the contract of each rule written once, the map from gates to targets and tags, the toolchains, the CI cache, the release job, the upstream intake of a POM change, JPMS, Error Prone, Lombok and the version skew. Each existing gate keeps its current level (log row `2026-12-11T16:05:00Z`). A gate the migration adds and places off the PR level goes to the owner with its measured cost | A blind check of the shape. Each contract names the test that proves it | W3, owner decisions |
| W5 | `prototype-to-production` step 6, Multi-phase plan playbook, `principle-outcome-oriented-execution`, `principle-subtract-before-you-add` | The units, their order and their PRs, under the `verdict` and no-dual-build rules | Each unit names the predicate points it covers | W4, the owner's go |
| W6 | `prototype-to-production` step 7, Feature playbook, use-mode `playbooks/use-change.md`, `tdd`, `blast-radius`, `maintain-verification-skill`, `maintain-formal-verification-skill`, Opening a PR, Babysit, Shipping | Nothing new: it builds what W4 and W5 fixed | Each unit's predicate points pass in `verdict` | W5 |
| W7 | `prototype-to-production` step 8, `principle-explain-the-number`, `benchmark-checklist` | Does the production build keep every guarantee the prototype showed? | Finish predicate points 2 to 6 and the four condition checks. The P13 judges run once: an undeclared read fails, the steps check gives `PASS 240`, and a reverted change hits the cache | W6 |
| W8 | `prototype-to-production` step 9, `principle-migrate-callers-then-delete-legacy-apis`, Worktree cleanup | What goes once Bazel carries every gate | Finish predicate point 1. PR #149 is closed without merge, and its branch stays | W7 |

## Generated or written by hand

| Part | How it is made | Source |
| --- | --- | --- |
| `maven.install` artifacts, repositories and lock | Generated | Effective POM dependencies, then `REPIN=1 bazel run @maven//:pin` |
| `java_import` of the 7 `system` jars | Generated | ModelValidator POM `systemPath` entries |
| `http_jar` and `http_archive` for `tla2tools.jar`, the USE 7.5.0 zip and the oracle's upstream tarball | Generated | The 3 `download:wget` executions, and upstream commit `af444c4` |
| Per-module targets: sources, resources, `javacopts`, deps, test includes | Generated | Effective POM. Per-package targets come from Gazelle only if W1a passes |
| Uses of each rule written once, per module | Generated | The 63 generated executions of `executions-classified.tsv` |
| About 11 rules and macros: ANTLR grammars, checks, packaging, the zip | Written once by hand | The 32 executions of `executions-classified.tsv` translated by a rule |
| `.bazelrc`, toolchains, Error Prone toolchain | Written once by hand | The prototype's `.bazelrc` and the W1b results |
| CI workflows and the 4 scripts tied to Maven's output layout | Rewritten | `phase-a.md`, section 5 |
| 81 executions | Dropped, each with its reason | `executions-classified.tsv`, column `reason` |

## Skills and playbooks examined and set aside

| Skill or playbook | Reason |
| --- | --- |
| `interrogate` | It attacks a diff. Before W6 there is no diff, and an attack on an abstract plan invents risks |
| `swarm` | Twelve modules do not need fan-out, and the generator does the repeated work |
| `create-formal-verification-skill` | One-shot experiments and parity prove build properties. A model of Bazel adds nothing that a planted fault does not show |
| Refactoring playbook | No Java source changes |
| Bug fix, Perf issue and Hillclimb playbooks | No bug to fix, and the owner set no time threshold |
| Visual parity, `control-ui`, `control-cli` | No user interface changes |
| Runtime forensics and Trace forensics playbooks | No failure to trace |
| Autonomous run, Autopilot-full and Autopilot-stack playbooks | How W6 runs is the owner's choice at W5 |
| Eval and Authoring a skill playbooks | No new skill is written. `verify-build` is rewritten under `maintain-verification-skill` |
| `statechart`, `reframe`, `teach`, `recall`, `ketchup` | They explain. They do not add a phase |
| `deslop` | Not installed: it ships in `cursor-team-kit` |
