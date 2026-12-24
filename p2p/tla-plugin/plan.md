# Unit plan of the TLA+ plugin

Goal: the production TLA+ plugin generates a TLA+ spec from a transformed USE model and is never wrong in silence. It cut the build of `plugins/TlaPlugin/` into 13 units, and U1 to U12 are closed. Each unit ends in a check that a script runs. The section "Replan after U12" plans the work after U12, as PRs U14 to U18.

Check the claim placement with `python3 p2p/tla-plugin/plan-check.py`. It exits 1 when a claim of `handover/claims-a.tsv`, `handover/claims-b.tsv` or the new claims below is missing, sits in two units, or sits in a row that names no unit.

## Replan after U12

Units U1 to U12 are closed. This section plans the next work. It replaces U13a, which is abandoned, and it supersedes the order of the unit table for every unit after U12. The rest of this file is the record of U1 to U13 and stays true for them.

### Measure on target models, 2026-12-22

The owner replaced the measure of U18 and U17. This section supersedes every line below that takes the corpus of 44 models as the measure of those two units.

- **Measure.** 4 to 6 target models: complete, realistic systems written in the extended USE language, each with a hand-written TLA+ reference whose state count, action counts and verdicts TLC measured. They are written from a requirements text, never from the list of what the plugin supports.
- **Reason.** Of the 43 shipped examples, 5 have an operation with a body, and all start with no object. One row of 44, the self-model, explores more than its initial states. So a construct that frees many elements of that corpus adds almost no behavior that TLC checks. Among the 220 distinct extended models of the repository, 198 have an executable body, but 10 have 60 lines or more, so they are single cases, not systems.
- **The corpus of 44 stays a signal.** `corpus.tsv` is rerun as before, with 0 replay disagreements. It no longer orders the constructs of U18 and no longer decides whether U17 starts.
- **Order.** Issue #299 (the generated spec grows exponentially with the nesting of an expression), then the target models and the first construct of U18 that they need, then U17 on the target models, then a PR that documents and tests the plugin in a project's CI, then steps 8 and 9 of `prototype-to-production`.
- **U18 takes the construct that keeps the most actions and properties of the target models out of TLC.** It stops when each target model gets the verdicts of its reference, or an explicit refusal of a construct with no encoding of USE's meaning.
- **U17 reopens** when one target model has an operation with a postcondition whose step labels an edge of TLC's graph once the postcondition no longer removes it.

### The need

A project must be able to run the plugin in its CI on a complete USE model. Each answer is right for the scope that it states, or it is an explicit refusal. U5 to U12 each passed a full procedure, and none of them made the plugin accept one more model. So every PR below names in advance the result that it moves on real models, and a PR that moves no result is not planned. The known holes in the guarantee close before any PR widens what the plugin translates.

The U12 review (`docs/proof-chain/tla-plugin-u12-review.md`) kept five points. Each point gives at most one PR:

1. Every verdict states what it covers.
2. Every outcome has its own exit status, and the verdict is also a file.
3. The plugin translates a slice of the model instead of refusing the whole model. A judge replays TLC's traces in USE.
4. USE checks the postconditions on those traces.
5. The translation widens in the order of frequency measured on real models.

### What the code and the corpus show

The corpus is the 43 USE examples that ship with USE and have operations, plus the plugin's own model `plugins/TlaPlugin/model/tla-plugin.use`. Each fact is labeled measured, read or inferred. The measured facts come from the U12 jar, with the files in `evidence/replan-u12/`.

| # | Fact | Label and source |
| --- | --- | --- |
| 1 | `Reporter.verdict` prints nothing for `NoError`. 3 of the 43 examples pass `tla -check` with exit 0, and no operation is checked | Read, `shell/Reporter.java`. Measured, `evidence/replan-u12/corpus-steps.txt` |
| 2 | 5 of the 43 examples have an operation with a SOIL body. The other 38 declare queries, or operations with a precondition and a postcondition and no body. With `step="call"` on every operation that has a body, the result is unchanged: 40 refused, 3 passes with no step. In `civstat.use` and `fac.use` the operations with a body return a value, and the plugin refuses a step role on them as on a query | Measured, `corpus-steps.txt` and a count of `begin` |
| 3 | The examples hold 93 postconditions in 19 files. 21 of them sit in the 3 files that also have a body (`civstat.use`, `fac.use`, `projectworld.use`) | Measured, a count of `post` and `begin` |
| 4 | Under `-q`, USE's shell exits 2 when any error was logged, else 1 when the last `check` failed, else 0. The plugin reports through `Log.error` only, so the plugin alone can give 0 or 2 and nothing else | Read, `use-gui/.../shell/Shell.java`, the `-q` exit block, and `shell/Reporter.java` |
| 5 | A reading stage returns `Ok` or `Refused`, never a partial value. `shape.md` rejected a partial spec because "a spec without one step is a warning followed by a result". That objection falls once each verdict states its scope and a partial pass has its own exit status | Read, `api/Refused.java` and `shape.md`, "Alternatives considered". The last sentence is inferred |
| 6 | `TlcRunner` already parses the states of a counterexample, and it can dump the state graph with action labels (`-dump dot,actionlabels`), which the formal skills use. A replay judge can read the same output | Read, `tlc/TlcRunner.java` |
| 7 | The constructs that block the most examples are navigation (16), generalization (14), aggregation (12), an enumeration type (11) or literal (7), an abstract class (10), `isDefined` (8), `forAll` (8), `Real` (8), an ordered end (8), `includes` (7) and `asSet` (7). Alone, `POSTCONDITION` blocks 7 examples, `DATA_TYPE` 3, `STATE_MACHINE` 2 and `UNKNOWN_EXPRESSION` 2 | Measured, `corpus-constructs.txt` and `docs/proof-chain/metrics/live-acceptance.tsv` |
| 8 | The plugin refuses its own model with 12 lines: `Set(String)` twice, a settings-step parameter with no domain once, navigation 8 times and `substring` once | Measured, `evidence/replan-u12/self-model.txt` |

Two consequences follow. No shipped example reaches TLC with an action today, so no plan can count "accepted models" alone. The corpus results below count actions, postconditions and elements as well. And on the shipped corpus, point 4 can give a verdict to at most 21 of the 93 postconditions. That bound is inferred from fact 3. The other 72 sit on operations with no body, which TLC cannot run unless a contract becomes a step. Choice 1 below gives operations with no body a place in U18's order, as contract steps.

### Proof and delivery

- **A unit opens with a prototype phase.** The phase follows the Prototype playbook of pstack. Its code is throwaway, it lives in a scratch folder outside the repository, and it has a fixed time box. It has no tests, no roles and no reviews. It starts from the unit's need and its prototype questions, and the plan states no answer to them. The phase tries each mechanism against the need and the corpus, and it compares alternatives where more than one mechanism fits. It ends with an edit of the unit's section and `replan` rows in `decisions.tsv`. They give the decisions, the unit's claims, the target of each corpus measure and the commit list of the build phase. The build phase starts only after that edit.
- **A commit is the unit of proof.** Each commit is one small change with the check that proves it. `ci/check-role-split.sh` refuses a commit that changes both `src/main` and `src/test`. So a behavior change takes two commits: a test commit, proved when its new test fails on the parent with the stated message, and a code commit, proved when that test passes.
- **A commit's check follows what it touches.** It runs the test targets of the touched package by name, and the corpus runner when the commit changes what the plugin accepts. It never runs `it_TlaPluginSkillsIT` (306 s at U12), `it_ClaimHarnessTest` (267 s), a formal verification skill or the reviewer pass.
- **A PR is the unit of delivery.** It gathers commits that are already proved, so that a reviewer reads them together. Its CI runs the heavy checks once.
- **The corpus runner is the measure.** The first commit of the U14 build phase builds `docs/proof-chain/metrics/corpus.py` from `live_acceptance.py` and `evidence/replan-u12/corpus_steps.py`. It runs `tla -check` on the 44 models of the corpus and writes `docs/proof-chain/metrics/corpus.tsv`, one row per model. It has a column for each measure in the table of PRs below. A prototype phase adds the columns that its target needs. Every target is a column of that file, and each PR's last commit reruns it.

### Procedure weights

| Weight | Applies when | Roles and hidden checks | Verification skill | Formal verification skill | Reviewer pass |
| --- | --- | --- | --- | --- | --- |
| Full USE | A commit changes USE | use-mode `playbooks/use-change.md`: three roles with the `*-use` briefs, hidden checks | A `verify-use` journey | Create or maintain, every case of a stated scope, a broken variant that fails | Yes |
| High | The change alters what a plugin verdict means: its scope, its outcome or its slice | Three roles, hidden checks for the live result | Maintain the `verify-tla-plugin` journeys it changes | Create or maintain, with a broken variant that fails | Yes |
| Standard | A lowering row that an existing formal skill already judges against USE | A test writer and an implementer per commit pair, one hidden check for the PR's live result | Maintain the journeys it changes | Widen the scope of the existing skill and rerun its broken variant | Yes, once per PR, see choice 4 |

Each PR's CI runs the `full` level once. A weight applies to the build phase. A prototype phase carries no roles, hidden checks or reviewer pass, because its output is a set of decisions and the build phase proves them.

### PRs in landing order

Each PR states its need and the corpus measure that it moves. Today's value of the measure is the baseline. The PR's prototype phase announces the target before the build phase starts. If the prototype finds no target above the baseline, the build phase does not run, and the closing `replan` row says why.

| PR | Review point | Need | Measure in `corpus.tsv`, with today's baseline | Weight |
| --- | --- | --- | --- | --- |
| U14 | 1 | A CI job that reads a pass knows what the pass covered | Runs that exit 0 and state no scope: 3 of 44. Open class a issues of the plugin and its checks: 8 | High |
| U15 | 2 | A CI job tells each outcome apart with no console text | Runs whose outcome a CI job reads with no console text: 0 of 44. Outcomes that share an exit status: 2, a refusal and a violation | Full USE if the build phase changes USE, else High |
| U16 | 3 | A model with a construct the plugin cannot translate still gets a verdict on the rest, and USE confirms TLC's traces of that rest | Examples refused whole: 40 of 43. The self-model: refused whole. Disagreements between TLC and USE on a slice: none measured, because no slice exists | High |
| U17 | 4 | USE checks the postconditions on the traces of point 3 | Postconditions with a verdict: 0 of 93 | High |
| U18 | 5 | The plugin translates more of real models, in measured frequency order | Elements translated across the corpus: first measured at the U16 head | Per construct: Standard, High or Full USE, see choices 1 and 7 |

Fact 4 makes a change to USE likely in U15, so U15 is planned at Full USE weight until its prototype shows otherwise. Fact 3 bounds U17 at 21 of the 93 postconditions while operations with no body have no step. That bound is inferred, not measured. Choice 1 gives them a step in U18.

Dependencies:

- U14 branches from `TLA+` once PR #257 has merged.
- U15 needs U14, because the outcome that a CI job reads includes the scope that U14 states.
- U16 needs U15, because a partial pass needs its own exit status (rule 4 of `docs/proof-chain/tla-plugin-block-refusal.md`).
- U17 needs U16, because point 4 checks postconditions on the traces of the slices that point 3 introduces. U17 starts only when the corpus rerun at the U16 head keeps at least one operation with a body and a postcondition.
- U18 needs U16, because the frequency that orders it is measured on slices. U17 and U18 touch different files, but they land one after the other, like every unit.
- U13 is deferred. See its section.

### The form of each unit

Each unit below has the same items.

- **Need** and **Measure** come from the U12 review and from the facts above. They do not change during the unit.
- **Prototype questions** are what the prototype phase settles. The plan states no answer to them.
- **Leads from the review** keep the mechanisms and commit lists of the first version of this replan. They are hypotheses that the prototype tests, not instructions. The prototype keeps, changes or drops each lead, and its closing `replan` row says which. A number in a lead is inferred from the corpus of 2026-12-15, not measured.
- **Build phase** gives the weight. The prototype's closing edit writes the files, the commits with their checks, the result, and the unit, live, formal and perf checks under this item.

### U14 Every verdict states what it covers

