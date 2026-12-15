# From unit U12 to a TLA+ plugin that a project can run in CI

Every tool of this project gives the right answer or refuses with an explicit message. It is never wrong in silence. This document compares the TLA+ plugin at the merge of unit U12 (commit `b6d76292` of the branch `TLA+`) with a plugin that another project can run in its CI on its own USE model. It then shows how to close the distance between the two without losing the guarantee.

Each number is labeled. Measured means a command run at `b6d76292`, with the commands in `tla-plugin-analysis.md`, section "Regenerate the numbers". Read means a file and a line. Inferred means a conclusion from measured or read facts. Estimated means a guess sized against measured unit costs.

The task hierarchy at the end is a proposal. It changes neither `p2p/tla-plugin/plan.md` nor `docs/proof-chain-roadmap.md` until the project adopts it.

## The answer in short

- **The plugin cannot yet be a CI gate on an ordinary model.** It refuses all 43 shipped USE examples that have operations. With the minimal setting `@tla(objects="1")` on each class, it accepts 3. Measured.
- **A green check can cover nothing.** The 3 accepted examples have no step role on any operation, so the spec has `Next == FALSE`. TLC explores 1 state, `tla -check` prints nothing, and USE exits 0 under `-q`. Measured. The plugin does not say that it checked no operation. Issue #256 tracks this silent pass. It is the one measured gap in the guarantee, and it comes first.
- **The shortest path has five steps.** State the scope of every pass and refuse a run with no step. Close three silent defects (#233 item 1, #238, #241). Make the TLC timeout fire (#209). Write a machine-readable verdict and split the exit statuses. Then widen acceptance: U13a with navigation, postconditions as "not checked", dead declarations, and an install and CI how-to. The estimated total is about 5 plugin units. Two of them are U13 and U13a, which the plan already holds.
- **Slicing waits.** The "total plugin" of `tla-plugin-block-refusal.md` keeps the guarantee only once each verdict states its scope and a partial pass has its own exit status. So slicing comes after those two steps.

## What U5 to U12 delivered

Each unit is one PR to `TLA+`. Read from `prototypes/use-to-tla/RESUME.md` and the unit records under `prototypes/use-to-tla/units/plugin-U5` to `plugin-U12`. Line counts are plugin code and tests changed by the merge, measured with `pr_metrics.py`.

| Unit | PR | What the plugin lowers | Lines | Verification skill |
|---|---|---|--:|---|
| U5 | #214 | Labelled bodies, `goto`, labelled `while` and `await` in concurrent calls | 1,603 | `verify-tla-plugin-labels` |
| U6 | #223 | `process` operations, with a program counter per process and process fairness | 1,612 | `verify-tla-plugin-process` |
| U7 | #225 | `either`, `with` and `any` in a process step | 1,900 | `verify-tla-plugin-process` |
| U8 | #231 | Procedure calls in a process step, with a stack of return points | 1,917 | `verify-tla-plugin-process` |
| U9 | #234 | `refines atomic` maps, as `PROPERTY Refines` | 1,630 | `verify-tla-plugin-refines` |
| U10 | #236 | `oclIsEnabled()` in an invariant, as `ENABLED` | 1,295 | `verify-tla-plugin-process` |
| U11 | #237 | The standard scalar and set operations of OCL, queries as operators, `div` and `mod` | 2,041 | `verify-tla-plugin-expr` |
| U12 | #253 | Sequences, tuples, bags, maps, `flatten` of a Set, `powerset`, `functions`, and settings-step parameters | 1,528 | `verify-tla-plugin-expr` |

The 8 PRs changed 13,526 lines of plugin code and tests, 1,691 per PR on average. The merges of U4 to U12 are 3.3 hours apart on average, wall-clock. Measured. Every unit added a verification skill or extended one, and each skill was shown to fail on a broken jar. Read from `.claude/skills/verify-tla-plugin/SKILL.md`.

At U12 the plugin has 6,376 lines of main code, 14,341 lines of tests and checks, 5,527 lines of verification skills, 9 verification skills, 28 shell journeys, and 68 refusal codes. Measured.

## What U5 to U12 left out

**Acceptance of ordinary models did not move.** U5 to U10 lowered concurrency constructs that the shipped examples do not use. U11 and U12 lowered expressions. The plugin at U11 and at U12 gives the same verdict, the same codes and the same 1,480 refusal lines on the 43 annotated examples. Measured.

**The verdict does not state its scope.** A pass prints nothing (issue #220, item 1). The same item reports that such a pass exits 1 under `-q`. That no longer holds for a command file without an explicit `exit`. The 3 passes measured here exit 0. A pass also does not name the operations that it left out or report the number of states. Measured on 3 examples, and read at `read/StateLowering.java`, line 388. Issue #256 tracks the pass with no step.

**The report is console text only.** `shell/Reporter.java` writes lines with `Log.error`. The output folder holds the spec and the cfg, and nothing else. Measured. A CI job must parse console text, and #206 shows that this text can be malformed.

**One exit status covers three outcomes.** A refusal, a violated property and a TLC failure all exit 2 under `-q`. A pass exits 0. Measured for refusals and passes, read for violations in `.claude/skills/verify-tla-plugin/SKILL.md`.

**The run time is not bounded.** The timeout is a constant of 600 seconds (`shell/TlaCommand.java`, line 31), and it never fires (#209). Read.

**The unit findings stayed open.** U5 to U12 left issues #213, #220, #224, #230, #233, #239, #240, #252 and #254 open, with 36 items between them. Read.

**Some tests are slow.** At U12, `it_ClaimHarnessTest` takes 267 seconds and `it_TlaPluginSkillsIT` about 306 seconds. Read from `prototypes/use-to-tla/units/plugin-U12/evidence/totd.txt` and #254. This concerns the project's own CI, not a user's.

## Open issues

The repository has 84 open issues. Read with `gh api` at the time of writing. Each one falls into one class:

- **a**: it can give a wrong verdict, or let a check pass, with no error.
- **b**: it blocks or degrades use in a real CI: exit statuses, run time, report, install, or docs.
- **c**: other, mostly this repository's own build and CI.

Issues about the ModelValidator stay out of the proposals below. The ModelValidator's role here is to check the plugin's own model.

The rows run worst first: class a, then b, then c. Within class a, the plugin comes first, then USE, then the checks.

| Issue | Class | What it means for a user |
|---|---|---|
| #256 | a | Plugin. A model where no operation can fire passes `tla -check` with exit 0 and one state, and the verdict does not say that nothing was checked |
| #233 | a | Plugin. Item 1: a stale atomic module is outside the `OUTPUT_MIXED` digest, so TLC can check `Refines` against an old file |
| #238 | a | Plugin. An `@tla` key on an attribute, an association, a condition or an enumeration is dropped with no refusal |
| #241 | a | Plugin check. The steps judge accepts any TLC `Assert` for a USE `error` case, so a wrong message passes |
| #252 | a | Plugin. `Set{1..oclUndefined(Integer)}` is `Set{null}` in USE and `{Undef}` in the spec, and the two may disagree |
| #220 | a | Plugin. Item 4: `lateCreation` does not see an object created through a call. Not rechecked since procedures landed in U8 |
| #239 | a | Plugin. `NoError.generated` holds the generated-state count on one path and the initial-state count on the other |
| #213 | a | Plugin check. The U3 and U4 claims count a failed mutant as a kill |
| #27 | a | USE. A command file in which a statement failed exits 0 |
| #18 | a | USE. A failed postcondition evaluation, a failed transition or a failed test suite reads as success |
| #28 | a | USE. `check` reports 0 failures when an invariant's evaluation throws |
| #29 | a | USE. An `init` or `derive` expression that throws becomes an undefined value |
| #43 | a | USE. A `for` loop over an undefined collection runs no iteration and reports nothing |
| #54 | a | USE. `Integer` wraps at 32 bits, where TLC stops with an overflow error |
| #34 | a | USE. `write` does not record the `c` after a failed postcondition in a resumed segment, so a replay differs |
| #35 | a | USE. An object created after the first step becomes a process, which no PlusCal spec reaches |
| #37 | a | USE. PlusCal labelling rule 19 is checked only for an `if` directly in a sequence |
| #40 | a | USE. PlusCal labelling rules 18 and 19 for procedure calls are checked at run time only |
| #53 | a | USE. `MStatementVisitor` skips six statement kinds with no error. The plugin uses its own table, so it is not affected (read) |
| #194 | a | Build check. `toolchains-only.sh` passes its broken variant on a host with Java |
| #154 | a | USE test. A test asserts `null != null` |
| #242 | a | ModelValidator. `UNSATISFIABLE` with no warning when the bounds name more strings than `String_max`. Out of the proposals below |
| #209 | b | Plugin. The TLC timeout never fires, so a TLC run that does not end hangs the `tla` command (read at `tlc/TlcRunner.java`, lines 103 to 109) |
| #232 | b | USE. Under `-q`, an explicit `exit` reports 1 after a clean run. Without the `exit` line, a pass exits 0 (measured) |
| #254 | b | Plugin. A nested `sortedBy` gives `TLC_OUTPUT_UNKNOWN`. `asSet` of a Bag, refused in 7 annotated shipped examples (measured), lacks its lowering row |
| #240 | b | Plugin. A quantifier over a set that holds an undefined value gives `TLC_OUTPUT_UNKNOWN` where USE answers |
| #230 | b | Plugin. A label clash between procedures makes SANY fail with no plugin refusal |
| #211 | b | Plugin. Generated names of a labelled body can clash with USE labels and variables |
| #206 | b | Plugin. `PROPERTY_VIOLATED` joins three or more names with a double comma, which breaks a parser |
| #224 | b | Plugin. Several U7 findings: the `any` message, refusal 2.18 under `UNKNOWN_STATEMENT`, and the `-q` exit of #232 |
| #30 | b | USE. A failed precondition at the end of a command file leaves the shell waiting on stdin |
| #31 | b | USE. A `?` query that throws prints a stack trace |
| #245 | b | Docs. The README does not say that the build supports Linux only |
| #199 | b | Build. The JavaFX classifier is hard-coded to Linux |
| #33 | b | USE. An operation named `set` cannot be called from the shell |
| #32 | b | USE. The receiver's shell variable is undefined after an exit check fails |
| #36 | b | USE. A process object named `on` cannot be stepped |
| #47 | b | USE. `step` clears the undo stack |
| #41 | b | USE. `info model` does not print the `refines` clause |
| #218 | b | USE. The undo of a failed process step misses a line and copies state shallowly |
| #255 | c | full.yml: the planted-fault step builds each of its 42 exports cold, because FAULT_BAZEL_FLAGS is never set |
| #251 | c | Hook, build-rule and module scripts outside `ci/` are not linted. `build/junit/tool_path.sh` has no shebang |
| #250 | c | `prototypes/use-to-tla/ci` is outside the lint targets. `tests-on-tried-diff.sh` runs on after a failed `cd` |
| #249 | c | Verification skill scripts outside verify-build are outside the ruff and shellcheck targets |
| #248 | c | tools/buildgen is outside every lint target and has 28 ruff findings |
| #247 | c | TLA+ plugin: no build check rejects justification comments in the main sources |
| #246 | c | Open defects left in the archived use4llm-plugins repository |
| #244 | c | full.yml: a Full checks fail issue stays open after the branch's next full run passes |
| #243 | c | Branch claude/brave-gauss-m0bmj8 has no GitHub protection |
| #227 | c | Full checks fail on claude/plugin-u7-1797304763 |
| #226 | c | build: buildgen check and tests-on-tried-diff leave a Bazel output base behind on every run |
| #222 | c | ci: the Bazel cache limit has two sources and two units of measure |
| #221 | c | Upstream watch failed for the period since 2026-12-08 |
| #217 | c | build: a change to one plugin reruns the use_home tests of every module |
| #215 | c | Upstream USE commits to review: 1 |
| #202 | c | Full checks fail on claude/bazel-strict-deps-1797210677 |
| #200 | c | Bazel: the build names Error Prone 2.41.0 and runs the JavaBuilder's 2.50.0 |
| #195 | c | Full checks fail on TLA+ |
| #193 | c | bazel-migration checks: ci-runs.sh reports a check run in progress as absent |
| #192 | c | ci(full): a change to MODULE.bazel or .bazelrc restores no Bazel disk cache |
| #190 | c | buildgen check hides a failing bazel query error behind the startup banner |
| #189 | c | A fault patch that stops applying is caught only by the full workflow |
| #188 | c | Full checks fail on claude/bazel-u7-1797154289 |
| #187 | c | verify-build journey scripts are outside the ruff and shellcheck targets |
| #185 | c | Upstream POM import: dead 3-argument import-pom and a full upstream fetch |
| #184 | c | Upstream intake: rename detection can merge an upstream POM change into a test fixture |
| #183 | c | verify-build: the spawn-strategy journey takes too long to reach a verdict |
| #182 | c | Full checks fail on claude/bazel-u6-1797119148 |
| #181 | c | Timestamp plants add a hand-written BUILD file that buildgen check would reject |
| #180 | c | planted-fault.sh leaves its HEAD export under /tmp |
| #179 | c | u6b_tree_test races with parallel host tests on /tmp |
| #177 | c | Steps chunk: a spec TLC cannot parse fails without naming a body |
| #175 | c | use-mode files still name mvnw |
| #174 | c | bazel-reference has no row for rules_pkg |
| #173 | c | buildgen import-pom loses hand-set model keys on re-import |
| #169 | c | use-skill-checks: the excluded use-gui dependencies may still be on the Bazel test runtime class path |
| #167 | c | buildgen check: uncommitted edits unchecked, glob without character classes, refusal message cut |
| #165 | c | buildgen: four Error Prone edge cases |
| #164 | c | buildgen import-pom drops a module's extra resources on re-import |
| #163 | c | buildgen check leaves a Bazel server running for each run |
| #162 | c | buildgen check crashes on a committed link to an absolute path |
| #153 | c | TypeImpl.conformsTo calls itself |
| #49 | c | MSystem: isEnabled and brokenRefinement copy the state with separate code |
| #48 | c | Shell: an undefined let of a class type prints as OclVoid |

## The usability frontier

A project can run the plugin in CI when the conditions below hold. Each condition names the check that proves it.

| Condition | Today | Check |
|---|---|---|
| F1. A plain UML model with operations is accepted after documented settings | 3 of 43 shipped examples. Measured | `live_acceptance.py` reports at least a target share, raised as the translator grows |
| F2. Every pass states its scope: steps checked, operations left out, invariants and properties checked, distinct states | No. A pass prints nothing (#256). Measured | A journey on `Cars.use` expects the scope line |
| F3. A run with no step that can fire is never a full pass | No. 3 of 3 accepted examples pass with 1 state (#256). Measured | The same journey expects a refusal or a partial status |
| F4. A pass, a violated property, a refusal and a partial pass have distinct exit statuses | No. Refusal and violation both exit 2. Measured | Four journeys, one per status |
| F5. The run time is bounded by a timeout that the user sets | No. The timeout never fires (#209). Read | A journey on an unbounded spec ends with `TLC_TIMEOUT` before the timeout plus 5 seconds |
| F6. The verdict is also a file in a stated format | No. Console text only. Measured | A journey checks the file's sha256 and a schema check reads it |
| F7. No open plugin issue of class a | No. 8 open. Read | The issues table above |
| F8. Install and docs: a release archive with the plugin and the pinned `tla2tools.jar`, supported platforms, and a CI how-to that this repository runs | No. The README names no platform (#245) | A workflow of this repository runs the how-to on a sample model |

F2, F3 and F7 are guarantee conditions. A CI job that trusts a pass needs them. F1, F4, F5, F6 and F8 are usability conditions. Without them the plugin is safe but hard to adopt.

## The shortest path that keeps the guarantee

Each step ends with a check that a broken variant must fail, as every plugin unit does today.

1. **State the scope, and refuse a run with no step.** `Reporter` prints the scope of each pass. `TlcRunner` reads TLC's distinct-state count and fixes #239. A spec whose `Next` is `FALSE` gets a refusal, a widened `VACUOUS_RUN` or a new code, unless the user declares that the model has no steps. This closes F2, F3 and issue #256.
2. **Close the silent defects.** Add the atomic module to the digest (#233, item 1). Refuse an `@tla` key on an element that the settings table does not name (#238). Make the steps judge compare the `Assert` message (#241). This closes F7 for the plugin.
3. **Bound the run time.** Drain TLC's output on a separate thread, kill TLC at the timeout, and take the timeout from a command option (#209). This closes F5.
4. **Write a machine-readable verdict and split the exit statuses.** `SpecWriter` writes the verdict, the scope and the refusals to a file next to the spec. USE's shell gains distinct exit statuses for a refusal, a violation and a partial pass, and an explicit `exit` stops reporting 1 after a clean run (#232). The shell change is a change to USE, so it follows the full procedure for USE changes. This closes F4 and F6.
5. **Widen acceptance.** Run U13 and U13a as planned. U13a lowers navigation, which 16 annotated examples need. Then list postconditions as "not checked by TLC" instead of refusing them, and omit data types that nothing reads. Then write the install and CI how-to. This moves F1 and closes F8.

Step 1 comes first because steps 2 to 5 each widen what a pass covers or how a CI job reads it. Steps 2 and 3 are small and independent, so they can run in parallel. Step 5 lists postconditions as "not checked" only after step 1, because otherwise a pass would hide the omission.

## What waits

- **Slicing.** Closed slices, the slice report and the differential slice judge (changes 5 and 6 of `tla-plugin-block-refusal.md`) keep the guarantee only after steps 1 and 4. They cost about 2 to 3 units. Estimated.
- **Inheritance and abstract classes.** About 1.5 units for 1 more accepted example on the greedy order. Measured gain, estimated cost.
- **Aggregation, ordered ends, association classes and qualifiers.** They follow inheritance in the greedy order. Their cost is estimated at 2.9 units in `risk_model.py`.
- **`Real`.** TLC does not compute with real numbers, so a refusal is the right answer.
- **The witness mode for traps (G15).** It serves scenario generation, not CI.
- **Expected errors and aligned arithmetic.** They need useCore changes and add risk coverage, not acceptance.
- **USE defects of class a that the plugin does not read.** #27, #18, #28, #29 and #43 make a USE scenario pass in silence. They matter to a CI job that runs USE scenarios, and they are cheaper to fix there than in the plugin. They stay on USE's own queue.

## Urgencies

- **Now.** The no-step pass (step 1, issue #256). It is measured on every accepted shipped example.
- **Before a first outside user.** #233 item 1 and #238 (step 2), and #209 (step 3). Each one can give a wrong or a missing verdict with no message.
- **Before a first outside CI.** The verdict file and the exit statuses (step 4), and the how-to (step 5).

## Task hierarchy, ranked by efficiency

This hierarchy is a proposal. Efficiency is the gain divided by the cost. A guarantee gain closes a way to be wrong in silence, and it ranks above any usability gain. The cost unit is one plugin unit, which is one PR of about 1,700 lines of code and tests, with merges about 3.3 hours apart (measured on U4 to U12). Fractions of a unit are estimated by the size of the change against that measure.

| Rank | Task | Gain | Cost in units | Basis of the gain |
|--:|---|---|--:|---|
| 1 | Add the atomic module to the `OUTPUT_MIXED` digest (#233, item 1) | Guarantee: a stale file can no longer change a refinement verdict | 0.05 | Read in #233 |
| 2 | Scope line, distinct-state count, and refusal of a run with no step (#256, with #239 included) | Guarantee: closes the measured silent pass | 0.3 | Measured on 3 of 3 accepted examples |
| 3 | Refuse `@tla` keys on unvisited elements (#238) | Guarantee: a written setting is never ignored | 0.2 | Read in #238 |
| 4 | Compare the `Assert` message in the steps judge (#241) | Guarantee of the check: a wrong error message fails the judge | 0.1 | Read in #241 |
| 5 | TLC timeout that fires, set by a command option (#209) | Usability: bounded run time, no hung CI job | 0.15 | Read at `tlc/TlcRunner.java`, lines 103 to 109 |
| 6 | Machine-readable verdict file | Usability: a CI job parses a file, not console text | 0.5 | Measured: console only |
| 7 | Distinct exit statuses and the explicit `exit` fix in USE's shell (#232) | Usability, and the prerequisite of any partial pass | 0.5 | Measured: refusal and violation both exit 2 |
| 8 | Postconditions listed as "not checked" | Usability: up to 7 more annotated examples | 0.3 | Measured upper bound |
| 9 | Dead declarations omitted | Usability: up to 3 more annotated examples | 0.3 | Measured upper bound |
| 10 | Install archive, platforms in the README, and a CI how-to run by this repository (#245) | Usability: a first project can adopt the plugin | 0.5 | Inferred |
| 11 | U13a, with navigation in the USE adapter | Usability: removes the most common expression refusal, in 16 annotated examples | 1 | Measured on the corpus, planned in `plan.md` |
| 12 | U13, state reductions | Usability: smaller state spaces, so shorter runs | 1 | Planned in `plan.md` |
| 13 | Lowering rows for `asSet` of a Bag or an OrderedSet and the other conversions of #254 | Usability: removes a refusal in 7 annotated examples | 0.1 | Measured, but those examples have other refusals too |

Ranks 1 to 5 cost about 0.8 units together and close every measured or read path to a silent wrong verdict in the plugin. Ranks 6 to 10 cost about 2.1 units and give a project the exit statuses, the report and the docs that a CI needs. Ranks 11 and 12 are the 2 units the plan already holds. Estimated.

## Proposed roadmap changes

- Stage 0 "Done when" adds: every pass states its scope, and a run in which no step can fire is not a pass.
- Stage 1 measures acceptance with `live_acceptance.py` by running the plugin, not with `use_corpus.py`.
- Stage 1 lists navigation, data types and state machines among the refused constructs.
- Stage 2 widens G18 from an empty set of initial states to a run with no step.
- Stage 2 adds a machine-readable verdict file and distinct exit statuses as conditions for "Confirmed if".
- The total plugin of `tla-plugin-block-refusal.md` becomes a stage 2 hypothesis that starts only after the verdict file and the exit statuses exist.
- `p2p/tla-plugin/plan.md` gains a unit for ranks 1 to 5, placed before U13.