- [x] Depends on: `origin/TLA+` after PR #257.
- [x] Need: a CI job that reads a pass knows what the pass covered. It knows which operations ran as actions, which ones the run left alone, which invariants and properties the run checked, and how many distinct states TLC explored. A run in which no step can fire is never a full pass (#256). The open class a issues of the plugin and its checks close: #239, #233 item 1, #238, #241, #213, #252 and #220 item 4. Evidence: corpus rows that exit 0 with no scope line, 0 of 44 at `17a919cb` (`docs/proof-chain/metrics/corpus.tsv`).
- [x] Measure: runs that exit 0 and state no scope, 3 of 44 today. Open class a issues, 8 today. The prototype sets the target. Evidence: 3 of 44 at `42d673c6` and 0 of 44 at `17a919cb`, in `corpus.tsv` before and after commit 17.
- [x] Prototype questions:
  1. What does a CI job need to read to know what a pass covered, and which of those facts does the plugin already hold at the end of a run?
  2. Does the scope reach the reader on the console, in a file, or in both? Does the reader still get it from a `use -q` run?
  3. What outcome does a run in which no step can fire get? How many corpus models end that way, and does a model that declares no step differ from one whose steps never fire?
  4. Which of #252 and #220 item 4 still reproduce at the head?
  5. For each other class a issue, does a test reproduce it on the parent, and what is the smallest change that closes it?
  6. Which columns does the corpus runner need to measure this unit's target?
- [x] Leads from the review, hypotheses that the prototype tests:
  - Files: `docs/proof-chain/metrics/corpus.py` and `corpus.tsv`, `plugins/TlaPlugin/src/**/shell/**`, `src/**/tlc/**`, `src/**/read/**`, `src/**/store/**`, `plugins/TlaPlugin/model/**` (a new refusal code is generated from the model), the matching tests, `.claude/skills/verify-tla-plugin/`, `.claude/skills/verify-tla-plugin-pipeline/`, `.claude/skills/verify-tla-plugin-steps/`.
  - Change: every pass prints one scope line: the actions of `Next`, the operations left alone, the invariants and properties checked, and TLC's distinct-state count. A run in which no step can fire is never a full pass (#256). Close the open class a issues: #239, #233 item 1, #238, #241, #213, #252 and #220 item 4.
  - Commits, each with its check:
    1. The corpus runner and its baseline. Check: the rerun gives 3 passes with 0 actions and 40 refusals, and ruff passes on the file.
    2. Test: a pass on `probe-constants.use` prints the scope line, and a copy with no settings step does not pass. Check: it fails on the parent, because no line is printed.
    3. Code: the scope line, the distinct-state count on both paths of `TlcRunner` (#239), and the outcome for a run with no step (now U14 question 3). Check: the test of commit 2 passes, and the drift check passes on the regenerated files.
    4. and 5. Test, then code: the atomic module is part of the `OUTPUT_MIXED` digest (#233, item 1).
    6. and 7. Test, then code: an `@tla` key on an element that the settings table does not name is refused (#238).
    8. The steps judge compares the `Assert` message (#241). Check: a judge given a wrong message fails.
    9. `ClaimHarness` counts a mutant that fails to build as an error, not a kill (#213). Check: a mutant planted with a syntax error is reported as an error.
    10. #252 and #220 item 4 are reproduced at the head. Each one that reproduces gets a test commit and a code commit. Each one that does not gets a commit that records the run and closes the issue.
    11. The corpus rerun.
  - Result: `corpus.tsv` has no row with exit 0 and no scope line.
  - Unit: the test targets of commits 2 to 10 pass.
  - Live: `Cars.use` with `objects="1"`, then `tla -check`. Pass: no exit 0 without a scope line, where the base exits 0 and prints nothing.
  - Formal: maintain `verify-tla-plugin-pipeline` with the scope promise. For every model with 0, 1 or 2 settings steps, 0 or 1 invariant and 0 or 1 operation left alone, the scope line names exactly the actions of `Next` and the invariants of the cfg, and its count equals TLC's. Broken variant: a `Reporter` that drops the last action name must fail.
  - Perf: none.
- [x] Prototype answers. The runs and their outputs are in `evidence/u14-proto/probes.md`, `corpus-base.tsv` and `corpus-all.tsv`.
  1. A CI job needs the actions of `Next`, the operations left alone, the `INVARIANT` and `PROPERTY` lines of the cfg, and TLC's distinct-state count. The plugin holds all four at the end of a run and prints none of them. `TlaCommand.run` has the `LoweredModel` and the `GeneratedSpec`, and `NoError.distinct` has the count. `Reporter.verdict` prints nothing for `NoError`. Measured: a patched `Reporter` printed the four facts from these objects on every probe.
  2. The console line reaches a run without `-q`. A `-q` run prints no line at all, for a pass or a refusal, and only its exit status reaches the reader. A file reaches both, but `SpecWriter.clear` left a stale `<Model>.scope` after a later refusal. Measured. U14 prints the console line. The file is U15's verdict file, which must be deleted on every refusal.
  3. A run whose distinct-state count equals its initial-state count is refused with `ONLY_INITIAL_STATES`, so that a `-q` run exits 2. On the corpus, 3 models end that way, all three because they declare no step (`Next == FALSE`). No corpus model has a step that never fires. On the probes, a model that declares no step and one whose steps never fire get the same outcome, and only the message tells them apart. TLC's action coverage gives the same outcome on every probe but `selfloop`, costs 35% more TLC time on 954,305 states, and is not used. Measured.
  4. #252: the quantifier over an undefined collection reproduces, as a refusal `TLC_OUTPUT_UNKNOWN ... 2111` where USE's `check` passes. The range `Set{1..undefined}` does not reproduce: USE and TLC agree. `ChoiceJudges.tlc` still reads before it waits, and `Ir.Invariant` still carries two Javadoc blocks (read). `ExprRefusalsTest` has no size entry left in `build/model.toml`, so it runs as `small` (read). #220 item 4 does not reproduce: a process creation through one call or two nested calls is refused with `LATE_PROCESS_CREATION`. Measured.
  5. #233 item 1 reproduces at the `TlcRunner` port: an edited `LockedAtomic.tla` with its header kept turns `NoError` into `PropertyViolated Refines` with no `OUTPUT_MIXED`. Through `tla -check`, `SpecWriter` writes the files just before TLC reads them (read). #238 reproduces on an attribute and an association. #239 does not reproduce as two meanings: both paths carry the initial-state count, and only the name `generated` is wrong. #241: 0 of the 2544 `error` cases of a full steps run meet a TLC `Assert` (measured), so the check can refuse an `Assert` for every `error` case. #213 item 3 reproduces by reading: 12 calls in `StepClaims` and `LivenessClaims` use `StepRun.verdict`, which returns empty on a refusal or a TLC failure, and the claim then reads as killed. The smallest change for each issue is its commit below.
  6. `corpus.tsv` needs the columns `model`, `steps`, `status`, `exit_q`, `codes`, `scope`, `actions`, `left_alone`, `invariants`, `properties`, `distinct` and `initial`. `scope` is `yes` when the transcript has the scope line.
- [x] Decisions, each with a `replan` row of 2026-12-16 in `decisions.tsv`:
  - Every `NoError` prints one line, `tla: scope actions=<names|none> left_alone=<Class::op,...|none> invariants=<names|none> properties=<names|none> distinct_states=<n> initial_states=<n>`. Names come from the `LoweredModel` and the cfg, never from TLC's output.
  - The shell refuses a run with distinct states equal to initial states, with the new code `ONLY_INITIAL_STATES`, and clears its spec files as for every refusal. `TlcRunner` does not refuse it, because the harness claims read its `NoError` with one state. Its message says whether `Next` declares no action.
  - The operations left alone are computed where `StateLowering` leaves them, and `LoweredModel` carries them. The init operation, procedures and queries are not left alone.
  - `OUTPUT_MIXED` compares the header digest with a SHA-256 of the bodies of the main module, the atomic module and the cfg. Comparing headers only misses a hand edit.
  - Each other lead is kept, changed or dropped as the commit list says. The `-coverage` lead is dropped, and the scope file moves to U15.
- [x] Claims: n-3 and n-4, in the tables below.

| New claim | Construct | Judge | Predicate | Broken variant |
| --- | --- | --- | --- | --- |
| n-3 | The scope line of `tla -check` on a pass | The generated `Next` and cfg, and TLC run alone on the same files | The line names exactly the actions of `Next`, the operations with no role, and the `INVARIANT` and `PROPERTY` lines of the cfg, and `distinct_states` equals TLC's count | A `Reporter` that drops the last action name |
| n-4 | A run whose distinct states equal its initial states | TLC's distinct and initial counts on the same files | The run prints `ONLY_INITIAL_STATES` and exits 2 under `-q`, and a run with more distinct states does not | A `TlaCommand` with the check removed |

| Unit | Claims |
| --- | --- |
| U14 (outside the claim harness) | n-3, n-4 |

`TlaCommandTest` and the formal skill `verify-tla-plugin-pipeline` judge n-3 and n-4, not the claim harness, whose mutations cannot plant a broken `Reporter` or `TlaCommand`. The gate line stays at live 72.

- [x] Targets in `corpus.tsv`, baseline measured at `42d673c6`, target measured on the prototype:

| Measure | Baseline | Target |
| --- | --- | --- |
| Rows with `exit_q` 0 and `scope` no | 3 of 44 | 0 of 44 |
| Rows with `exit_q` 0 and `distinct` equal to `initial` | 3 of 44 | 0 of 44 |
| Rows refused with `ONLY_INITIAL_STATES` | 0 | 3: `Cars.use`, `CallSequence.use`, `RecursiveOperations.use` |
| Other rows whose `status` or `codes` change | not applicable | 0 of 41 |
| Open class a issues of the plugin and its checks | 8 | 0 |

No corpus model can pass with an action before U16, so no row reaches `exit_q` 0 with `scope` yes. The probes of n-3 cover that case.
- [x] Issues taken in passing, because U14 already changes their code: #220 item 1, the empty `check` output, which the scope line of n-3 closes. #177, a steps chunk whose spec TLC cannot parse, in `steps_check.py` with #241 at commit 14. #224 item "any message" is set aside: it is the text of the several-match error of `any`, not a check of `steps_check.py`, so it stays open in #224. #240, a quantifier over a set that holds an undefined value, is not in the spec of `73a23166`. It moves to U18, where the quantifier lowering is taken again. Evidence: commit `38dafe3d` names the action of an unparsable chunk, and the scope line of `983ba30a` replaces the empty `check` output.
- [x] Build phase: High weight. Each commit runs only the targets it names, with `--config=ci`. Evidence: commits `052bd7ef` to `17a919cb`. Each commit ran the targets it names.
  1. `docs/proof-chain/metrics/corpus.py` and `corpus.tsv`, with the columns of question 6. Check: the run gives 3 rows `pass` with `exit_q` 0 and `scope` no, and 41 rows `refused`, as `corpus-base.tsv`. `ruff check` passes on the file.
  2. Refactor: rename `NoError.generated` to `initial` (#239). Check: `//plugins/TlaPlugin:it_TlcRunnerTest` and `//plugins/TlaPlugin:it_TlcRunnerStepsTest` pass.
  3. Model: add `ONLY_INITIAL_STATES` to `plugins/TlaPlugin/model/tla-plugin.use` and regenerate `RefusalCode`. Check: `//plugins/TlaPlugin:unit_DriftTest` passes.
  4. Test: the probes `fire`, `nostep`, `neverfire` and `selfloop` of `evidence/u14-proto/probes.md` as test models. `fire` and `neverfire` print the scope line of the decision, and `nostep` and `selfloop` print `ONLY_INITIAL_STATES`. Check: `//plugins/TlaPlugin:it_TlaCommandTest` fails on the parent, because no scope line is printed and `nostep` passes.
  5. Code: `LoweredModel` carries the operations left alone, `Reporter` prints the scope line, and `TlaCommand` refuses a `NoError` with `ONLY_INITIAL_STATES` (#256). `TlcRunner` still returns the verdict as TLC gives it, so the claims that expect `NoError` with one state keep their meaning. Check: `it_TlaCommandTest`, `it_TlcRunnerTest`, `it_StepsShellTest` and `it_LivenessShellTest` pass.
  6. Test: an edited atomic module, and an edited main module, each with its header kept, are refused with `OUTPUT_MIXED` (#233 item 1). Check: `it_TlcRunnerTest` fails on the parent with a `PropertyViolated` verdict.
  7. Code: `TlcRunner` compares the header digest with the digest of the bodies. Check: `it_TlcRunnerTest` and `it_SpecWriterTest` pass.
  8. Test: `@tla(fair="weak")` on an attribute, a precondition, a postcondition, an association, an association end and an enumeration is refused with `SETTING_WRONG_ELEMENT` and the element as site (#238). Check: `it_SettingsParserTest` fails on the parent for the attribute and the association.
  9. Code: `SettingsParser` visits those elements. Check: `it_SettingsParserTest` passes, and `corpus.py` gives the rows of `corpus-base.tsv`.
  10. Test: `self.s->forAll(x | x > 0) or true` with `s` undefined passes, as USE's `check` does (#252). Check: `it_ExprClaimsTest` fails on the parent with `TLC_OUTPUT_UNKNOWN`.
  11. Code: `Emitter` writes a quantifier over a collection that can be undefined as `IF set = Undef THEN Undef ELSE ...`, as `AnyOf` does. Check: `it_ExprClaimsTest` and `it_ExprRefusalsTest` pass.
  12. Test: `StepClaims` and `LivenessClaims` report a mutant whose TLC run fails as an error, not a kill (#213 item 3). Check: the new test fails on the parent.
  13. Code: those claims call `StepRun.checked`, `StepRun.verdict` is deleted, and `ClaimHarness` counts an exception in a mutant run as an error. Check: `it_StepClaimsTest`, `it_LivenessClaimsTest` and the test of commit 12 pass.
  14. `steps_check.py` refuses a TLC `Assert` for a USE `error` case, and `make-broken-jar.sh` gains the variant that the issue names (#241). Check: the broken jar fails with `--limit 40`, and the real jar passes with `--limit 40`.
  15. Test: the two `LATE_PROCESS_CREATION` probes of #220 item 4 as refusal cases. Check: `it_ProcedureRefusalsTest` passes on the parent, which records that the item does not reproduce.
  16. Skills: the scope promise in `verify-tla-plugin-pipeline`, the journeys of `verify-tla-plugin` that a scope line changes, the quantifier in the scope of `verify-tla-plugin-expr`, and `ci/verification-sync.sh`. Check: each skill passes on the head and fails on its broken variant.
  17. The corpus rerun. Check: `corpus.tsv` meets every target above.
  - The other items of #252 (the `ChoiceJudges` timeout, the edit race of the skills suite, the Javadoc and `ReferenceEquality` findings) are not class a. The closing comment of #252 links a new issue that holds them.
  - Unit: the targets of commits 2 to 15 pass.
  - Live: `Cars.use` with `objects="1"`, then `tla -check`. Pass: `ONLY_INITIAL_STATES`, the scope line, and exit 2 under `-q`, where the base prints nothing and exits 0. Then `fire`: the scope line and exit 0.
  - Formal: `verify-tla-plugin-pipeline` judges n-3 and n-4 for every model with 0, 1 or 2 settings steps, a step enabled or not, 0 or 1 invariant and 0 or 1 operation left alone. Broken variants: a `Reporter` that drops the last action name, and a `TlaCommand` without the `ONLY_INITIAL_STATES` check. Each must fail.
  - Perf: none. The TLC command line does not change.

### U15 One exit status per outcome, and a verdict file

- [x] Depends on: U14.
- [x] Need: a CI job tells each outcome of the plugin apart from the exit status alone, and reads the same outcome from a file, with no console text. The outcomes are those at the U14 head and the partial pass that U16 adds. The open issues on outcome reports close: #209 on the TLC timeout and #206 on the names that `PROPERTY_VIOLATED` prints.
- [x] Measure: runs whose outcome a CI job reads with no console text, 0 of 44 today. Outcomes that share an exit status, 2 today. The prototype sets the target.
- [x] Prototype questions:
  1. Which exit status does each outcome get? Which statuses do `use -q` and common CI runners already give a meaning?
  2. Can the plugin set the exit status of a `use -q` run with no change to USE? If USE must change, what is the smallest change that stays compatible with `develop`?
  3. What format, name and place does the verdict file take, so that a CI job reads it with standard tools? What does the file hold on a refusal?
  4. Does a refused run still leave no `.tla` or `.cfg` file once it writes a verdict file?
  5. Does an explicit `exit` after a clean run exit 0 today (#232), and does the chosen exit status need #232 fixed? Choice 3 gives the rule that turns the answer into the decision.
  6. How does the TLC timeout fail today (#209), and how does a CI job set its bound?
- [x] Leads from the review, hypotheses that the prototype tested. The prototype keeps the USE status API, the fix of #232, the verdict file next to the spec, the timeout option and the #206 fix, in the form that the decisions below give. "The most severe status" becomes the largest status, so USE holds no table of the plugin's outcomes. The commit list under "Build phase" replaces the lead's list.
- [x] Prototype answers. The throwaway code was a patched copy of `TlaCommand`, `Reporter`, `TlcRunner`, `Log` and `Shell`, built into two scratch USE homes: variant A, the plugin alone, and variant B, the plugin with a USE status API. Each probe ran through the real shell, with and without `-q`, with and without an explicit `exit`, and with a failing USE command after or before `tla -check`. The probes are `u14-fire.use`, `u14-nostep.use`, `u14-neverfire.use`, `s5-s5-deadlock.use` and five small models: an invariant made false, three `eventually` properties, a failed `assert`, a `Real` attribute and a counter with no bound.
  1. Under `-q` at `82b59eb9`, a pass exits 0. A refusal, `ONLY_INITIAL_STATES`, an invariant violation, a property violation, a deadlock and an evaluation error all exit 2, the status of any USE error. Without `-q`, every run exits 0. Measured. USE already uses 0 (clean, final `check` passed), 1 (final `check` failed, or the model does not load) and 2 (an error was logged). The JVM exits 1 on an uncaught exception. GNU `timeout` exits 124, and a killed process exits 137 or 143. TLC itself exits 10 for a false assumption, 11 for a deadlock, 12 for an invariant, 13 for a temporal property, 14 for a failed `Assert`, 150 for a parse error and 255 for a division by zero. Measured on the pinned jar. The table under "Decisions" takes TLC's statuses for the five verdicts that TLC reports, and 3 to 5 for the plugin's own outcomes.
  2. Variant A sets the status with no USE change: a shutdown hook calls `Runtime.halt` with the outcome's status. It gives every outcome its status, but it hides USE's own errors. A pass followed by `!create x : NoSuchClass` exits 0, where the head exits 2. A USE error before a pass also exits 0. That is a wrong answer in silence, so variant A is rejected. Variant B adds `Log.error(String, int)`. The exit status of a `-q` run is 2 when an error with no status was logged, else the largest status reported, else 1 when the final check failed, else 0. `Log.error(String)` keeps its meaning, so every caller from `develop` keeps its status. Variant B gives every outcome its status and keeps 2 for the failing USE command, before and after `tla -check`. Measured. `//use-gui:it_ShellIT` passes at the head, so its exit cases stay the reference for the statuses that do not change. Measured.
  3. The file is `tla-verdict.json` in the output folder of `tla`. The plugin deletes it when the command starts, and writes it through a temporary file and an atomic move. `jq -r .outcome` and Python's `json.load` read it. Its first line has no generated header, so `SpecWriter.clear` never deletes it. It holds `schema`, `model`, `outcome` and `exit_status`. A pass adds `distinct_states`, `initial_states` and `actions`. A violation adds `violated`, a list of names, and `steps`. An evaluation error adds `message`. A refusal and a timeout add `refusals`, a list of `code`, `site` and `message`. Measured on every probe. When the output folder cannot be written, the run exits 4 with `OUTPUT_UNWRITABLE` and writes no file. A usage error names no folder, so it writes no file either. In both cases the exit status alone gives the outcome. Measured.
  4. Yes. `u14-nostep.use`, the `Real` model and the counter with no bound each leave `tla-verdict.json` and no `.tla` or `.cfg` file, so claim b-7 still holds. Measured.
  5. No. At `82b59eb9`, the pass with an explicit `exit` exits 1 under `-q`, and 0 without the `exit` line (#232). Variant B with its `exit` fix exits 0. The same build with the fix turned off exits 1. Measured. By the rule of choice 3, #232 blocks U15's need. Its fix enters U15, and U15 takes Full USE weight. #224 item 1 is the same defect, with a script that holds only `exit`.
  6. At the head the timeout never fires, because `TlcRunner` reads the whole output before it waits. With a 5 s bound on the counter with no bound, the run printed no verdict and wrote no file until an outer `timeout 45` killed it at 45 s. Measured on a variant that keeps the head's `TlcRunner`. With TLC's output read on another thread and a wait with the bound, the run ends in 5.7 s with `TLC_TIMEOUT`, exit 5 and no TLC process left. Measured. A CI job sets the bound with `tla -check -timeout <seconds>`. The default stays 600 s.
  - On the corpus, variant B gives 44 of 44 rows a verdict file whose `exit_status` equals the `-q` exit status. Every column of `corpus.tsv` other than `exit_q` stays the same. Measured.
- [x] Decisions, each with a `replan` row of 2026-12-17 in `decisions.tsv`:
  - Each outcome has the `-q` exit status of the table below. A run without `-q` keeps exit 0, as USE does today.

| Status | Outcome | `outcome` in the verdict file |
| --- | --- | --- |
| 0 | Pass: TLC found no error, and distinct states exceed initial states | `pass` |
| 1 | USE's final `check` failed, and nothing else was reported. Unchanged | none |
| 2 | An error with no status: a USE error, or the plugin's `INTERNAL_ERROR`. Unchanged | `internal_error` |
| 3 | Partial pass, reserved for U16. Rule 6 of `docs/proof-chain/tla-plugin-block-refusal.md` makes it non-zero | `partial_pass` |
| 4 | Refused, by any refusal code but `TLC_TIMEOUT`, `ONLY_INITIAL_STATES` included | `refused` |
| 5 | `TLC_TIMEOUT` | `timeout` |
| 10 | `ASSUMPTION_FALSE` | `assumption_false` |
| 11 | `DEADLOCK` | `deadlock` |
| 12 | `INVARIANT_VIOLATED` | `invariant_violated` |
| 13 | `PROPERTY_VIOLATED` | `property_violated` |
| 14 | `EVALUATION_ERROR` | `evaluation_error` |

  - USE gains `Log.error(String message, int status)` for a status from 3 to 125. Under `-q`, the shell exits 2 when an error with no status was logged, else with the largest status reported, else 1 when the final check failed, else 0. So a violation outranks a timeout, a timeout outranks a refusal, and a refusal outranks a partial pass. An explicit `exit`, `q` or `quit` under `-q` runs the final check that the end of the script runs (#232).
  - The plugin's timeout is 5, not 124, so a CI job tells the plugin's bound from an outer `timeout` by the status alone.
  - The self-model holds the outcome table. The build generates the plugin's outcome type from it, as it generates `RefusalCode`. The `store` component writes the verdict file, because it is the component that writes files.
  - `PropertyViolated` carries a list of names, parsed from TLC's line `A, B, and C were violated` (#206). The console line joins them with `, `.
  - `GeneratedSpec` carries the action names that `TlaGenerator` writes into `Next`. The scope line and the verdict file read them there, and `Reporter.actions` is deleted (#268 item 6). The verdict file is a second reader of these names, and a second parse of the generated text would copy the fragile path.
- [x] Claims: n-5, n-6 and n-7, in the tables below.

| New claim | Construct | Judge | Predicate | Broken variant |
| --- | --- | --- | --- | --- |
| n-5 | The exit status of `use -q` | A Python model of the status rule, over every script of at most three events from this set: an error with no status, an error with status 3, 4, 5 or 12, a failed final check, and an explicit `exit` | The shell's exit status equals the model's on every script, and every exit case of `it_ShellIT` keeps its status | A `Shell` that keeps the last status reported instead of the largest |
| n-6 | The status and the verdict file of each outcome of `tla -check` | TLC run alone on the same files, and the refusal lines of the transcript | The `-q` exit status is the status of the outcome table. `tla-verdict.json` names the same outcome and status, and `violated` lists TLC's names. A refused run leaves no `.tla` or `.cfg` file | A writer that records a violation as a pass |
| n-7 | The TLC timeout | The wall clock and the process table | With `-timeout 5` on a spec with no bound, the run ends within 10 s with `TLC_TIMEOUT`, exit 5 and no TLC process left | The head's `TlcRunner`, which reads TLC's output before it waits |

| Unit | Claims |
| --- | --- |
| U15 (outside the claim harness) | n-5, n-6, n-7 |

`ShellIT` and a new formal skill judge n-5. `TlaCommandTest`, `TlcRunnerTest` and `verify-tla-plugin-pipeline` judge n-6 and n-7. The claim harness's mutations cannot plant a broken `Shell`, writer or runner, so the gate line stays at live 72.

- [x] Targets in `corpus.tsv`. The baseline was measured at `82b59eb9`, and the target on variant B. Commit 1 adds the columns `verdict`, `verdict_exit` and `readable`. `readable` is `yes` when `tla-verdict.json` exists and its `exit_status` equals `exit_q`.

| Measure | Baseline | Target |
| --- | --- | --- |
| Rows with `readable` yes | 0 of 44 | 44 of 44 |
| Plugin outcomes that share an exit status | 7 share 2: a refusal, an invariant, a property, a deadlock and an evaluation error (measured), and a false assumption and an internal error (read, `Reporter`). The timeout gives no status | 0. By decision, `internal_error` shares 2 with USE's own errors |
| Rows with `exit_q` 4 and `verdict` `refused` | 0 of 44 | 44 of 44 |
| Rows whose `codes` change | not applicable | 0 of 44 |

No corpus model reaches TLC before U16, so the corpus moves only refusals. The probes of n-6 and n-7 cover every other outcome.
- [x] Issues taken in passing:
  - #232: taken, by question 5.
  - #224 item 1: taken with #232, because it is the same defect.
  - #27: set aside. It is about runs without `-q`, which the CI contract of U15 does not use. Under `-q`, a failed statement already exits 2: `!create x : NoSuchClass` before `tla -check` exits 2 (measured). The issue stays open.
  - #18, its exit part: set aside, because it holds at the head. `it_ShellIT` passes with its case "suite with a test that ends in error exits 2" and the `opexit` cases (measured). The build records this on #18. The other items of #18 do not concern the exit status, and they stay open.
  - #254, the unused limit codes: taken. `POWERSET_LIMIT` and `FUNCTIONS_LIMIT` are never raised: no code outside the self-model and `RefusalCode` names them (read). The outcome table names only outcomes that occur, so commit 3 removes them. #254, the no-domain message: set aside. It is the text of a refusal, and its outcome and status do not change.
  - #230 item 2, the cut refusal text in `process_check.py`: set aside. The check reads only the first message and is correct today (read, lines 235 and 521). A fix would rerun `verify-tla-plugin-process`, and U15 changes none of the code that skill covers.
  - #268 item 6: taken, see "Decisions".
  - #268 item 7, an action that is never enabled and is listed as covered: set aside to U16. `u14-neverfire.use` still passes with exit 0 (measured). The fix needs TLC's action coverage or the action-labelled state dump. U14 measured 35% more TLC time for coverage, and U16's replay judge reads the labelled dump anyway. The outcome of such a run is a partial pass, whose status 3 U15 reserves.
- [x] Build phase: Full USE weight, because commit 2 changes USE. Each commit runs only the targets it names, with `--config=ci`.
  1. `corpus.py` gains the columns `verdict`, `verdict_exit` and `readable`. Check: the rerun gives 44 rows `refused` with `exit_q` 2 and `readable` no, and `ruff check` passes on the file.
  2. USE test, then USE code, as two commits under `playbooks/use-change.md`. The test adds exit cases to `ShellIT`: a pass with an explicit `exit` exits 0, `Log.error(msg, 4)` then `Log.error(msg, 12)` exits 12, an error with no status after a status exits 2, and a status with a failed check exits the status. The code adds `Log.error(String, int)` and changes `Shell.cmdExit` and the `exit` command. Check: `//use-gui:it_ShellIT` fails on the parent with exit 1 for the `exit` case, then passes with every older case unchanged.
  3. Model: add the outcome table and the store port that writes the verdict file to `plugins/TlaPlugin/model/tla-plugin.use`, and remove the two unused limit codes (#254). Regenerate the outcome type, `RefusalCode` and the port signatures. Check: `//plugins/TlaPlugin:unit_DriftTest` passes.
  4. Refactor: `GeneratedSpec` carries the action names, and `Reporter.actions` is deleted (#268 item 6). Check: `//plugins/TlaPlugin:it_TlaCommandTest` passes with the same scope lines.
  5. Test: the probes of the prototype become test models. Under `-q`, each gives the status of the outcome table and a `tla-verdict.json` with the same outcome. A stale file is replaced, and a refused run leaves no `.tla` or `.cfg` file. The three-property model lists three names (#206). Check: `it_TlaCommandTest` fails on the parent, because every outcome but the pass exits 2 and no file is written.
  6. Code: `SpecWriter` writes and deletes the verdict file, `Reporter` reports each outcome with its status, `TlaCommand` records the outcome, and `TlcRunner` parses the names of `PropertyViolated` as a list. Check: `it_TlaCommandTest`, `it_TlcRunnerTest`, `it_SpecWriterTest`, `it_LivenessShellTest` and `it_StepsShellTest` pass. A test parses the file with Jackson, which only the tests depend on.
  7. Test: with `-timeout 5`, a spec with no bound ends with `TLC_TIMEOUT` within 10 s, and no TLC process is left (#209). Check: `it_TlcRunnerTest` fails on the parent at its 15 s limit.
  8. Code: `TlcRunner` reads TLC's output on another thread, waits with the bound, and destroys the process and its descendants. `tla` takes `-timeout <seconds>`. Check: `it_TlcRunnerTest` and `it_TlaCommandTest` pass.
  9. Skills. Create a formal skill for n-5 with pstack `create-formal-verification-skill`, and add a `verify-use` journey for the `-q` statuses and the `exit` case. Maintain `verify-tla-plugin-pipeline` with the outcome table of n-6 and the timeout of n-7. Update the `verify-tla-plugin` journeys whose `-q` status changes, `pipeline_check.py`, which expects 2 for a refusal, and `ci/verification-sync.sh`. Check: each skill passes on the head and fails on its broken variant.
  10. The corpus rerun, and a comment on #18 that records the `ShellIT` run. Check: `corpus.tsv` meets every target above.
  - Unit: the targets of commits 2 to 8 pass.
  - Live: under `use -q`, `u14-fire.use`, the invariant probe and the `Real` probe exit 0, 12 and 4, and each `tla-verdict.json` names the same status. The head gives 0, 2 and 2, and writes no file.
  - Formal: the new skill judges n-5 over every script of its scope. Broken variant: a `Shell` that keeps the last status. `verify-tla-plugin-pipeline` judges n-6 and n-7 for every outcome of the table but the partial pass. Broken variants: a writer that records a violation as a pass, and the head's `TlcRunner`. Each must fail.
  - Perf: with `-timeout 5`, the run ends within 10 s. The TLC command line does not change.

### U16 A slice instead of a whole-model refusal

- [x] Depends on: U15.
- [x] Need: a model with a construct that the plugin cannot translate still gets a verdict on the part that the plugin translates. The verdict names each element that it left out and why, and no element leaves in silence. USE confirms that each trace that TLC explores on that part is a run of the full model. `docs/proof-chain/tla-plugin-block-refusal.md` states the rules that every slice keeps.
- [x] Measure: examples refused whole, 40 of 43 today. The self-model, refused whole today. Disagreements between TLC and USE on a slice, none measured because no slice exists. The prototype sets the target.
- [x] Prototype questions:
  1. Which kinds of element can leave a slice, among operations, invariants, classes, attributes and associations? Which choice frees the most corpus examples while every rule of `tla-plugin-block-refusal.md` holds?
  2. What does a removed element take with it, and how does the plugin find what depends on it?
  3. Which stage decides the slice? Compare at least two stages on the corpus, and check that the objection of `shape.md` to a partial spec falls, as fact 5 infers.
  4. What happens when a removed element is part of the initial state?
  5. How does the slice reach the reader, and how does a project state the slice that it expects?
  6. How does a judge check that each TLC trace of a slice is a run that USE accepts on the full model? Compare a replay of TLC's state graph with a replay of counterexample traces alone, and measure the cost of each on the corpus.
- [x] Hypotheses that the prototype tested. The prototype keeps the category table, the transitive removal, the "not checked" status of postconditions and the judge by replay. It changes the lead on `Init`: a statement of the init operation that writes only removed state is dropped, and the run is refused only when a kept statement reads removed state. It drops the live check on `Graph.use`. That model has no operation with a body, so its slice checks the initial state only and stays refused by `ONLY_INITIAL_STATES`. It drops the result "at most 28 examples refused whole", which counted refusals before TLC only. The commit list under "Build phase" replaces the lead's list.
- [x] Prototype answers. The throwaway code was a patched `Lowering` that slices the lowered model after `StateLowering` from the sites of the refusals, in two modes: with the transitive removal and with direct removal only. It was built into a scratch USE home and run through the real shell on the 44 corpus models, the self-model, `u14-neverfire.use` and a probe `Slice.use`. The probe has one class with an Integer and a Real attribute, a step that reads only the Integer, a step guarded by the Real, a step that writes the Real, and one invariant on each attribute. A throwaway judge replays each edge of TLC's labelled state graph in USE on the full model.
  1. Every kind can leave a slice. Each refusal names one element: a model-level type, a class, an attribute `C::a`, an association, an operation `C::op` or an invariant `C::inv`. Read, the `refuse` calls of `StateLowering`, `ExprLowering` and `BodyLowering`. With every kind removable, 37 of the 44 rows reach TLC, against 3 at the head. The other 7 slices hold no class. Postconditions alone would free the 7 rows that `POSTCONDITION` alone blocks, and each of them still checks only its initial state. No corpus row keeps an action. Every corpus step is refused by "a parameter of a settings step with no domain", as in `birth(aName:String, aGender:Gender)` of `civstat.use` and `hire(w : Worker)` of `projectworld.use`, or sits in a removed class, as in `CoffeeDispenser.use` with its state machine. So 36 rows end with `ONLY_INITIAL_STATES`, as the 3 accepted rows did at the head. Measured.
  2. A removed class takes its pool, its attributes, its operations, its invariants and each association with an end on it. A removed attribute, association, operation or query takes every kept action, invariant, query and attribute init that reads or writes it, to a fixpoint. On the corpus, the 1,484 refusals remove 1,333 named elements and 383 classes, and the walk removes 513 more elements that the lowering did not refuse. With direct removal only, 7 rows end with `TLC_OUTPUT_UNKNOWN`: `tollcoll`, `Tree`, `bart`, `percom`, `train`, `zug` and `projectworld`. Their specs still name removed variables. Measured. So the lowering alone does not find dependents, and the slicer needs an explicit walk over the references of the lowered model.
  3. The slice is decided after `StateLowering`, in the read component, from the refusals and the lowered model. A stage inside `StateLowering` sees each element once, before the elements that read it, so it needs the same walk afterwards for the 513 dependents of answer 2. A stage in the core carries refusals across the read-to-core port. Both are rejected. `Refused` keeps its meaning, "never a partial value". A slice is an `Ok` whose `LoweredModel` carries the status of every element. The objection of `shape.md`, "a spec without one step is a warning followed by a result", falls, because the U14 scope line and the U15 status 3 state the slice before any result. Measured for the stage, read for the objection.
  4. In the self-model, the init operation `Plugin::build` writes removed attributes. Refusing the run gives `VACUOUS_RUN` for the self-model. Dropping the 12 top-level statements that only write removed state keeps a slice of 8 classes, 4 actions and 6 invariants. A kept statement that still reads removed state empties the slice. Measured. The slice then reaches TLC and stops at a pool assertion: `Plugin::build` creates 68 `Refusal` objects, and the setting says `objects="66"`. With 68, the run ends with `ONLY_INITIAL_STATES`, because the 4 kept actions wait for `Run::start`, which is removed. Measured. A slice with no class, and a model with no class at the head, give `INTERNAL_ERROR` "a model without a pooled class lands in U3" with exit 2. Measured.
  5. The scope line and `tla-verdict.json` carry the slice: each removed or omitted element with its kind, its status and the code that caused it. A project states the slice that it expects with `tla -check -expect <file>`, one element per line, in the format of the verdict file's list. A file keeps the model free of plugin bookkeeping, and the 383 classes and 1,333 elements removed on the corpus make a model setting impractical. Inferred from the counts above.
  6. The graph replay rebuilds each source state in USE by a shortest path from the initial state after `reset`, runs the edge's action, and compares the kept attributes with TLC's target state. On `Slice.use`, the 4 edges replay in 0.7 s of USE time with no disagreement. A slicer error of category 4 drops the guard of the Real step. USE then refuses the step at edge 2 with "1 precondition in operation call `Counter::boost(self:Counter_1)` does not hold", and the judge reports 6 disagreements. Measured. A replay of counterexample traces alone confirms nothing on a pass, because a pass has no trace. On the corpus, every slice has at most 1 distinct state, so the graph replay costs at most one edge per row. Measured. The same labelled graph shows the actions that label no edge. In `u14-neverfire.use`, `Counter_tick` labels none of the 1 edge. Measured.
  - Error Prone and NullAway on the plugin's main sources: NullAway 0.12.10 with `AnnotatedPackages=org.tzi.use.tla` reports 51 findings. All disabled Error Prone checks report 278, mostly style: `UnnecessarilyFullyQualified` 87, `Var` 77 and `ImmutableMemberCollection` 42. Measured.
- [x] Decisions, each with a `replan` row of 2026-12-18 in `decisions.tsv`:
  - A new component `slice`, package `org.tzi.use.tla.read.slice`, decides the slice after `StateLowering`. Its `may_use` is the api only, and `read` calls it through the port `Slicer`. It gives each element of the model one status. `translated`. `omitted`, with `not_checked` for inactive, negated and existential invariants, `dead_declaration` for a type that no kept element reads, or `not_run` for an operation with a SOIL body that no kept action, process, init or formula reaches. `removed`, with the code that caused it, or with `depends` and the removed element that it reads. One table row per refusal code gives its category. A code with no row refuses the whole model, as today, by rule 5.
  - A postcondition is category 3. `POSTCONDITION` removes its operation, and the operation's dependents follow. USE fails and undoes a call whose postcondition is false, so dropping the postcondition adds behaviors. U17 checks postconditions on TLC's traces and may restore those operations.
  - On a slice that removed an action, a process or a procedure, a `Deadlock` becomes the refusal `DEADLOCK_ON_SLICE` and a `PropertyViolated` becomes the refusal `PROPERTY_ON_SLICE`. Each names the removed steps and exits 4. An invariant violation stays a violation.
  - Every `Ok` of `ModelReader` prints the slice line and writes `slice` to the verdict file, with or without `-check`. `tla <outDir>` on a slice that is not whole gives the outcome `generated_partial`, status 3. The header comment of the generated `.tla` lists the removed and omitted elements.
  - The walk reads an explicit reference set of each lowered element: types, classes, attributes, associations, operations and queries. It covers actions, processes, procedures, invariants, queries and attributes. A temporal property, a state reduction or a refinement map that reads a removed element refuses the whole model with `SETTING_READS_REMOVED`. The walk never reads text.
  - The init operation is projected. A top-level statement that writes only removed state is dropped, and its status is reported. The new refusal `EMPTY_SLICE`, exit 4, names its reason: a kept statement or init `await` that reads or writes removed state (`INIT_USES_REMOVED`), a removed init operation, or a slice with no class. The writes of a call are the callee's transitive writes. `ModelAnalysis` no longer throws on a model with no class.
  - A run is a partial pass, outcome `partial_pass` and status 3, when its slice is smaller than the model or when an action labels no edge of TLC's graph. TLC writes the labelled graph with `-dump dot,actionlabels` on every `-check` run, and the plugin counts the edges of each action. This takes #268 item 7. A run whose kept actions all label no edge stays `ONLY_INITIAL_STATES`.
  - `tla -check -expect <file>` turns a partial pass into a pass, status 0, when every removed, omitted and never-enabled element is in the file. Any other element keeps the partial pass, and the run names that element. An element of the file that is now translated is named, and it does not fail the run.
  - The judge is the formal skill `verify-tla-plugin-slice`. It replays every edge of TLC's labelled graph in USE on the full model, with `reset` and a shortest path, never `undo`. A replay inside `tla -check` moves to U17, which needs one for postconditions.
  - NullAway runs at `ERROR` on the new package that holds the slicer, with no finding at birth. The 51 findings of the head go to an issue. The other disabled Error Prone checks stay off, because their findings are style.
  - The self-model's `Refusal` pool becomes `objects="68"`, the number of `Refusal` objects that `Plugin::build` creates.
- [x] Claims: n-8 to n-11, in the tables below.

| New claim | Construct | Judge | Predicate | Broken variant |
| --- | --- | --- | --- | --- |
| n-8 | The slice is included in the full model | `verify-tla-plugin-slice`: each edge of TLC's labelled graph of the slice, replayed in USE on the full model | USE accepts the call of every edge and reaches the kept values of TLC's target state, on every corpus row and on every model of a family over one class with an Integer and a Real attribute | A slicer that drops a refused precondition and keeps its operation |
| n-9 | Every element of the model has one status | The elements that USE's `info model` lists | Each element appears once in `tla-verdict.json`, as `translated`, `omitted` or `removed`. Each dependent of a removed element is `removed` with `depends`. A code with no table row refuses the model | A slicer that keeps an invariant that reads a removed attribute |
| n-10 | Partial pass and expected slice | The transcript, the exit status and the verdict file | A run on a smaller slice, or with an action that labels no edge, exits 3 with `partial_pass`. With `-expect` naming every removed, omitted and never-enabled element, it exits 0. `u14-neverfire.use` exits 3 and names `Counter::tick`. `tla <outDir>` on a smaller slice exits 3 with `generated_partial`. A deadlock or a violated property on a slice with a removed step exits 4 with `DEADLOCK_ON_SLICE` or `PROPERTY_ON_SLICE` | A reporter that gives status 0 to a partial pass |
| n-11 | An empty slice is refused | The transcript and the exit status | A slice with no class, a removed init operation, or a kept init statement that reads removed state exits 4 with `EMPTY_SLICE` and its reason, and leaves no `.tla` or `.cfg` file. A model with no class gives no `INTERNAL_ERROR` | The head's `ModelAnalysis`, which throws on a model with no class |

| Unit | Claims |
| --- | --- |
| U16 (outside the claim harness) | n-8, n-9, n-10, n-11 |

`verify-tla-plugin-slice` judges n-8 and n-9. `SlicerTest`, `TlaCommandTest` and `verify-tla-plugin-pipeline` judge n-9 to n-11. The claim harness's mutations cannot plant a broken slicer, so the gate line stays at live 72.

- [x] Targets in `corpus.tsv`. The baseline was measured at `afae7a09`, and the target on the prototype. Commit 9 adds the columns `reached_tlc`, `removed`, `omitted`, `never_enabled` and `disagreements`.

| Measure | Baseline | Target |
| --- | --- | --- |
| Rows refused before TLC | 41 of 44 | 7 of 44, each with `EMPTY_SLICE` |
| Rows that reach TLC on the model or a slice | 3 of 44 | 37 of 44, the self-model included |
| Rows with `INTERNAL_ERROR` | 0 of 44 | 0 of 44 |
| Rows whose elements all have a status in the verdict file | 0 of 44 | 44 of 44 |
| Edges of a slice that USE refuses or ends in another state | not measurable | 0 on every row, and more than 0 on the broken variant of n-8 |
| Corpus actions that label an edge | 0 | 0. No corpus step survives, because their parameters have no domain. U17's start condition does not hold at the U16 head |

- [x] Issues taken in passing:
  - #268 item 7: taken. The labelled graph that the judge reads gives the edges of each action, and a never-enabled action makes the run a partial pass, status 3.
  - #28: set aside. The judge compares attribute values and precondition acceptance through queries and never runs `check`.
  - #29: set aside. An init or derive exception gives USE an undefined value where TLC has a value. The judge reports that as a disagreement, not in silence. Inferred.
  - #54: set aside. The judge's family stays within `0..5`, far from the 32-bit bound. A wrap shows as a disagreement. Inferred.
  - #218 and #47: set aside. The replay rebuilds each state with `reset` and a path from the initial state, and never calls `undo` or `step`. Measured on the probe.
  - NullAway and the other Error Prone checks: NullAway taken for the new package only, see "Decisions".
  - #272: none taken. The slice needs none of its items.
- [x] Build phase: High weight, because no commit changes USE. Each commit runs only the targets it names, with `--config=ci`.
  1. Shape amendment in `p2p/tla-plugin/shape.md`: the `Slicer` stage, the element statuses, the category table with one row per refusal code, `EMPTY_SLICE`, the `partial_pass` outcome and `-expect`. Check: every blocking finding on the design is fixed in the same commit.
  2. Model: the self-model gains the `slice` component, with package `org.tzi.use.tla.read.slice`, no `mayUse`, no effect and the port `Slicer` that `read` uses. The `Component` pool becomes 7 and the `Port` pool 8. `R2_OnlyShellUsesPorts` allows `read` to use `Slicer`, and `R7_PureCoreAndApi` covers `slice`. The model also gains the codes `EMPTY_SLICE`, `SETTING_READS_REMOVED`, `DEADLOCK_ON_SLICE` and `PROPERTY_ON_SLICE`, the outcome `generated_partial`, the producer of `partial_pass`, and `objects="68"` on `Refusal`. R5 of `ArchitectureRules` takes exact packages. Regenerate `RefusalCode`, the outcome type, `components.tsv` and the port signatures. Check: `//plugins/TlaPlugin:unit_DriftTest` and `verify-tla-plugin-model` pass.
  3. Test: `SlicerTest` on lowered models covers each category of the table, a postcondition that removes its operation, the transitive removal through processes and procedures, `not_run`, `SETTING_READS_REMOVED`, a code with no row, the init projection with calls and an init `await`, and the three reasons of `EMPTY_SLICE`. Check: it fails on the parent, because nothing slices.
  4. Code: `Slicer` in `org.tzi.use.tla.read.slice` with the reference sets of the lowered elements, `EMPTY_SLICE`, and `ModelAnalysis` without the throw. NullAway at `ERROR` on the slicer's package. Check: `SlicerTest` and `it_TlaCommandTest` pass.
  5. Test: `it_TlaCommandTest` and `it_TlcRunnerTest` gain the partial pass on `u16-slice.use`, the never-enabled action of `u14-neverfire.use`, `-expect` matched, unmatched and with a translated element, `generated_partial`, `DEADLOCK_ON_SLICE` and `PROPERTY_ON_SLICE`. `coverage.tsv` moves b-15, b-16, b-39, b-41, b-46, b-47, a-21 to a-23 and b-62 to the predicate `Removed(code, element)`. Check: they fail on the parent with exit 0 or 4 where 3 is expected.
  6. Code: `TlcRunner` dumps the labelled graph and counts the edges of each action. `Reporter` and `SpecWriter` write the slice and `partial_pass`. `tla` takes `-expect <file>`. Check: the tests of commit 5, `it_SpecWriterTest`, `it_LivenessShellTest` and `it_StepsShellTest` pass.
  7. Skill: create `verify-tla-plugin-slice` with pstack `create-formal-verification-skill`, for n-8 and n-9, over the corpus and the family of `u16-slice.use`. Check: it passes on the head and fails on the broken variants of n-8 and n-9.
  8. Skills: maintain `verify-tla-plugin-pipeline` with n-10 and n-11, the `verify-tla-plugin` journeys whose status changes, and `ci/verification-sync.sh`. Check: each skill passes on the head and fails on its broken variant.
  9. The corpus runner gains the five columns, the rerun, and an issue for the 51 NullAway findings. Check: `corpus.tsv` meets every target above, and `ruff check` passes on `corpus.py`.
  - Unit: the targets of commits 3 to 6 pass.
  - Live: under `use -q`, `u16-slice.use` exits 3, and `tla-verdict.json` lists `Counter::r`, `Counter::boost`, `Counter::drift` and `Counter::Pos` as removed. With `-expect` naming them, it exits 0. The self-model exits 4 with `ONLY_INITIAL_STATES` and a slice of 8 classes. The head refuses both models whole with exit 4.
  - Formal: `verify-tla-plugin-slice` judges n-8 and n-9. Its broken variants are a slicer that drops a refused precondition and keeps its operation, and a slicer that keeps an invariant that reads a removed attribute. `verify-tla-plugin-pipeline` judges n-10 and n-11. Its broken variants are a reporter that gives status 0 to a partial pass, and the head's `ModelAnalysis`. Each broken variant must fail.
  - Perf: the labelled dump on the largest spec of the existing perf checks costs at most the 35% that U14 measured for TLC's coverage. Above that, the build uses TLC's coverage instead and records why.
  - The unit fits one PR, because the runtime replay moves to U17.

### U17 USE checks the postconditions on TLC's traces

- [ ] Depends on: U16. It starts only when the corpus rerun at the U16 head keeps at least one operation with a body and a postcondition.
- [ ] Need: each postcondition of an operation that TLC runs gets a verdict on the traces that TLC explored. The verdict is that the postcondition holds, that it is violated, with a trace, or that it is undecided. An undecided postcondition never counts as one that holds. USE evaluates the postcondition and `@pre`, so the verdict means what USE means.
- [ ] Measure: postconditions with a verdict, 0 of 93 today. The prototype sets the target from the corpus rerun at the U16 head.
- [ ] Prototype questions:
  1. Does USE evaluate a postcondition on a TLC trace inside the plugin's session, through a command file, or another way? Which ways do USE issues #18 and #27 block?
  2. How does the check rebuild the state before the call, so that `@pre` reads the values that USE would read?
  3. Which traces must USE evaluate for the verdict to cover what TLC explored, and what does that cost on the largest slice of the corpus?
  4. How many postconditions of the corpus can get a verdict at the U16 head?
- [ ] Leads from the review, hypotheses that the prototype tests:
  - Files: `plugins/TlaPlugin/src/**`, `plugins/TlaPlugin/model/**`, the matching tests, `docs/proof-chain/metrics/corpus.tsv`, `.claude/skills/verify-tla-plugin/`, `.claude/skills/verify-tla-plugin-slice/`.
  - Change: for each operation that has a postcondition and a step role, `tla -check` replays the edges of TLC's state graph that the operation labels. USE's own evaluator judges each postcondition inside the session, with the state before the call for `@pre`. Each postcondition gets one status: holds on its E edges, violated with a trace, or undecided when the evaluation is undefined or throws. An undecided postcondition never counts as holding. The replay runs inside the session, not through a command file, so USE issues #18 and #27 do not reach it.
  - Commits, each with its check:
    1. and 2. Test, then code: the three statuses on a model with one postcondition that holds, one that fails and one that throws.
    3. The judge: maintain `verify-tla-plugin-slice` with the postcondition promise. For every postcondition of a small grammar over a small model, the plugin's status equals the result of an explicit `openter` and `opexit` run in USE for each edge. Broken variant: a replay that evaluates `@pre` in the state after the call must fail.
    4. The corpus rerun.
  - Result: `corpus.tsv` gives a status to each postcondition of an operation that has a body, at most 21.
  - Unit: the test targets of commits 1 and 2 pass.
  - Live: the first corpus model whose slice at the U16 head keeps an operation with a body and a postcondition. The replan row that opens U17 names it. Pass: each postcondition of that operation has a status in the verdict file.
  - Formal: commit 3.
  - Perf: none.
- [ ] Issues taken in passing, each confirmed or set aside by the prototype: the postcondition part of #18, and #34, the continue after a failed postcondition in a resumed segment, because U17 evaluates postconditions on that path. Also #275, a `StackOverflowError` while the plugin reads TLC's state graph, which exits 0 with no `tla-verdict.json`, because U17's larger graphs make it likelier.
- [x] Prototype findings, measured at `b362d040` unless a line says otherwise:
  1. The corpus holds 21 postconditions on operations with a body, as fact 3 states. 20 of them sit on 8 steps. `civstat.use` has 4 on `Person::birth` and 3 each on `marry`, `divorce` and `death`. `projectworld.use` has 1 on `Company::hire`, 3 on `fire`, 1 on `start` and 2 on `finish`. The 21st, on `Rec::fac_s` of `fac.use`, belongs to an operation that returns a value, so it is `not_run` and never a step. The self-model and both `CoffeeDispenser.use` files have no postcondition. At the head, `POSTCONDITION` removes the 8 steps.
  2. With every `post` clause deleted from those two models, which is what the slice would translate if U17 restored the 8 steps, no step reaches TLC. `birth`, `marry`, `hire`, `fire`, `start` and `finish` are removed with "a parameter of a settings step with no domain": an object parameter on 5 of them, an enumeration and a String on `birth`. `divorce` and `death` are removed with `UNKNOWN_EXPRESSION`. `ENUM_TYPE` also removes `Person::civstat`, `Person::gender`, `Project::status` and `Project::size`, which every step of `civstat.use` and `start` and `finish` read. Both rows stay `ONLY_INITIAL_STATES` with 1 distinct state and "Next declares no action".
  3. A domain for those parameters would not be enough. Each class of both models starts empty, so a step over an object is never enabled (U18a finding 6, read). The operations that create objects, `createWorker` and `createProject`, return a value, so they are not steps.
  4. Question 4: 0 of the 93 postconditions can get a verdict at this head. Questions 1 to 3 compare mechanisms on corpus traces, and the corpus has no trace of an operation with a postcondition, so they stay open for the next prototype phase of U17.
  5. #275. The trigger is gone. The node pattern of `TlcRunner` matches a 60 MB label of 5,000,000 escaped conjuncts on the default stack, with no `StackOverflowError`, and `TlcRunner` has no recursive method. The gap stays: `TlaCommand.performCommand` catches `PluginError` only, so any other `Error` or unchecked exception leaves the command with no outcome. That line is read, not measured. A replay inside the session would run USE's evaluator inside that catch, so an exception thrown by the evaluator would meet the gap. That line is inferred.
  6. #18 and #34 reach only a replay through shell commands: `!opexit` with a postcondition that fails to evaluate, and `resume` with a failing postcondition. An evaluation inside the session reaches neither. Both lines are read from the issues, and nothing is measured, because no trace exists.
- [x] Decisions, each with a `replan` row of 2026-12-22 in `decisions.tsv`:
  - The start condition of U17 fails, and the target of its measure equals the baseline, 0 of 93. The build phase does not run, and U17 claims nothing.
  - U17 reopens with a new prototype phase when the check of finding 2 leaves at least one of the 8 steps labelling an edge of TLC's graph. Four constructs block it, all in U18's scope: objects in the initial state of a model with no `init` setting, object parameters of a settings step, enumeration types and literals, and the expressions that `divorce` and `death` read. U18 orders them by measured frequency, as for every construct, and U17 lands after the first U18 PR that meets the reopening check.
  - #275 leaves U17 and has its own PR. `performCommand` catches every throwable, and the run ends with `internal_error`, exit 2 and a verdict file. Three real inputs reached the gap: a very long invariant, a nested expression over an attribute and a missing temporary folder.
  - #18 and #34 stay with U17's next prototype phase, which settles question 1.
- [ ] Build phase: not run, because the start condition fails. U17's next prototype phase writes this item.

### U18 Lowering in measured frequency order

- [ ] Depends on: U16.
- [ ] Need: the plugin translates more of real models, starting with the constructs that block the most corpus elements. Each new construct means in TLA+ what it means in USE.
- [ ] Measure: elements translated across the corpus, first measured at the U16 head. Fact 7 gives today's order of blocking constructs. The prototype sets the target of each construct.
- [ ] Prototype questions:
  1. Which constructs block the most elements at the U16 head, and how many elements does each one free on its own?
  2. For each construct in that order, which TLA+ encoding keeps USE's meaning? Compare the encodings where more than one fits, and judge each one against USE and a hand-written probe.
  3. Which constructs have no formal skill that already judges them against USE, so that choice 7 gives them High weight and a new judge?
  4. How many elements does each construct free? The stop rule of choice 5 reads this count.
  5. Under USE's meaning of a contract call, how many states does TLC explore on each corpus model that a contract step frees, and does USE accept each edge on replay? A contract step is an operation with a precondition, a postcondition and no body. Choice 1 gives the rule that turns the result into the encoding.
- [ ] Leads from the review, hypotheses that the prototype tests:
  - Files: `plugins/TlaPlugin/src/**/read/**`, `src/**/core/**`, `src/**/api/**`, the matching tests, `docs/proof-chain/metrics/corpus.tsv`, `.claude/skills/verify-tla-plugin-expr/`.
  - Change: the expression and operation rows that block the most corpus elements, in the order that `corpus.tsv` gives at the U16 head, recomputed after each construct. By today's measure the order starts with navigation, `isDefined`, `includes` and `asSet` of a Bag (#254). `Real` stays refused, because TLC does not compute with real numbers. Constructs that change the state encoding (generalization, aggregation, enumeration types, abstract classes and ordered ends) and contract steps enter the same order, with the weight that choices 7 and 1 give them.
  - Commits, for each construct, each with its check:
    1. Test: the construct's rows join the scope of `verify-tla-plugin-expr`, and a unit test reads one corpus model. Check: it fails on the parent.
    2. Code: the lowering rows, and the corpus rerun. Check: the test passes, and `corpus.tsv` shows the gain announced in the replan row that opened the construct.
  - Result: `corpus.tsv` shows the translated elements rising with each construct, and U18 stops at the rule of choice 5.
  - Unit: the test targets of each pair pass.
  - Live: `percom.use`, refused today by `UNKNOWN_EXPRESSION` alone, then `tla -check`. Pass: its invariants that use navigation are checked.
  - Formal: maintain `verify-tla-plugin-expr` with the new rows. Broken variant: a navigation that returns the empty set for a link at the bound must fail.
  - Perf: none.
- [ ] Issues taken in passing, each when its construct comes up in the frequency order: #240 (from U14), #211 and #230, generated names that clash, the nested `sortedBy` and the missing conversion rows of #254, #43, a `for` loop over an undefined collection, and #53, the statements that `MStatementVisitor` skips.
- [ ] Build phase: the weight of each construct. Standard applies to a row that an existing formal skill judges, High to a construct with a new judge, and Full USE to a construct that changes USE. The prototype's closing edit writes the rest of this item.

#### U18a Operation parameters

- [x] Need: a settings step whose operation has parameters reaches TLC as an action whose parameters range over a bounded domain that keeps USE's meaning, instead of being removed with "a parameter of a settings step with no domain".
- [x] Prototype findings, measured at `492f285b` unless a line says otherwise:
  1. The corpus runner marks too few steps. `command_operations` stops at the `end` of the first operation body that `info model` prints, so it keeps only the first command of each class. Read past that `end`, the corpus has 19 steps, not 9. Each `CoffeeDispenser.use` has 3, the SOIL `civstat.use` has 4, `projectworld.use` has 4 and the self-model has 5.
  2. The 19 steps by parameter type. An object of a class is a parameter of 5 steps, `hire`, `fire`, `start` and `finish` of `projectworld.use` and `marry` of `civstat.use`. An enumeration and a String are parameters of 1 step, `birth`. An Integer is a parameter of 2 steps, `accept` in each `CoffeeDispenser.use`. A Boolean is a parameter of 1 step, `Run::start` of the self-model, which has four. No step has a Real or a collection parameter, because the operations with a collection parameter return a value and are not steps.
  3. The parameter is the first cause of removal on 3 steps only. The 8 steps of `civstat.use` and `projectworld.use` all have a postcondition, and `POSTCONDITION` removes them. The parameter removes the two `accept` steps, and `STATE_MACHINE` removes their class anyway. The Boolean parameters remove `Run::start`, so the other four steps of `Run` are never enabled.
  4. The U16 finding that every corpus step is removed for a parameter with no domain is wrong. It came from the undercount of finding 1, and from reading the parameter refusal on steps that `POSTCONDITION` removes first.
  5. Boolean. With the domain `{TRUE, FALSE}` on the four parameters of `Run::start`, the self-model goes from `ONLY_INITIAL_STATES` with exit 4 and 1 state to `partial_pass` with exit 3 and 83 distinct states. All 5 actions label an edge, and no action is never enabled. The status check of `verify-tla-plugin-slice` finds nothing.
  6. Object. A corpus model with no `init` setting starts with every class empty, so a step over an object of a class is never enabled, even when its parameter has a domain. No corpus row gains an edge through an object parameter, at this head or after U17 restores the operations that `POSTCONDITION` removes.
  7. Enumeration. `ENUM_TYPE` removes an enumeration attribute, and its type becomes a `dead_declaration`. An enumeration parameter needs the enumeration-type construct of U18 first.
  8. Integer and String. A declared domain already works, through `param_<name>` or `domain_<Type>`. A step with `param_k="1..2"` lowers to `\E self \in C : \E p__k \in {1, 2} : ...`. The model gives no bound for these types, so no default domain keeps USE's meaning, and the refusal stays.
  9. Encoding. A probe with an Integer and an object parameter was judged by a replay in the real USE shell, with `reset` and a shortest path. The existential form `C_op == \E self \in C : \E p \in D : ...` labels every edge `C_op`, with no argument. The step-operator form `C_op(self, p) == self \in C /\ p \in D /\ ...`, with `Next` as the disjunction of `C_op` over the pool and the domain, labels each edge with its arguments, for example `Company_hire(Company_1,Worker_1)`. Both forms give 12 states and 36 edges. The replay of the step-operator graph finds 0 disagreements on 36 edges, and 6 on a variant that binds the wrong object. A judge of the existential form must search for an argument, so it accepts a wrong binding when another value reaches the same state. The last sentence is inferred.
  10. Coverage. The reader of TLC's labelled graph already cuts each label at its first parenthesis, so `Company_hire(Company_1,Worker_1)` maps to `Company::hire` by exact name. An operation counts as fired when any argument labels an edge, and `never_enabled` stays per operation.
- [x] Decisions, each with a `replan` row of 2026-12-19 in `decisions.tsv`:
  - A Boolean parameter of a settings step with no `param_<name>` or `domain_Boolean` setting ranges over `{FALSE, TRUE, Undef}`, because USE accepts a null Boolean argument. A setting still narrows it to its values. The build widened the prototype's `{TRUE, FALSE}`, because a model that violates an invariant in USE through `put(null)` passed with it.
  - The plugin emits a settings step with a parameter in the step-operator form. The operator takes `self` and the parameters as arguments and is guarded by `self \in C` and by each parameter's domain. `Next` takes the disjunction over the pool and the domains. `GeneratedSpec.sources` maps the operator to the operation. A step without a parameter keeps its form.
  - `verify-tla-plugin-slice` replays a step with the arguments that its edge label carries. An edge of a step with a parameter whose label carries no argument is a finding.
  - U18a does not build object parameters, because no corpus row gains an edge through them (finding 6). They enter U18's order when a corpus row keeps a step with an object parameter and starts with an object of that class.
  - Enumeration parameters go with the enumeration-type construct of U18 (finding 7).
  - Integer and String parameters keep the declared domain and the refusal (finding 8).
  - The corpus runner reads every operation of a class (finding 1).
- [x] Claims: n-12 and n-13, in the tables below.

| New claim | Construct | Judge | Predicate | Broken variant |
| --- | --- | --- | --- | --- |
| n-12 | A Boolean parameter of a settings step | `verify-tla-plugin-slice`: each edge of TLC's labelled graph, replayed in USE with the arguments of its label | Each step with a Boolean parameter and no setting takes `FALSE`, `TRUE` and `Undef`, given to USE as `null`. USE accepts the call of every edge and reaches TLC's target state, on the self-model and on a family step with a Boolean parameter | An emitter that binds the negation of a Boolean argument, leaves out `Undef`, or reads an undefined argument without a guard |
| n-13 | The arguments of a step on its edges | The labelled graph, the replay and the scope line | Every edge of a step with a parameter carries its arguments in its label, in the operation's declaration order, and the scope line counts the operation as fired by exact name | An emitter that keeps the existential form, whose labels carry no argument, or lists the parameters in hash order |

| Unit | Claims |
| --- | --- |
| U18a (outside the claim harness) | n-12, n-13 |

- [x] Targets in `corpus.tsv`. The baseline was measured at `492f285b`, with the corpus runner read past the first body's `end`. The target was measured on the prototype.

| Measure | Baseline | Target |
| --- | --- | --- |
| Corpus steps, the sum of `steps` | 9 with the runner of the head, 19 read past the first body | 19 |
| Steps removed for a parameter with no domain | 3, the two `accept` and `Run::start` | 2, the two `accept`, each with the refusal |
| Corpus actions that label an edge | 0 | 5, the steps of `Run` in the self-model |
| Rows that explore more than their initial states | 0 of 44 | 1 of 44, the self-model, with 330 distinct states and `partial_pass` (83 with the prototype's domain `{TRUE, FALSE}`) |
| Edges that USE refuses or ends in another state | 0 | 0 on every row, and more than 0 on the broken variant of n-12 |

- [x] Build phase: High weight, because no commit changes USE and the change alters what a verdict covers. Each commit runs only the targets it names, with `--config=ci`.
  1. Corpus runner: `command_operations` reads every operation of a class. Check: the rerun gives 19 steps, the rows without steps keep every column, and `ruff check` passes on `corpus.py`.
  2. Test: `StateLoweringTest` and `EmitterTest` gain a Boolean parameter with no setting, a Boolean parameter narrowed by `param_<name>`, and the step-operator form with its sources. `step-param.use` and `u16e-g1-locked.use` keep their meaning in the new form. Check: the new tests fail on the parent with the refusal "a parameter of a settings step with no domain".
  3. Code: `StateLowering` gives a Boolean parameter its domain, and `Emitter` writes the step-operator form for a step with a parameter. Check: the tests of commit 2, `it_StepsShellTest`, `it_TlaCommandTest`, `it_SpecWriterTest` and `ExprClaimsTest` pass.
  4. Skill: maintain `verify-tla-plugin-slice` with pstack `maintain-formal-verification-skill`, for n-12 and n-13. The replay reads the arguments of each label, and the family gains a step with a Boolean parameter. Check: it passes on the head and fails on both broken variants.
  5. Skills: maintain the `verify-tla-plugin` journeys whose status changes, the journey of the self-model among them, and `ci/verification-sync.sh`. Check: each journey passes on the head.
  6. Corpus rerun. Check: `corpus.tsv` meets every target above.
  - Unit: the targets of commits 2 and 3 pass.
  - Live: under `use -q`, the self-model exits 3 with `partial_pass`, all five steps of `Run` fire, and no action is never enabled. The head gives exit 4 with `ONLY_INITIAL_STATES`.
  - Formal: `verify-tla-plugin-slice` judges n-12 and n-13. Each broken variant must fail.
  - Perf: none. The step-operator form adds one disjunct per pool object and argument value, 16 on the self-model.
  - The unit fits one PR.

#### U18b The constructs of the first target model

- [ ] Need: one complete target model reaches every verdict of its TLA+ reference, on the model as its author wrote it. The author's model holds processes that call operations with a contract, enumerations, and navigation. Today no action of any target model reaches TLC.
- [x] Prototype findings, measured at `d17fd91d` unless a line says otherwise. A run adds only what a user must add: pools, an `init` operation that repeats `start.cmd`, and `invariants="every-state"`.
  1. Baseline. All six runs exit 4, and no run explores more than one state. 0 of 37 called operations label an edge, 0 of 39 reference properties have a verdict, and 0 of 86 postconditions have one.

| Model | Refusal at the head | Called operations | Reference properties | Reference distinct states | Constructs that the full verdict needs |
| --- | --- | --- | --- | --- | --- |
| `twophase` | `ONLY_INITIAL_STATES` | 0 of 7 | 0 of 4 | 288 | 9 |
| `allocator` | `ONLY_INITIAL_STATES` | 0 of 4 | 0 of 7 | 1690 | 10 |
| `disruptor` | `ONLY_INITIAL_STATES` | 0 of 4 | 0 of 4 | 8496 | 12 |
| `elevator` | `EMPTY_SLICE` | 0 of 9 | 0 of 4 | 4122 | 11 |
| `approval` | `EMPTY_SLICE` | 0 of 5 | 0 of 10 | 10161 | 13 |
| `order` | `TLC_OUTPUT_UNKNOWN` | 0 of 8 | 0 of 10 | 3281 | 14 |

  2. A false pass. An invariant that names its context variables, such as `context a, b : C inv I`, lowers each name to `Undef`. `a <> b implies a.x + b.x < 3` then passes with exit 0 and 9 states, although USE's `check` rejects a reachable state. With one variable, `a.isUndefined() or a.x < 2` passes in the same way. Other bodies end in `TLC_OUTPUT_UNKNOWN`. Five of the six target models name their context variables.
  3. Ranking. A copy of the lowering that goes on after a refusal lists every construct of every element, and a closure over the calls and reads gives what each element needs. No construct frees an action alone.

| Construct | Models | Actions that need it | Reference properties that need it |
| --- | --- | --- | --- |
| Call, in a process step, of an operation whose body holds no label | 6 | 37 of 37 | 2 |
| Postcondition of a called operation | 6 | 37 of 37 | 8, six of them the property itself |
| Navigation over an unordered end | 6 | 36 | 28 |
| Enumeration type, attribute and literal | 4 | 27 | 23 |
| `delete` of a link | 5 | 22 | 1 |
| `for` loop | 3 | 14 | 0 |
| Generalization, abstract class, `oclIsTypeOf`, `oclAsType` | 2 | 13 | 7 |
| `await` that opens the body of a labelled `while` | 3 | 13 | 1 |
| Ordered end and the `OrderedSet` rows | 3 | 12 | 13 |
| Named context variable of an invariant | 5 | 0 | 23 |
| `collect`, `sum`, `flatten`, `asSet` of a Bag | 3 | 8 | 6 |
| `isDefined` | 5 | 4 | 6 |
| Association class | 1 | 7 | 7 |
| `subsets` on an end | 1 | 3 | 2 |
| `oclIsEnabled()` of a variable that ranges over a navigation | 2 | 0 | 2 |
| Several initial states | 1 | 9 | 0 |

  4. The smallest path. `twophase` needs nine constructs: the call, the postcondition, `@pre`, navigation, enumerations, named context variables, `isDefined`, `subsets`, and `oclIsEnabled()` over a navigation. No smaller set brings any model to its full verdict. No one or two constructs bring a model there.
  5. The path works. A scratch copy of the plugin with these nine constructs, 159 changed lines, gives `pass` with exit 0 on the author's `twophase.use`. TLC finds 288 distinct states and generates 1146, as in the reference. All 3 invariants and all 14 postconditions are checked. The faulty version gives `invariant_violated` on `NoDeadlock`, as in the reference.
  6. Call. A hand-written spec with one operator per operation gives the seven action counts of the reference, in both versions. A failed precondition can be an `Assert` or a guard. With an `await` removed, the `Assert` form names the precondition. The guard form gives 288 states and no error, so it hides a call that USE refuses.
  7. Postcondition. USE undoes a step whose postcondition is false and reports it. Three forms were tried on a body that breaks its postcondition. An `Assert` at the end of the call names the operation and the postcondition. An action property `[][P]_vars` finds the same fault, but it cannot read the receiver or the arguments. A spec with no postcondition reports only a later invariant. `@pre` reads the values that the step had before the call, which the emitter still holds.
  8. Enumeration. Strings and model values give the same 288 states. USE evaluates `K::a = 'K::a'` to `false`, and the string form gives `TRUE`. USE evaluates `K::a <> 1` to `true`, and TLC refuses to compare a string with an integer.
  9. Navigation. A set of pairs and a function from object to object give the same 288 states. The function cannot hold two links at an end of multiplicity 1. USE accepts such links, `check` reports them, and a navigation over them ends in an error.
  10. `subsets`. USE accepts a link that breaks `subsets`, a navigation over the larger end does not show it, and `check` reports it. So `subsets` is an invariant.
  11. Coverage gap. With `NoDeadlock` and the deadlock check removed, the faulty `twophase` passes with 72 states, and `never_enabled` is empty. `rcvAbortMsg` never runs in it. `never_enabled` counts a process as one action.
  12. A failed precondition that `ENABLED` reads ends in `TLC_OUTPUT_UNKNOWN`, not in `evaluation_error`.
  13. Issue #299 stops none of these runs. The generated spec of `twophase` has 24,708 bytes.
- [x] What the user must write, and what is hard:
  - `objects` on every class. A class that the run creates needs a bound that the author derives: 2 orders and 4 order lines, 2 requests and 4 decisions.
  - An `init` operation in one more class. It repeats `start.cmd` line by line, because the plugin does not read the session's object diagram. In `elevator` this is 56 statements.
  - The 64 initial states of `elevator` have no form. `init` refuses `with`.
  - A Boolean query for each temporal property. `leadsTo` covers `order`, `approval`, `elevator` and `ClientsWillReturn`. `InfOftenSatisfied` has no form, because `infinitelyOften` is refused as not lowered yet. `ClientsWillObtain` ranges over a client and a resource, and a query named by `leadsTo` takes no parameter. `Liveliness` needs "from some moment on, always", which has no setting.
  - `checkDeadlock="false"` on `disruptor`, whose bounded run ends in a blocked state.
- [x] Decisions, each with a `replan` row of 2026-12-22 in `decisions.tsv`:
  - U18b builds the nine constructs of finding 4 in one PR. A smaller PR moves no verdict of a target model.
  - Named context variables come first, because the false pass is on the head today. Each variable ranges over the objects of its class. That commit can ship alone.
  - A process step runs the called operation in its own step. The receiver and the arguments are read once, before the body. Each precondition is an `Assert` before the body, and each postcondition is an `Assert` after it. The message names the called operation and the condition.
  - A postcondition stays refused on a settings step, a call record, a labelled operation and an operation with no body.
  - An enumeration literal is a model value named after its type and its literal. The names join the clash check of `Naming`.
  - A navigation reads the set of pairs. An undefined receiver gives `Undef`, an end of multiplicity 1 with no link gives `Undef`, and more than one link there is an `Assert`. An attribute of an undefined object is `Undef`.
  - `subsets` adds one invariant per end. `redefines` and `union` stay refused.
  - `never_enabled` names each called operation that no edge runs.
  - U17 reopens after U18b, because all seven operations of `twophase` with a postcondition then run on an edge in the correct version. The `Assert` form gives called operations their verdict with no replay. U17 starts from that form for the settings steps and the call records.
- [x] Order after U18b. Each line adds the constructs that bring one more model to its full verdict, fewest first. The next line starts from the constructs already built.
  1. `disruptor`: `await` that opens a labelled `while`, `delete` of a link, generalization, quantifiers over a Sequence or a Bag, `at`, and the temporal forms of the list above.
  2. `allocator`: `for` loops, ordered ends, and the `collect` rows.
  3. `order`: association classes.
  4. `elevator`: several initial states, and `abs`.
  5. `approval`: `closure` and `isUnique`.
- [x] Claims: n-14 to n-20, in the tables below.

| New claim | Construct | Judge | Predicate | Broken variant |
| --- | --- | --- | --- | --- |
| n-14 | An invariant with one or more named context variables | `verify-tla-plugin-expr`, against USE's `check` in the same state | The invariant holds in TLC exactly when USE's `check` accepts the state, for every state of the scope | An emitter that leaves a second variable equal to `self` |
| n-15 | Enumeration types, attributes and literals | `verify-tla-plugin-expr` | `=`, `<>`, `includes` and `isUndefined` over literals, attributes and `null` give USE's value, and a literal never equals a String | A lowering that writes a literal as its bare name, so that two enumerations share a value |
| n-16 | Navigation over an unordered end, `isDefined`, and `including` of an object | `verify-tla-plugin-expr`, with every link set over 2 by 2 objects | Each expression gives USE's value in both directions, on an undefined receiver, on an end with no link, and for an attribute of an undefined object. Two links at a single end are an error in both | A navigation that reads the pairs in the wrong direction |
| n-17 | A call, in a process step, of an operation whose body holds no label, with its contract | `verify-tla-plugin-process`, against `step` | The step ends in the state of USE's `step`. USE reports a false precondition or postcondition exactly when TLC does, and both name the same condition. `@pre` reads the state before the call | An emitter that writes a precondition as a guard, or reads `@pre` in the state after the body |
| n-18 | `subsets` on an end | `verify-tla-plugin-expr`, against USE's `check` | The generated invariant is false exactly when `check` reports the `subsets` constraint | An emitter that writes no invariant for `subsets` |
| n-19 | `oclIsEnabled()` of a variable that ranges over a navigation | `verify-tla-plugin-process` | The invariant has USE's value in every state reached by the family | An emitter that ranges over the pool instead of the navigation |
| n-20 | Called operations in the scope line | `verify-tla-plugin`, on the faulty `twophase` | `never_enabled` names `rcvAbortMsg` on the faulty version, and names nothing on the correct version | A scope that counts a process as one action |

| Unit | Claims |
| --- | --- |
| U18b (outside the claim harness) | n-14, n-15, n-16, n-17, n-18, n-19, n-20 |

- [x] Targets in `targets.tsv`. The scratch copy of finding 5 gave each target, except the last row.

| Measure | Baseline | Target |
| --- | --- | --- |
| Target models with the full verdict of their reference | 0 of 6 | 1 of 6, `twophase` |
| Called operations that label an edge | 0 of 37 | 7 of 37 |
| Reference properties with a verdict | 0 of 39 | 4 of 39 |
| Postconditions with a verdict | 0 of 86 | 14 of 86 |
| `twophase`, distinct and generated states | 1 distinct | 288 and 1146 |
| `twophase`, faulty version | refused, exit 4 | `NoDeadlock` violated, exit 12 |
| A violated invariant over named context variables | `pass`, exit 0 | `invariant_violated`, exit 12 |
| Called operations of the faulty `twophase` that never run and that the scope line names | 0 of 1 | 1 of 1 |

- [ ] Build phase: High weight, because no commit changes USE and the change alters what a verdict covers. Each commit runs only the targets it names, with `--config=ci`.
  1. Target models. The six models with their faulty versions, requirements, notes and scenarios, and `expected.tsv` for each. A reference written for the set is committed. A public reference is named by repository, commit, path and sha256. `targets.py` derives the pools and the `init` operation from `start.cmd`, runs both versions, compares with `expected.tsv` and writes `targets.tsv`. TLC stops at the first violation, so the runner compares counts on a passing version only. Check: the rerun gives the baseline above, `ruff check` passes, and a changed count in `expected.tsv` makes the runner exit 1.
  2. Test, then code: named context variables. Check: the test fails on the parent with exit 0 on finding 2, and passes after the code.
  3. Test, then code: enumerations, navigation, `isDefined`, `including` and `subsets`. Check: `StateLoweringTest` and `EmitterTest` fail on the parent with `ENUM_TYPE`, `UNKNOWN_EXPRESSION`, `UNKNOWN_OPERATION` and `END_CONSTRAINT`, and pass after the code.
  4. Test, then code: the call with its contract, `@pre`, and `oclIsEnabled()` over a navigation. Check: the tests fail on the parent with `UNKNOWN_STATEMENT`, `POSTCONDITION` and `ENABLED_OUTSIDE_INVARIANT`, and pass after the code.
  5. Test, then code: `never_enabled` per called operation. Check: the faulty `twophase` without `NoDeadlock` exits 3 and names `rcvAbortMsg`.
  6. Skill: maintain `verify-tla-plugin-expr` for n-14, n-15, n-16 and n-18, with pstack `maintain-formal-verification-skill`. Check: it passes on the head and fails on each broken variant.
  7. Skill: maintain `verify-tla-plugin-process` for n-17 and n-19 in the same way. Check: as commit 6.
  8. Skills: a `verify-tla-plugin` journey on `twophase` and its faulty version, the journeys whose status changes, and `ci/verification-sync.sh`. Check: each journey passes on the head.
  9. Rerun of `targets.tsv` and `corpus.tsv`. Check: every target above is met, and `corpus.tsv` keeps 0 disagreements.
  - Unit: the targets of commits 2 to 5 pass.
  - Live: `twophase.use` exits 0 with 288 states, and its faulty version exits 12 on `NoDeadlock`.
  - Formal: the two skills of commits 6 and 7. Each broken variant must fail.
  - Perf: none.

### Where each choice of the replan is settled

The first version of this replan left seven choices to the project lead. Each choice is now settled where its answer comes from, and no choice waits on a preference.

- The specification settles a choice now when a line decides it. The specification is the goal, `docs/proof-chain/tla-plugin-u12-review.md` and the documents that it lists, `p2p/tla-plugin/shape.md`, and the procedures that use-mode's "Order of procedures" ranks above this plan.
- An experiment settles a choice when only a measured result decides it. The choice is then a prototype question of the first unit where the evidence exists, and this section writes the rule that turns the result into the decision. The prototype applies the rule and asks nobody.
- The owner settles only a choice that neither the specification nor an experiment decides, or one that falls in an owner topic of use-mode `decide.md`, section 2. Only part 2 of choice 6 was left. The owner settled it on 2026-12-15, under "Settled by the owner" below.

Each choice has a `replan` row of 2026-12-15T23:50 in `decisions.tsv`, with its class and its triage.

1. **Contract steps.** A contract step is an operation with a precondition, a postcondition and no body. 38 of the 43 examples have no SOIL body, and 72 of the 93 postconditions sit on such operations. The choice splits.
   - Scope, settled now by the specification. Point 5 of the review, in "The need" above, widens the translation in the order of frequency measured on real models. A contract step is one more construct in that order. So U18's prototype ranks contract steps with the other constructs, by the elements that they free, and the stop rule of choice 5 applies to them. No experiment decides whether contract steps enter. The measure decides only their rank.
   - Encoding, settled by an experiment, U18 question 5. USE already gives a contract call a meaning. `openter` checks the precondition, any change of state follows, and `opexit` checks the postcondition. Ambition A2 of `decide.md` makes that meaning the reference. The rule:
     1. The step allows any state of the bounded domains in which the postcondition holds, with no frame rule. The encoding is kept when the slice judge of U16 accepts every edge of the step in USE.
     2. A frame rule narrows what a call may change, so it changes what USE means. It enters only when `corpus.tsv` shows a corpus model that a contract step frees and that ends with `TLC_TIMEOUT` under rule 1. It then enters as a change to USE's language, class D4 of `decide.md`, with pstack `blast-radius` and use-mode `playbooks/use-change.md`, at Full USE weight. U13 waits on the same condition.
   - Rule 1 comes first because a run that ends with `TLC_TIMEOUT` is an explicit outcome, so ambition A1 holds without a frame rule. A frame rule earns its USE change only when a measured timeout shows that a model needs it.
2. **A partial pass fails a project's CI by default.** Settled now by the specification. Rule 6 of `docs/proof-chain/tla-plugin-block-refusal.md`, line 104, states it, and line 108 says that the guarantee does not hold without it. No experiment applies, because the rule defines what a pass means. It binds U15, whose exit table gives a partial pass a non-zero status, and U16, whose question 5 settles how a project names the slice that it expects.
3. **#232 and the rule of 2026-12-15.** The rule planned no work after U12 until the owner's review. The owner row of 2026-12-15T21:00:00Z in `decisions.tsv` replans the work, so the rule no longer bars a planned PR. Whether #232 enters U15 is settled by an experiment, U15 question 5. The rule: if a `use -q` run that ends with an explicit `exit` does not exit with the status of its outcome, #232 blocks U15's need, and its fix is part of U15 at Full USE weight. Otherwise #232 stays out of U15, because a PR that moves no measured result is not planned ("The need", above).
4. **The reviewer pass at Standard weight.** Settled now by a higher procedure. use-mode `playbooks/close-unit.md`, step 5 at line 12, gives every TLA+ unit its `tla-reviewer` pass. use-mode `SKILL.md`, "Order of procedures" at line 52, ranks that playbook above this plan, and a lower procedure never weakens a higher one. The Standard row of "Procedure weights" now runs the pass once per PR. `.claude/agents/tla-reviewer.md` keeps the pass non-blocking. No experiment applies, because the step holds whatever the measure.
5. **Where U18 stops.** The criterion is settled now by the specification, and the construct where U18 stops is settled by U18's prototype. A PR that moves no measured result is not planned ("The need", above), and U18 takes constructs in decreasing order of the elements that each one frees. So U18 stops at the first construct in its order that frees no corpus element at the head where the prototype measures it. A construct that has no encoding with USE's meaning, such as `Real`, stays refused, and U18 goes on to the next construct. No line of the specification states a fixed count or a threshold above one element, so the plan sets none. Budget paces U18 as it paces every wave: when the budget left does not cover the next construct, the lead shows the calculation and asks the owner for the amount.
6. **The corpus.** The choice splits.
   - The corpus of the measures is settled now by the specification. It is the 43 shipped examples that have operations, and the self-model `plugins/TlaPlugin/model/tla-plugin.use`. The U12 review measured its baselines on those examples, at lines 12 and 42, and every target of this replan is a column of `corpus.tsv` over the same models. Ambition A4 of `decide.md` makes the self-model the plugin's own real model. Another corpus would break each comparison with its baseline.
   - Models from outside this repository were left to the owner. See "Settled by the owner".
7. **Constructs that change the state encoding.** Settled now by the specification, with their rank from U18's prototype. Point 5 of the review orders constructs by measured frequency and makes no exception for the state encoding. So generalization, aggregation, enumeration types, abstract classes and ordered ends enter U18's order at the rank that their measured count gives. The "Procedure weights" table sets their weight. Standard applies only to a lowering row that an existing formal skill already judges against USE. Each of these constructs therefore takes High weight and its own judge, and a construct whose encoding changes USE takes Full USE weight.

### Settled by the owner

- **Models from outside this repository in the corpus (choice 6, part 2).** It fell in the Consent topic of `decide.md`, section 2. On 2026-12-15 the owner kept the corpus of part 1: the 43 shipped examples that have operations, and the self-model. No model from outside this repository enters the corpus.

## What changes

- The shape's 8 units become 13. The order puts the scaffold first, then the self-model, then the thinnest slice that lets any claim run, then the riskiest units.
- `CheckPlanner` lands in U3, before any unit that plans a check. Liveness lands in U4, before U5 and U6, whose claims b-17, b-18 and b-19 check a temporal property.
- The shape's unit 2 (expressions) moves after the risky units and splits into U11 and U12. Each later unit adds the `StdOps` rows that its own models use, each row naming that unit's claim.
- `either` and `with` are translated, not refused. Claims a-14 (`models/a/pick.use`, line 37) and b-60 (`models/b/u7-lock.use`, line 37) use them inside process steps, so a refusal would drop both proved claims.
- a-14 moves to U7, a-17 to U1, and b-16 to U3. Each claim lands in the first unit whose components can run its model.

## The gate of every unit

`plugins/TlaPlugin/gate.sh`, built in U1, runs in the GitHub CI of the unit's PR to `TLA+`. It compiles the main code with `-Xlint:all -Werror` and Error Prone, runs JUnit (the ArchUnit tests, the coverage test and `ClaimHarness`), runs ruff on `ci/**/*.py` and shellcheck on `ci/**/*.sh`, and, from U2, runs the drift check of the generated files and the conformance tests. Its last line is `claims live=L pending=P failed=0 surviving-mutants=0`.

A pass is exit 0 with `L` equal to the unit's "Live after" count and `P = 76 - L`. A live claim is a row of `coverage.tsv` whose unit has closed. The harness runs it and its broken variant. A pending row is skipped and counted. From U13, the gate fails on any pending row.

## Units in build order

Skill folders are under `.claude/skills/`. "C" means the unit creates the skill with pstack `create-verification-skill` or `create-formal-verification-skill`, and "M" means it maintains it with the `maintain-` skill. From U3, every unit also maintains `verify-tla-plugin-model` with the pipeline behavior it builds.

| # | Unit | Builds or extends | Claims | Closes | Live after | Verification skill | Formal verification skill |
| --- | --- | --- | --- | --- | --- | --- | --- |
| U1 | Scaffold | All six components: ports, port types, `TlaCommand`, `Reporter`, `SessionReader`, `SettingsParser`, `Lowering` that refuses every construct, `TlaGenerator`, `CoreTestPort`, `SpecWriter`, `TlcRunner`. `ClaimHarness`, ArchUnit tests, build, lint | a-17, b-7 | #230, #201, #207, #191 | 2 | C `verify-tla-plugin` | C `verify-tla-plugin-pipeline` |
| U2 | Self-model | `plugins/TlaPlugin/model/`, its generators, the drift check, `ModelConformanceTest` | | | 2 | M `verify-tla-plugin` | C `verify-tla-plugin-model` |
| U3 | Settings steps | USE adapter: `StateLowering` with the whole allow-list, `BodyLowering` for unlabelled bodies, `ExprLowering` with the undefined rule. Core: `ModelAnalysis` and `Naming`, `CheckPlanner` with `Safety`, `Emitter`, `Prelude.Undef` | b-3, b-4, b-5, b-12, b-13, b-14, b-15, b-16, b-29, b-33, b-34, b-36 | kapp667/use4llm-plugins#244, #190 | 14 | M `verify-tla-plugin` | C `verify-tla-plugin-steps` |
| U4 | Fairness and liveness | `CheckPlanner` with `Liveness` and the fairness map. `Emitter` for `WF`, `SF`, `<<A>>_v` and `PROPERTY`. `TlcRunner` for `PropertyViolated` | b-21, b-22, b-23, b-30, b-32 | | 19 | M `verify-tla-plugin` | C `verify-tla-plugin-liveness` |
| U5 | Labelled bodies and await | `BodyLowering` step cutting: labels, `goto`, labelled `while`, `await`, `ConcurrentCalls`. `Emitter` program counters per call record | b-19, b-20, b-38, b-39, b-43, b-44, b-45, b-46, b-48 | #212, #198 | 28 | M `verify-tla-plugin` | C `verify-tla-plugin-labels` |
| U6 | Processes | `ProcessBody`, `ProcessStep`, the terminating stutter, the call-graph rules of `ModelAnalysis` (2.1 to 2.4), process fairness | b-17, b-18, b-24, b-47, b-50, b-51, b-52, b-53, b-54 | #202 | 37 | M `verify-tla-plugin` | C `verify-tla-plugin-process` |
| U7 | Choice | `Either` and `With` in process steps, nested as `u7-lock.use` nests them. `Prelude.AnyOf` with its several-match `Assert` | a-14, b-41, n-2 | #213, #214, #217 | 40 | M `verify-tla-plugin` | M `verify-tla-plugin-process` |
| U8 | Procedures | `ProcCall`, `InlineCall`, stacks and frames, procedure rules of `ModelAnalysis` (2.9 to 2.11) | b-55, b-57, b-58 | #204 | 43 | M `verify-tla-plugin` | M `verify-tla-plugin-process` |
| U9 | Refinement | `refinement()` in `StateLowering`, limits 2.12 to 2.15 in `ModelAnalysis`, `Refines` in `CheckPlanner`, `INSTANCE ... WITH` and the atomic module in `Emitter` and `SpecWriter` | b-8, b-9, b-11 | #208 | 46 | M `verify-tla-plugin` | C `verify-tla-plugin-refines` |
| U10 | ENABLED | `Formula` and `EnabledOf`, the b-62 rules of `Lowering`, `ENABLED` in `Emitter` | b-60, b-62 | #226 | 48 | M `verify-tla-plugin` | M `verify-tla-plugin-process` |
| U11 | Scalar and set expressions | `StdOps` rows of `core.use` and `probe-query.use`, queries as operators, `IntDiv` and `IntMod` with `UseDiv` and `UseMod`. ~~The plugin regenerates the self-model's spec~~ Moved to U13a | a-1, a-2, a-3, a-4, a-5, a-6, a-7, a-8, a-21, a-22, a-23, b-1, b-2, n-1 | | 62 | M `verify-tla-plugin` | C `verify-tla-plugin-expr` |
| U12 | Collections and limits | `StdOps` rows of sequences, records, bags, maps and function sets. `Prelude` guards `PowersetGuard`, `FunctionsGuard` and `MapGet` | a-9, a-10, a-11, a-12, a-13, a-15, a-16, a-18, a-19, a-20 | #220, #223 | 72 | M `verify-tla-plugin` | M `verify-tla-plugin-expr` |
| U13 | State reductions. **Deferred**, see its section | `CheckPlanner` with `Viewed` and the reductions of `Safety`, for the settings `bound_T`, `symmetry`, the view and the action constraint | b-25, b-26, b-27, b-28 | kapp667/use4llm-plugins#239, kapp667/use4llm-plugins#241, kapp667/use4llm-plugins#242, #199, #200 | 76 | M `verify-tla-plugin` | C `verify-tla-plugin-cfg` |
| U13a | Self-model regeneration. **Abandoned**, see below | ~~`Set(String)` attributes, a settings step with parameters and navigation in the USE adapter, then the self-model's spec, TLC on it and its conformance cases~~ | | | | | |
| U14 | Every verdict states what it covers | Set by its prototype phase. Fixed in advance: the corpus runner | | #256, #239, #233, #238, #241, #213, #252, #220 | 72 | M `verify-tla-plugin` | M `verify-tla-plugin-pipeline` |
| U15 | One exit status per outcome, and a verdict file | Set by its prototype phase | | #209, #206 | 72 | M `verify-tla-plugin`, M `verify-use` | M `verify-tla-plugin-pipeline` |
| U16 | A slice instead of a whole-model refusal | Set by its prototype phase | | | 72 | M `verify-tla-plugin` | Set by its prototype phase |
| U17 | USE checks the postconditions on TLC's traces | Set by its prototype phase | | | 72 | M `verify-tla-plugin` | Set by its prototype phase |
| U18 | Lowering in measured frequency order | Expression and operation rows in the order of `corpus.tsv`, with encodings set by its prototype phase | | #254 | 72 | M `verify-tla-plugin` | M `verify-tla-plugin-expr` |

## New claims

| New claim | Construct | Judge | Predicate | Broken variant |
| --- | --- | --- | --- |
| n-1 | `a div b` and `a mod b` for every `a` in `-20..20` and `b` in `-5..5`, 0 included | USE's evaluator, through a model whose invariant compares each pair with a table | TLC's verdict on the table invariant equals USE's | `UseDiv` and `UseMod` replaced by `\div` and `%`. It must fail at `(-7, 2)` |
| n-2 | `either` and `with` in a process step, compared on full states with the program counters | A PlusCal judge that the U7 spec writer writes from inventory 1.17, on `models/b/u4a-choice.use` | The full state sets of USE, TLC and the judge are equal, with program counters ordered by process name | A spec that takes one branch of `either` only |

No claim is dropped.

## Dependency graph and landing order

Every unit starts from a fresh `origin/TLA+` after the previous unit merges, so the units land in table order. The table lists what each unit needs:

- U2 needs U1. U3 needs U2. U4 needs U3.
- U5 needs U4 (b-19 checks a leads-to property). U6 needs U5 (step cutting). U7 needs U6. U8 needs U6. U9 needs U6. U10 needs U7 (`u7-lock.use` holds `either` and `with`).
- U11 needs U4. U12 needs U11. U13 needs U4. U13a, abandoned, needed U12.
- U11, U12, U13 and U13a do not depend on U5 to U10. They come last because they carry less risk.
- After U12, the PRs U14 to U18 land in that order, as "Replan after U12" states. U13 is deferred.

## Units

Every unit runs use-mode's `playbooks/fix.md` and closes per `playbooks/close-unit.md`. Each section lists what the table does not.

### U1 Scaffold

- [ ] Depends on: `origin/TLA+`.
- [ ] Files: `plugins/TlaPlugin/**`, `plugins/TlaPlugin/gate.sh`, the CI workflow job that runs it, `ci/**/*.py` and `ci/**/*.sh` for lint fixes only, `.claude/skills/verify-tla-plugin/`, `.claude/skills/verify-tla-plugin-pipeline/`.
- [ ] Change: the build with plain javac as `ci/build-and-test.sh` builds the other plugins, plus Error Prone as a javac plugin, with no Ant, Maven or Gradle file. The ArchUnit tests with the 13 fixture cases of the shape and two more: a rule that matches no class fails without `allowEmptyShould(true)`, and a `static final` constant read across components. If ArchUnit cannot see that constant, add a rule that a component reads constants only from `api`. ruff and shellcheck pinned, with today's findings fixed. `ClaimHarness` with `ClaimParser`, the typed predicate column and the `unit` column of `coverage.tsv`, `Mutation`, and the live and pending count. `SettingsParser` with the meaning of every annotation key, written by the spec writer from `prototypes/use-to-tla/TLA-PROTOCOL.md`. It parses every key, the view and action-constraint keys of b-25 and b-26 included, and raises the refusals of its contract, 2.21 for a Map parameter and 2.25 included. A later stage that meets a setting or a construct of a unit not yet closed refuses it with the `UNKNOWN_*` code of its `default` branch, or throws `InternalError` in the core, as the shape's empty `Lowering` does. Each unit removes the branches it replaces.
- [ ] Measure each item the shape marks "from memory", with one line of evidence each: the TLC flags `-workers`, `-tool`, `-metadir` and the state-dump flag, the meaning of `-deadlock`, the ArchUnit default on an empty rule, javac's inlining of a `static final` constant, and the USE names `org.tzi.use.runtime`, `org.tzi.use.main`, `org.tzi.use.util.Log`, `org.tzi.use.uml`, `IPluginShellCmdDelegate`, `IPluginShellCmd`, `Session` and `MSystem.constantValue`.
- [ ] Result: `tla out` on `probe-constants.use` with no constant values prints one `CONSTANTS_UNSET` error, the `-q` run exits 2, and `out/` holds no `.tla` or `.cfg` file.
- [ ] Unit: `gate.sh` passes with `live=2`. `ArchitectureCaseTest` passes 15 cases. `TlcRunner` refuses a fixture spec with an empty initial state with `VACUOUS_RUN`.
- [ ] Live: the `verify-tla-plugin` journey loads `models/a/mapempty.use` in `java -jar use-gui.jar -nogui -q` and runs `tla out`. Pass: exit 2, a `NO_MODEL` error line after USE's parse error, and `out/` empty.
- [ ] Formal: `verify-tla-plugin-pipeline` runs every case of model loaded or not, constants set or not, output directory writable or not, and an existing file absent, generated or hand-written: 24 cases. Pass: each refusal exits 2 with its error line, no generated file remains, and no hand-written file changes. Broken variant: `TlaCommand` without the `SpecWriter.clear` call must fail.
- [ ] Perf: none. No binding number.

### U2 Self-model

- [ ] Depends on: U1.
- [ ] Files: `plugins/TlaPlugin/model/**`, `plugins/TlaPlugin/src/test/resources/components.tsv` (now generated), the generated `RefusalCode.java` and `port-signatures.tsv`, `ModelConformanceTest`, `plugins/TlaPlugin/gate.sh`, `.claude/skills/verify-tla-plugin-model/`.
- [ ] Change: `plugins/TlaPlugin/model/tla-plugin.use` holds the components, ports and allowed dependencies as an object diagram that its `init` operation builds, R1 to R5 as OCL invariants, and the pipeline's refusal semantics as settings steps. A generator writes `components.tsv`, the parameters of the ArchUnit rules, `RefusalCode.java` with each message template, and `port-signatures.tsv`. A reflection test compares the compiled ports with `port-signatures.tsv`. The gate regenerates every file into a scratch folder and fails on any byte difference.
- [ ] The model uses only constructs that the plugin lowers by U13a: classes, attributes of type `Integer`, `Boolean`, `String` and `Set(String)`, binary associations, the `init` operation, settings steps with unlabelled bodies, and the OCL rows of a-1, a-2, a-5 and a-8. No enum, generalization, `Real` or `OrderedSet`, which the allow-list refuses.
- [ ] Result: an edit to an allowed dependency in the model fails the gate until the regenerated `components.tsv` is committed.
- [ ] Unit: `gate.sh` passes with `live=2`. `ModelConformanceTest` passes, and the drift step prints `gate: drift ok`. The per-edge conformance cases and their coverage start at U13a, because no TLC run of the self-model exists before then.
- [ ] Live: in a scratch copy, add the edge `core` to `read` in the model and run `gate.sh`. Pass: it fails, naming `components.tsv`.
- [ ] Formal: `verify-tla-plugin-model` runs USE's `check` on the state after `init` (0 failures, no `N/A`), `mv -validate` with a bounds file (a SAT state counts only when USE's `check` accepts it, and each failure becomes an issue). No TLC run and no per-transition conformance case until U13a, because no spec of the self-model exists before the plugin generates it (decided in "Questions settled by `decide.md`"). Broken variant: a model copy with the edge `core` to `read` must fail USE's `check`.
- [ ] Perf: none.

### U3 Settings steps

- [ ] Depends on: U2.
- [ ] Files: `plugins/TlaPlugin/src/**/read/**`, `plugins/TlaPlugin/src/**/core/**`, `plugins/TlaPlugin/src/**/api/**`, `coverage.tsv`, the b-12 model copy under `plugins/TlaPlugin/src/test/resources/`, `plugins/TlaPlugin/model/**`, `.claude/skills/verify-tla-plugin-steps/`.
- [ ] Change: the statements of the U3 models (assignment, `if`, `skip`, `assert`, object creation, link insertion) and the refusals `OUTPUT_STATEMENT`, `UNLABELLED_WHILE`, `FOR_LOOP` and `NESTED_BLOCK`. Every allow-list code of `StateLowering` with its own test, and the reflection test over `MModel`. The b-12 copy keeps only `op_assign`, `op_if_else`, `op_empty_statement` and the creation step, and the unit logs its oracle gap (kapp667/use4llm-plugins#239, items 4 and 12). b-5 runs through `ReadTestPort` (item 6). An `init:` expression that reads `self` or an attribute is refused, which no proved claim's model does (measured by grep). An invariant added at run time gets its allow-list row (item 15). The token-level clone check between a judge and the generated spec (kapp667/use4llm-plugins#244, item 1).
- [ ] Unit: `gate.sh` passes with `live=14`.
- [ ] Live: `probe-constants.use` with `N = 3` and `K = Set{1, 2}`, then `tla -check out`. Pass: `NoError`, and the reachable values of `n` are `{0, 1, 2, 3}`.
- [ ] Formal: `verify-tla-plugin-steps` runs every settings-step body of depth 2 or less over assignment, `if`, `skip`, `assert` and creation, on one object with an `Integer` attribute in `0..2` and a `Boolean` attribute, from every state. Pass: USE's state after the call equals TLC's successor set, which is empty when the call fails. Broken variant: an emitter that drops `UNCHANGED` must fail.
- [ ] Perf: binding b-3 (`{0, 1, 2, 3}`), b-4 (violating `n = 3`), b-33 (1 initial state).

### Guard unit (between U3 and U4)

- [x] Depends on: U3, and the architecture study the owner asked for.
- [x] Files: `plugins/TlaPlugin/model/`, `plugins/TlaPlugin/gate.sh`, `plugins/TlaPlugin/libs.tsv`, `plugins/TlaPlugin/checkstyle.xml`, `plugins/TlaPlugin/src/`, `.claude/skills/verify-tla-plugin*/`, `.claude/skills/verify-prototype-to-production/`, `ci/`, `.github/workflows/tla.yml`, `prototypes/use-to-tla/githooks/`, `prototypes/use-to-tla/ci/save-open-unit.sh`.
- [x] Change: the self-model declares each component's effects and the shell's entries. The build generates ArchUnit allow and deny rules from them (R7 to R10, R13, R14), runs Error Prone `CheckReturnValue` and `UnusedVariable` at ERROR, and bans `@SuppressWarnings` and `unused` names with Checkstyle. `Refusal` derives its message from its code's template. CI replays each plugin verification skill's scripts, fails a skill behind its covered code, and checks that every saved hidden check names a public journey.
- [x] Unit: `gate.sh` passes with `live=14`, and the planted Error Prone and Checkstyle steps pass.
- [x] Live: three routes planted in real classes (file I/O in `core`, a public nested class on a port, a dropped `Outcome`) make the gate fail with one line per route that names the rule and the class.
- [x] Formal: `verify-tla-plugin-model` covers the effect and entry invariants, each with a broken variant that fails.
- Left to the unit that adds R17: the `Run` transitions for `-check`, `PluginError` and a refused `SpecWriter.clear`.

### U4 Fairness and liveness

- [x] Depends on: U3. Evidence: U3 is closed (`units/plugin-U3/`).
- [x] Files: as U3, and `.claude/skills/verify-tla-plugin-liveness/`. Evidence: the skill folder exists on the unit branch (commit d7474cb2).
- [x] Change: the fairness of settings steps, `<<A>>_v` from `angle`, and temporal properties. Evidence: commit f416cd65. `angle="true"` adds `[]<><<A>>_vars` (decision D-1, class D2 in `decisions.tsv`).
- [x] Unit: `gate.sh` passes with `live=19`. Evidence: gate line `claims live=19 pending=57 failed=0 surviving-mutants=0`, and `units/plugin-U4/evidence/totd.txt` (`ALL PASS` on the six U4 targets).
- [x] Live: `e1-counter.use`, then `tla -check out`. Pass: `NoError` with 4 distinct states. Evidence: `units/plugin-U4/hidden/base-live.txt` (fails on `origin/TLA+`) and `hidden/live-final.txt` (`PASS live-check` on the unit branch).
- [x] Formal: `verify-tla-plugin-liveness` runs every pair of fairness (none, weak, strong, angle) and property (always, eventually, leads-to) on a counter family bounded at 3. Pass: TLC's verdict equals the verdict that a Python checker computes from USE's state graph with a fair-cycle search. Broken variant: an emitter that drops `WF` must fail. Evidence: 32 pairs and 100 property verdicts pass in 52 s. Broken variant `wf` fails with 6 findings and `sf` with 2 (`decisions.tsv`, gate row of U4).
- [x] Perf: binding b-23 (9 states), b-21 and b-30 verdicts. Evidence: claims C4 (b-23, 9 distinct states), C1 to C3 (b-21) and C6 (b-30) in `units/plugin-U4/evidence/spec-4.md`.

### U5 Labelled bodies and await

- [x] Depends on: U4. Evidence: U4 is closed (`units/plugin-U4/`).
- [x] Files: as U3, and `.claude/skills/verify-tla-plugin-labels/`. Evidence: the skill folder exists on the unit branch (commit 2c997d29).
- [x] Change: refusals 2.7, 2.8 and the `if` half of 2.11. `NESTED_BLOCK` means any block other than the operation's root block (kapp667/use4llm-plugins#242, N5). Evidence: commit 7cc4cef6, claims C6 and C7 (`UNLABELLED_WHILE_AWAIT`, `AWAIT_IN_NESTED_BLOCK`). A probe with an assignment before an `await` (#212). The logged decision on an author label right before an `await` (#198). A D1 log row that reads protocol log row 86 as the shape does (kapp667/use4llm-plugins#239, item 11).
- [x] Unit: `gate.sh` passes with `live=28`. Evidence: gate line `claims live=28 pending=48 failed=0 surviving-mutants=0`, and `units/plugin-U5/evidence/totd.txt` (`ALL PASS` on `//plugins/TlaPlugin:it`, `:unit` and `:gate_test`, 33 of 33 targets).
- [x] Live: `u8-loop.use`, then `tla -check out`. Pass: `NoError`, and the projected states are the judge's 13. Evidence: `units/plugin-U5/hidden/base-live.txt` (fails on `origin/TLA+`) and `hidden/live-final.txt` (`PASS live-check` on the unit branch).
- [x] Formal: `verify-tla-plugin-labels` runs every body of a grammar of 2 or 3 labels, `goto`, labelled `while`, `if` and `await` on an `Integer` guard, run by one or two concurrent calls. Pass: the states that USE reaches through blocked calls and `resume` equal TLC's states. Broken variant: a step boundary at a holding `await` must fail. Evidence: 92 cases and 538 states pass in 55 s, and the broken jar fails with 134 findings (`decisions.tsv`, gate row of U5).
- [x] Perf: binding 6.2 (13 and 6), 6.3 (6), 6.9 (15). Evidence: claims C1 and C2 (13 and 6 projected states), C4 (6), C9 (15 projected tuples) in `units/plugin-U5/evidence/spec-5.md`.

### U6 Processes

- [x] Depends on: U5. Before it starts, fork#38 and fork#39 are fixed through use-mode's three roles in the fork, and fork#45 is explained, because USE is the reference for a process step that fails. Evidence: U5 is closed (`units/plugin-U5/`), and the prerequisite is closed in `units/use-U6pre/` (decisions.tsv, gate and unit-close rows of 2026-12-15).
- [x] Files: as U3, a model copy of `u9a-loop.use` with the property annotation that b-17 and b-18 check, and `.claude/skills/verify-tla-plugin-process/`. Evidence: the models `u9a-loop-done.use`, `u9a-loop-done-unfair.use` and `u9a-race-pre.use` are in `p2p/tla-plugin/handover/models/b/` (commit 36baa464), and the skill folder `.claude/skills/verify-tla-plugin-process/` exists (commit e9b21c23). The copies are logged as an oracle gap.
- [x] Change: process declarations from `MOperation.isProcess()`, refusals 2.1 to 2.4 and 2.6, each reached through a call chain, the `init` operation and a helper (class 4.3), with messages that name the real cause (#202). `pc` keys in `State` (kapp667/use4llm-plugins#242, N6). The model copy is an oracle gap that the unit logs. Evidence: commit 14c4f1e4, the refusal journey `process-refused`, and the codes `AWAIT_NOT_FIRST`, `PROCESS_WITHOUT_INIT` and `LATE_PROCESS_CREATION` in `units/plugin-U6/evidence/spec-6.md`.
- [x] Unit: `gate.sh` passes with `live=37`. Evidence: gate line `claims live=37 pending=39 failed=0 surviving-mutants=0`, and `units/plugin-U6/evidence/totd.txt` (`ALL PASS`).
- [x] Live: `u9a-locked.use`, then `tla -check out`. Pass: `NoError` with 17 states. Evidence: `units/plugin-U6/hidden/live-base.txt` (fails on `origin/TLA+`) and `hidden/live-final.txt` (`PASS live-check: NoError, 17 distinct states`).
- [x] Formal: `verify-tla-plugin-process` runs every schedule of two processes over bodies of labels, `await`, `goto` and assignment. Pass: the states that USE's `step p` reaches equal TLC's states, and TLC reports a deadlock only where a process can never step. Broken variant: a spec with no terminating stutter must fail on the race. Evidence: `verify-tla-plugin-process` passes 30 cases, 412 states and 488 transitions, and its two broken jars fail with 55 and 499 findings (measured when the skill was written; `it_TlaPluginSkillsIT` passes at 14c4f1e4, decisions.tsv, gate row of U6).
- [x] Perf: binding b-17 and b-18 (25 states), b-50 (10), b-51 (17), b-52 (2). Evidence: the process claims b-17, b-18, b-50, b-51 and b-52 pass in `ProcessClaimsTest` (decisions.tsv, gate row of U6; the numbers are in `units/plugin-U6/evidence/spec-6.md`).

### U7 Choice

- [x] Depends on: U6, and the shape change on nested choices below. Evidence: U6 is closed (`units/plugin-U6/`), and the nested shape of `Branch` and `With` is already in `shape.md`, so no shape change was needed (`units/plugin-U7/evidence/spec-7.md`, section 5).
- [x] Files: as U3, the n-2 judge, `.claude/skills/verify-tla-plugin-process/`. Evidence: the n-2 judge is `units/plugin-U7/evidence/judge/ChoiceJudge.tla`, and the skill folder `.claude/skills/verify-tla-plugin-process/` holds the choice pairs (commit 8b923b37).
- [x] Change: refusals 2.16 to 2.19, 2.17 tested through a helper operation (#214). The `any` judge runs with deadlock checking on (#217). n-2 compares full states, with every source ordered by process name (#213). Evidence: commit f8e27ac1, the refusal `CHOICE_OUTSIDE_PROCESS` (2.17, tested through a helper operation) and the refusal of a label or `goto` in a choice as `UNKNOWN_STATEMENT` (2.18), logged in decisions.tsv.
- [x] Unit: `gate.sh` passes with `live=40`. Evidence: `ClaimHarnessTest` asserts `claims live=40 pending=36 failed=0 surviving-mutants=0`, and `units/plugin-U7/evidence/totd.txt` (`ALL PASS`).
- [x] Live: `pick.use`, then `tla -check out`. Pass: `NoError` with 8 states of `(s, ok, n)`. Evidence: `units/plugin-U7/hidden/live-base.txt` (fails on the U6 head) and `hidden/live-final.txt` (`PASS NoError with 8 states of (s, ok, n)`).
- [x] Formal: maintain `verify-tla-plugin-process` with `either` and `with`, a `with` inside an `either` branch, and an `await` that opens a branch. Evidence: `verify-tla-plugin-process` passes 51 cases, 828 states and 1008 transitions, and its broken jars `either`, `branch-await` and `with-await` fail with 469, 259 and 58 findings (measured when the skill was extended; `it_TlaPluginSkillsIT` passes at f8e27ac1, decisions.tsv, gate row of U7).
- [x] Perf: binding 6.6 (8). 6.5 becomes binding at the count that n-2 measures on full states. Evidence: the claims C1 (8 states) and C2 (7 full states of n-2) pass in `ChoiceClaimsTest` (decisions.tsv, gate row of U7; the numbers are in `units/plugin-U7/evidence/spec-7.md`).

### U8 Procedures

- [x] Depends on: U6. Evidence: U6 is closed (`units/plugin-U6/`), and the U8 branch holds the U7 head (decisions.tsv, deviation row of U8).
- [x] Files: as U3. Evidence: `units/plugin-U8/evidence/fix-8.diff`, `fix-8-tests.diff` and `fix-8b.diff`.
- [x] Change: refusals 2.9, 2.10 and the call half of 2.11. "Recursion" means a recursive procedure, so b-2's recursive query stays legal (kapp667/use4llm-plugins#242, N8). Recursion is found before `InlineCall` runs, so inlining cannot loop (kapp667/use4llm-plugins#241, M7). Judges for nested calls, a return to a loop label and a `goto` after a call, or a refusal of each form (#204). A toy with an undefined receiver (inventory 1.13). Evidence: commits 1faf5769 and fa774140. A recursive procedure is `RECURSIVE_PROCEDURE`, found in `ModelAnalysis` before any inlining. The tail call, the call forms of 2.11 and a procedure call inside an `either` branch or a `with` body are `UNKNOWN_STATEMENT`. Judge `evidence/judges/Nest.tla` covers nested calls, and `evidence/models/` holds the refused forms and the undefined receiver (`units/plugin-U8/evidence/spec-8.md`, `spec-8b.md`).
- [x] Unit: `gate.sh` passes with `live=43`. Evidence: `ClaimHarnessTest` asserts `claims live=43 pending=33 failed=0 surviving-mutants=0`, and `units/plugin-U8/evidence/totd.txt` (`ALL PASS`).
- [x] Live: `u9b-proc.use`, then `tla -check out`. Pass: `NoError` with 39 states. Evidence: `units/plugin-U8/hidden/live-base.txt` (fails on the U7 head) and `hidden/live-final.txt` (`PASS NoError with 39 states`).
- [x] Formal: maintain `verify-tla-plugin-process` with procedure calls. Evidence: `verify-tla-plugin-process` passes 78 cases, 1567 states and 2076 transitions, and its broken jar `return-done` fails it with 1659 findings and `choice-call` with 3 findings for each refused pair (decisions.tsv, gate row of U8).
- [x] Perf: binding 6.4 (39 and 19). Evidence: the process check counts 19 distinct states for `proc-race` and 39 for `proc` on both sides, and the hidden live check reads 39 (`units/plugin-U8/hidden/live-final.txt`).

### U9 Refinement

- [x] Depends on: U6. Evidence: U6 is closed (`units/plugin-U6/`), and the U9 branch holds the U8 head (decisions.tsv, deviation row of U9).
- [x] Files: as U3, and `.claude/skills/verify-tla-plugin-refines/`. Evidence: `units/plugin-U9/evidence/fix-9.diff` and `fix-9-tests.diff`.
- [x] Change: refusals 2.12 to 2.15. A refinement map that reads the state through `self` (#208). Evidence: commit 4bab2c75. `StateLowering` lowers the map to `Ir.Refinement`, `Emitter` writes the atomic module and `Abs == INSTANCE ... WITH`, and `CheckPlanner` adds `PROPERTY Refines`. A settings step, a call record and a creation step under `refines atomic` are `REFINES_NON_PROCESS_STEP`, found in `ModelAnalysis`. A process body that is not straight is `UNKNOWN_STATEMENT`. Judge `evidence/judges/LockedSelf.tla` covers the map through `self` (`units/plugin-U9/evidence/spec-9.md`).
- [x] Unit: `gate.sh` passes with `live=46`. Evidence: `ClaimHarnessTest` asserts `claims live=46 pending=30 failed=0 surviving-mutants=0`, and `units/plugin-U9/evidence/totd.txt` (42 of 43 on the tried diff, 42 of 42 on the implementation).
- [x] Live: `u9c-wrong.use`, then `tla -check out`. Pass: `PropertyViolated` naming `Refines` with a 2-state trace, and exit 2. Evidence: `units/plugin-U9/hidden/live-base.txt` (fails on the base) and `hidden/live-final.txt` (`PASS PropertyViolated Refines with a 2-state trace, exit 2`).
- [x] Formal: `verify-tla-plugin-refines` runs every map of a grammar (constant, identity, through `self`, a sum) over two-process lock models. Pass: USE's acceptance of each `step p` under `refines atomic` equals TLC's verdict on `PROPERTY Refines`. Broken variant: an atomic module that holds the settings steps must fail. Evidence: `verify-tla-plugin-refines` passes 12 cases, and its broken jars `settings` and `map-dropped` fail it with 9 and 7 findings (decisions.tsv, gate row of U9).
- [x] Perf: binding b-8 (17 states), b-9 (2-state trace). Evidence: `verify-tla-plugin-refines` fails when TLC counts another number than 17 distinct states for `u9c-locked.use` or a trace of another length than 2 states for `u9c-wrong.use`, and the hidden live check reads the 2-state trace (`units/plugin-U9/hidden/live-final.txt`).

### U10 ENABLED

- [x] Depends on: U7. Evidence: U7 is closed (`units/plugin-U7/`), and the U10 branch holds the U9 head (decisions.tsv, deviation row of U10).
- [x] Files: as U3. Evidence: `units/plugin-U10/evidence/fix-10.diff` and `fix-10-tests.diff`.
- [x] Change: refusal 2.20. The claim list states that `ENABLED` is covered in invariants only and refused elsewhere (#226). Evidence: commit 68abb32f. `Ir.Formula` gains `EnabledOf`, `ExprLowering.formula` lowers `oclIsEnabled()` on a variable under and, or, not, implies and `exists` or `forAll` over `allInstances()`, and `Emitter` writes `ENABLED` of the process action. `ENABLED_OUTSIDE_INVARIANT`, `ENABLED_OF_REFUSED_STEP` and `UNKNOWN_EXPRESSION` (a receiver that is not a variable) refuse the rest (`units/plugin-U10/evidence/spec-10.md`).
- [x] Unit: `gate.sh` passes with `live=48`. Evidence: `ClaimHarnessTest` asserts `claims live=48 pending=28 failed=0 surviving-mutants=0`, and `units/plugin-U10/evidence/totd.txt` (45 of 45 on the tried diff, 44 of 44 on the implementation).
- [x] Live: `refuse-enabled-body.use`, then `tla out`. Pass: four error lines, one for the step and one for each of the 3 invariants, and exit 2. Evidence: `units/plugin-U10/hidden/live-base.txt` (fails on the base) and `hidden/live-final.txt` (four lines, exit 2, no file). The journeys `enabled-refused` and `enabled-invariant-violated` of `verify-tla-plugin` drive it.
- [x] Formal: maintain `verify-tla-plugin-process`. Pass: `p.oclIsEnabled()` equals TLC's `ENABLED` in every reachable state of the lock and failing-lock toys. Evidence: `verify-tla-plugin-process` passes 80 cases, with `ci.sh` in 86 s on 4 cores, and its broken jars `enabled-first` and `enabled-true` fail it with 12 and 24 findings (decisions.tsv, gate row of U10).
- [x] Perf: binding 6.7 (9 and 5). Evidence: the process check fails when TLC counts another number than 9 distinct states for `lock.use` or 5 for `lock-fail.use`.

### U11 Scalar and set expressions

- [x] Depends on: U4. Evidence: U4 is closed (`units/plugin-U4/`), and the U11 branch holds the U10 head (decisions.tsv, deviation row of U11).
- [x] Files: as U3, and `.claude/skills/verify-tla-plugin-expr/`. Evidence: `units/plugin-U11/evidence/fix-11.diff` and `fix-11-tests.diff`.
- [x] Change: n-1 (kapp667/use4llm-plugins#239, item 1). The `StdOps` rows of `core.use` and `probe-query.use`, query operations as `RECURSIVE` operators that take the state variables they read, `div` and `mod` through `UseDiv` and `UseMod`, and the refusals `REAL_TYPE`, `BARE_POW` and `SORT_STRING_KEY`. ~~The plugin generates the self-model's spec. `verify-tla-plugin-model` adds TLC on that spec, and the conformance cases.~~ The self-model's spec, its TLC run and its conformance cases move to U13a, because the plugin refuses `tla-plugin.use` with three constructs outside the `StdOps` rows (decisions.tsv, replan row of U11). Evidence: commit 26fc21bc (`units/plugin-U11/evidence/spec-11.md`).
- [x] Unit: `gate.sh` passes with `live=62`. Evidence: `ClaimHarnessTest` asserts `claims live=62 pending=14 failed=0 surviving-mutants=0`, and `units/plugin-U11/evidence/totd.txt` (45 of 47 on the tried diff with two expected failures, 46 of 46 on the implementation without the skills suite).
- [x] Live: `core.use`, then `tla -check -tlc out`. Pass: no error line, exit 0, and each listed invariant's verdict equals USE's `check`. Evidence: `units/plugin-U11/hidden/live-base.txt` (fails on the base) and `hidden/live-final.txt` (passes, and a copy with `overlapFirst` negated gives `INVARIANT_VIOLATED overlapFirst after 1 steps`). The journeys `expr-core-checked` and `expr-refused` of `verify-tla-plugin` drive it.
- [x] Formal: `verify-tla-plugin-expr` compares USE's value with TLC's for 9502 expressions of depth 2 or less over `Integer`, `Boolean`, `String` and `Set(Integer)` operations with values in `-3..3`, in each of 7 states. Broken variant: `UseDiv` written as `\div` must fail. Evidence: the check passes with `ci.sh` in 36 s on 4 cores, and its broken jars `div-floor` and `mod-sign` fail it with 2751 and 913 findings (decisions.tsv, gate row of U11).
- [x] Perf: none.

### U12 Collections and limits

- [x] Depends on: U11. Evidence: U11 is closed (`units/plugin-U11/`), and the U12 branch holds the U11 head (decisions.tsv, deviation row of U12).
- [x] Files: as U3, and `.claude/skills/verify-tla-plugin-expr/`. Evidence: `units/plugin-U12/evidence/fix-12.diff` and `fix-12-tests.diff`.
- [x] Change: the Map comprehension refusal of 2.21, and 2.22. The bag encoding of a-11 (kapp667/use4llm-plugins#239, item 14). The `put` judge comes from the spec, and a refused Map parameter shows in the command's output (#220). The `functions()` overflow message matches USE's limit message (#223). The parameters of a settings step are lowered here too, because `map.use` needs them (decisions.tsv, deviation row of U12). Evidence: commit bf2f0f19 (`units/plugin-U12/evidence/spec-12.md`).
- [x] Unit: `gate.sh` passes with `live=72`. Evidence: `ClaimHarnessTest` asserts `claims live=72 pending=4 failed=0 surviving-mutants=0`, and `units/plugin-U12/evidence/totd.txt` (45 of 48 on the tried diff with three expected failures, every target on the implementation without the skills suite).
- [x] Live: `map.use`, then `tla -check out`. Pass: `NoError` with 12 values of `pc`. Evidence: `units/plugin-U12/hidden/live-base.txt` (fails on the base) and `hidden/live-final.txt` (passes, with the variables `Sys` and `Sys_pc` and 12 distinct states). The journeys `map-checked` and `powerset-limit` of `verify-tla-plugin` drive it.
- [x] Formal: `verify-tla-plugin-expr` compares USE's value with TLC's for 12,097 expressions of depth 2 or less, with sequences, tuples, bags, maps and function sets added, and each limit at the empty input, the limit and the limit plus one (16 and 17 elements, 65,536 and 65,537 maps). Broken variant: `BagUnion` written as a set union must fail. Evidence: the check passes with `ci.sh` in 60 s on 4 cores, and its broken jar `bag-union` fails it with 2,770 findings (decisions.tsv, gate row of U12).
- [x] Perf: binding 6.8 (12), 6.10 (16 and 65536), a-10 (3 values), a-18 (4 values). Evidence: `CollectionClaimsTest` passes with the claims a-10 and a-18, `units/plugin-U12/hidden/live-final.txt` has the 12 states of `map.use`, and the limit queries of `verify-tla-plugin-expr` give 65,536 at 16 elements.

### U13 State reductions

Deferred on 2026-12-15. U13 moves no corpus result today: no shipped example reaches TLC with an action, so no state space needs a reduction (fact 2 of "Replan after U12"). U13 is planned again when `corpus.tsv` shows a model that ends with `TLC_TIMEOUT`, which U15 makes possible. Its claims b-25 to b-28 stay pending until then. The boxes below are unchanged.

- [ ] Depends on: U4.
- [ ] Files: as U3, the b-25 and b-26 model copy, the b-27 and b-28 judges, `.claude/skills/verify-tla-plugin-cfg/`.
- [ ] Change: refusals 2.23, 2.24 and `REDUCTION_WITH_PROPERTY` (kapp667/use4llm-plugins#239, item 8). A refusal code for a view with deadlock checking on (kapp667/use4llm-plugins#242, N9, #199). One field holds a state constraint (kapp667/use4llm-plugins#241, M16). The annotation keys and model copy of b-25 and b-26 (kapp667/use4llm-plugins#239, item 5). Hand-written judges for b-27 and b-28 (kapp667/use4llm-plugins#239, item 7). The weak checks of #200, items 1 and 2.
- [ ] Unit: `gate.sh` passes with `live=76 pending=0`.
- [ ] Live: the b-25 model copy, then `tla -check out`. Pass: `NoError` with 3 distinct states.
- [ ] Formal: `verify-tla-plugin-cfg` runs every combination of an invariant, a property, a view, a state constraint, an action constraint, symmetry and deadlock checking on a small model. Pass: each request is refused with its code, or the generated cfg passes the lint of `tlc.md` rules 4, 6, 8, 9, 10 and 12. Broken variant: a planner that writes a `VIEW` next to an `INVARIANT` must fail.
- [ ] Perf: binding b-25 (3), b-26 (6).

## Issue items

| Item | Unit |
| --- |
| kapp667/use4llm-plugins#239 items 1 to 15 | 1: U11. 2: U7. 3: U3, where b-15 and b-16 check that no spec file exists. 4, 6, 12, 13, 15: U3. 5: U13, with the keys in U1. 7, 8: U13. 9: the refusal table below. 10: U1. 11: U5. 14: U12 |
| kapp667/use4llm-plugins#241 M3, M4, M6, M14 | U1 |
| kapp667/use4llm-plugins#241 M7 | U8 |
| kapp667/use4llm-plugins#241 M13 | U1 |
| kapp667/use4llm-plugins#241 M16 | U13 |
| kapp667/use4llm-plugins#242 N3, N4 | U1 |
| kapp667/use4llm-plugins#242 N5 | U5 |
| kapp667/use4llm-plugins#242 N6 | U1 for `Value`, U6 for `pc`, U8 for `stack` and frames |
| kapp667/use4llm-plugins#242 N7 | U3 |
| kapp667/use4llm-plugins#242 N8 | U8 |
| kapp667/use4llm-plugins#242 N9 | U13 |
| kapp667/use4llm-plugins#244 item 1 | U3 |
| kapp667/use4llm-plugins#244 item 2 | U1. A predicate names the invariant that it expects violated |
| #213 | U7 |

Other `fix` issues of inventory section 5: #230, #201, #207 and #191 in U1. #190 in U3. #212 and #198 in U5. #202 in U6. #217 and #214 in U7. #204 in U8. #208 in U9. #226 in U10. #220 and #223 in U12. #199 and #200 in U13. fork#38, fork#39 and fork#45 before U6.

## Refusal rows of inventory section 2

Each row gets a refusal test in its unit, reached through a call chain where class 4.3 applies.

| Row | Unit | Row | Unit | Row | Unit |
| --- | --- | --- | --- | --- |
| 2.1 | U6 | 2.10 | U8 | 2.19 | U7 |
| 2.2 | U6 | 2.11 | U5, U8 | 2.20 | U10 |
| 2.3 | U6 | 2.12 | U9 | 2.21 | U1 (empty Map literal through USE's parser, Map parameter), U12 (Map comprehension) |
| 2.4 | U6 | 2.13 | U9 | 2.22 | U12 |
| 2.5 | U3 | 2.14 | U9 | 2.23 | U13 |
| 2.6 | U6 | 2.15 | U9 | 2.24 | U13 |
| 2.7 | U5 | 2.16 | U7 | 2.25 | U1 |
| 2.8 | U3 (`for`), U5 (nested block) | 2.17 | U7 | 2.26 | U3 (types), U11 (expressions) |
| 2.9 | U8 | 2.18 | U7 | 2.27 | U1 |

## Defect classes of inventory section 4

| Class | Gate and unit |
| --- |
| 4.1 | Each formal skill from U3 holds an undefined input and a failing step |
| 4.2 | `verify-tla-plugin-labels` (U5) and `verify-tla-plugin-process` (U6) compare full states with program counters |
| 4.3 | Refusal tests through a call chain, the `init` operation and a helper, from U6 |
| 4.4 | The three-match toy of 2.19, U7 |
| 4.5 | `VACUOUS_RUN` in U1, `verify-tla-plugin-cfg` in U13 |
| 4.6 | Limits at empty, limit and limit plus one, U12 |
| 4.7 | Every live claim runs its `Mutation`, from U1 |
| 4.8 | `SessionReader` reads only the model USE compiled, U1. A multi-line `refines` clause, U9 |
| 4.9 | use-mode's tried-diff check before every implementer |
| 4.10 | Each refusal test reads the command's own output, from U1 |

## Decisions taken by this plan

Each row goes to `p2p/tla-plugin/decisions.tsv` with the plan. No row ran pstack `interrogate`. Each D2 row is proved by its unit's failing commit, then its green commit.

| Decision | Class | Options weighed | Proof | Reversal |
| --- | --- | --- | --- |
| A thin slice (U3, U4) comes before the riskiest units | D2 | Risky units right after U2. The shape's order | Each claim's model uses only constructs of its unit or earlier, measured by grep over `handover/models/` | A unit that cannot run a claim at its close |
| `either` and `with` are translated with n-2 | D2 | Refuse them and drop a-14 and b-60 | n-2 passes on full states | n-2's judge differs from USE |
| Plugin side of the harness: claim and mutant run in process through the test ports, and the shell command's run is compared with it by the digest in the generated header (kapp667/use4llm-plugins#241, M6) | D3 | Both in a USE subprocess, with a hook. Claims in the subprocess only | The digests are equal for every live claim | A live claim whose two digests differ |
| The typed predicate and the unit of each claim live in `coverage.tsv` (kapp667/use4llm-plugins#241, M4) | D3 | In the claim files. In Java code | The coverage test reads them | A predicate that no column can hold |
| `SettingsParser` parses every key from U1. A later stage refuses a setting or construct of an open unit through its `default` branch, or throws `InternalError` in the core | D2 | The parser accepts a key only from its unit, which stops the pipeline at the parser and hides the `Lowering` refusals of b-15 and b-16 behind an unknown-key refusal of `calls` | b-15 and b-16 at U3 print their codes next to the refusals of `probe-soil.use`'s labelled operations | A closed unit's claim that meets such a branch |
| The self-model uses only constructs lowered by U11, and the plugin regenerates its spec there | D3 | Regenerate at U3 with a model cut to U3 rows. Run the prototype translator on it until U11 (rejected: a skill would name a prototype code path, step 4 gate) | U11's TLC run and conformance cases on the generated spec | The plugin refuses a self-model construct at U11. Met at U11: three constructs, moved to U13a by the replan row of decisions.tsv |
| b-27 and b-28 get hand-written judges in U13 | D2 | Keep TLC judged against itself | The judges reject the claims' broken variants | A judge that restates the generated cfg |
| The corpus runner `corpus.py` is the measure of every PR after U12 | D2 | Count accepted models only, with `live_acceptance.py` | Each PR's last commit reruns it, and the result matches the PR's announcement | A PR whose movement the runner cannot show |
| A pass with no action is never silent: U14 comes before every widening | D2 | Widen first, with U13 or U18 | 3 corpus passes with 0 actions, measured | None: it is the guarantee |
| Each unit after U12 opens with a prototype phase that finds its mechanism, and the plan states needs, baselines and questions only | D2 | Fix the mechanisms, the commit lists and the targets in the plan before any experiment | The prototype's closing `replan` row names the target and the commit list before the build phase starts | A build phase that starts with no closing `replan` row |
| U18 holds only expression and operation rows that `verify-tla-plugin-expr` judges | D2 | Put generalization, enumerations and ordered ends in U18 | The frequency table, `evidence/replan-u12/corpus-constructs.txt` | A state-encoding construct that blocks more elements than every expression row |
| U13 is deferred until a corpus model ends with `TLC_TIMEOUT` | D2 | Run U13 after U12, as planned | No corpus model reaches TLC with an action, measured | A corpus row with `TLC_TIMEOUT` |
| An `init:` expression that reads `self` or an attribute is refused | D2 | Translate it in USE's creation order | Grep: no proved claim's model has one | A model of a later claim that needs it |

## Questions settled by `decide.md`

1. Order. The units run in the order of the table, one after the other.
2. Prototype translator on the self-model. Not allowed. Until U11, the self-model's formal check runs USE's `check` and the ModelValidator only. TLC on the self-model's spec starts in U11, on the spec the plugin generates. This keeps the step 4 gate and every ambition of `decide.md`, so no owner question remains. The cost: U2 to U10 prove the self-model without TLC.

## Shape changes needed

1. "Unit list" becomes this plan's 13 units.
2. "The intermediate model": `Either` and `With` need types that `u7-lock.use` line 37 fits. A `with` stands inside an `either` branch, and an `await` opens a branch or a `with` body. For example, `Either(List<Branch>)`, `Branch(Optional<Expr> await, List<ProcessStmt> stmts)`, and `With(LocalRef v, Expr range, Optional<Expr> await, List<ProcessStmt> stmts)`.
3. "Unit list", last paragraph: refusing `either` and `with` everywhere would refuse a-14 and b-60. Drop the "otherwise" branch.
4. "Coverage": a-14 is answered by `BodyLowering` too. a-17 is answered by `SessionReader` with `NO_MODEL`.
5. "The check seam": `coverage.tsv` gains the `unit` and typed `predicate` columns. The coverage test fails on a live row with no `Mutation`, and on any pending row from U13. Step 3 of the seam follows the run path decided above.
6. "The architecture test": `components.tsv` is generated from `plugins/TlaPlugin/model/` from U2 on, and is no longer the one copy.
7. "Emitter": if U12 extends the `Bags` module for a-11, the `EXTENDS` line and `Naming`'s reserved names change.

## Gaps found and not fixed

- Binding number 6.1, the `await` toy with 12 states, has no claim. Only step 8 runs its judge.
- b-17 and b-18 check a property that `u9a-loop.use` does not annotate. U6 adds a model copy, which is one more oracle gap.
- Until U11, the self-model has no TLC run and no per-transition conformance case. Behavior that U2 to U10 build is checked against the model only at U11.
- The CI time and disk use of `gate.sh` with 76 claims are not measured (trap 3.25).
- fork#38, fork#39 and fork#45 need work in the fork before U6.
- The self-model's spec, its TLC run and its conformance cases, which U13a planned, have no PR. U16's need covers the self-model, which is refused whole today, and U18's order starts from the navigation that 8 of its refusal lines name. The conformance cases wait until the self-model's slice keeps every `Run` transition.
- The corpus runner of `evidence/replan-u12/` annotates an operation by matching `begin`. It also annotates operations that return a value, which the plugin then refuses as queries. The corpus runner of U14 counts operations from USE's model instead.
### U13a Self-model regeneration

Abandoned on 2026-12-15, before it started. The plugin refuses a whole model when one element cannot be lowered, and U13a only widened the lowering until the self-model passed. `docs/proof-chain/tla-plugin-block-refusal.md` explains why that treats the symptom. The self-model's spec, its TLC run and its conformance cases wait for the replanning that `docs/proof-chain/tla-plugin-ci-readiness.md` proposes. The unchecked boxes below are kept as the record of what was planned.

- [ ] Depends on: U12.
- [ ] Files: as U3, `plugins/TlaPlugin/model/**`, `.claude/skills/verify-tla-plugin-model/`.
- [ ] Change: the three constructs that the plugin refuses in `plugins/TlaPlugin/model/tla-plugin.use`: `Set(String)` attributes (`UNKNOWN_TYPE`), a settings step with parameters (`Run::start`, `UNKNOWN_MODEL_ELEMENT`) and navigation (`ExpNavigation`). Then the plugin generates the self-model's spec. `verify-tla-plugin-model` adds TLC on that spec, and the conformance cases: one test per transition of its TLC state graph, through the real Java ports, with an abstraction function from the observed Java state to the model state and transition coverage measured.
- [ ] Unit: `gate.sh` passes with `live=77`.
- [ ] Live: `tla-plugin.use`, then `tla -check -tlc out`. Pass: no error line, and each listed invariant's verdict equals USE's `check`.
- [ ] Formal: maintain `verify-tla-plugin-model` with TLC on the generated spec and the conformance cases. Broken variants: the model copy with the edge `core` to `read` gives `InvariantViolated` in TLC, and a scratch Java copy without the `SpecWriter.clear` call fails at least one conformance case.
- [ ] Perf: none.

