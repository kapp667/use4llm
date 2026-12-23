---
name: verify-tla-plugin-refines
description: Check that TLC's verdict on `PROPERTY Refines` of the TLA+ the plugin generates for a `refines atomic` model is USE's own verdict. For 12 cases (6 refinement maps, over a two-process lock model taken by `await` and the same model without the lock), every schedule of `step p1` and `step p2` through the real USE shell is searched for a step that USE refuses with "does not refine atomic", and the plugin's `tla -check` is run on the same model. The check passes only when USE refuses some schedule exactly when the plugin reports `PROPERTY_VIOLATED Refines`, and the first refusal comes after as many steps as TLC's trace has. Use after any change to the lowering of a refines map (StateLowering.refinement), the atomic module and the `Abs` instance in Emitter, the refusals of refines atomic in ModelAnalysis, the `Refines` check in CheckPlanner, the refinement property in TlcRunner, or when asked whether a generated refinement check means what USE's `step` means.
---

# Verify that TLC's refinement verdict is USE's

The USE home is `bazel-bin/use-assembly/use_home`, built by `bazel build //use-assembly:use_home`. The plugin jar is `bazel-bin/use-assembly/use_home/lib/plugins/TlaPlugin.jar`. `<tla2tools.jar>` is the pinned TLC jar. Paths are relative to the repository root.

## The promise

Under `refines atomic`, USE refuses a process step whose mapped effect is neither a stutter nor one atomic run of some process (`Error: Step of p1 does not refine atomic: ...`), and undoes it. The plugin lowers the same map to `PROPERTY Refines`, with the atomic module `<Model>Atomic` instanced through the map. For every model and map of the scope, USE refuses some schedule exactly when `tla -check` reports `PROPERTY_VIOLATED Refines`. When it does, the trace of TLC has as many steps as the first refusing schedule of USE has steps up to and including the refused one.

If it breaks, the plugin says a model refines its atomic reading when USE refuses a step of it, or reports a violation that USE never finds. A user reads a green `Refines` as "the lock hides the race", so a wrong verdict in either direction is silent.

## Tools and why

No verifier runs on the plugin's Java code, so the check runs the real artifacts on every case. Two sides, written apart:

- USE's side. The real USE shell, with the model that the case generates, runs every word over `{p1, p2}` of the length of both bodies together (8 steps for the lock, 4 without). Each word is one `reset`, the setup by shell commands, then `step pX` per letter. A marker query after each step gives the position of the line that follows. USE's answer to a step is one of: nothing (the step ran or changed nothing), `Error: Process pX is done.`, `Error: Process pX is still blocked: ...` (an await that is false) or `Error: Step of pX does not refine atomic: ...`. Another `Error:` line is a finding. The check records the least position of a refused step over all words.
- The plugin's side. The real shell with the plugin jar runs `tla -check -tlc <tla2tools.jar> out` on the same model text. It prints `Error: tla: PROPERTY_VIOLATED Refines after <k> steps` or prints nothing. Any other `Error:` line is a finding. Two cases also have a hand-fixed TLC result, so TLC runs once more by hand on the written spec and the check counts its distinct states and the states of its trace.

The verdict of each case is compared on three points: a refused step in USE against a violation in TLC, the position of the first refusal against `<k>`, and the anchors below. A first refusal at step `k` has TLC's `after k steps`, because the schedule that skips every blocked step is also a word, and TLC explores breadth first.

## Run it

```sh
python3 -I .claude/skills/verify-tla-plugin-refines/refines_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR] [--only CASE]
```

It prints one line per case, then `PASS <n> cases, <v> with a refused step and <m> with none` with exit 0, or one finding per difference, then `FAIL <n> findings in <m> cases`, with exit 1. It exits 2 with `missing input: <path>` when an input is absent. `--only` takes a case (`locked/self`), a body (`locked`) or a map (`self`). `--keep DIR` keeps the generated models and commands. It needs no privilege and writes only to a temporary folder, which it removes. Java 21 is required.

Measured, `ci.sh` on 4 cores took 17 s wall for the 12 cases (15 s with `--jobs 4` outside `ci.sh`). In CI, `TlaPluginSkillsIT` runs `ci.sh` as one dynamic test. `ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>` runs it with `--jobs` set to the core count.

## The scope

- One shared object `c` of class `Counter` with `Integer n`, `Integer m` and `Boolean free`, set to `0`, `0` and `true` by `World::setup`, and two objects of class `Inc` that hold `c`. `Inc` has one `process run()` with `declare t : Integer`. The model that the plugin reads builds the objects in `World::setup`. The model that the shell reads builds them with commands. Both come from the same text.
- Two bodies, with `N` for `self.c.n`:
  - `locked`: `Acq: await self.c.free; free := false`, `Read: t := N`, `Write: N := t + 1; m := m + 1`, `Rel: free := true`. Its schedules have length 8, so 256 words.
  - `unlocked`: `Read` and `Write` of `locked` without the lock, so a lost update. Its schedules have length 4, so 16 words.
- Six maps, each a list of `map Counter::<attr> = <expr>` lines under `refines atomic`:
  - `identity`: no map line, so every attribute maps to itself.
  - `constant`: `free = true`. With `locked` this is `u9c-locked.use`: TLC finds no error over 17 distinct states, and the check fails if the count differs.
  - `self`: `free = self.n < 1`. The map reads the state through `self` (#208). With `locked` USE refuses the third step of a schedule.
  - `sum`: `free = self.n + self.m < 3`. The map reads two attributes and an addition.
  - `sum-int`: `n = self.n + self.m`. The map is on an Integer attribute that the body writes.
  - `hidden`: `n = 0`, `m = 0` and `free = true`, so the abstract state never changes.
- With `identity` and `locked`, the model is `u9c-wrong.use`: the first `Acq` is refused, and TLC's trace has 2 states. The check fails if it has another number.
- The expected verdicts, measured on the U9 jar: `locked` is refused after 1 step with `identity` and `sum-int`, after 3 with `self`, after 7 with `sum`, never with `constant` and `hidden`. `unlocked` is refused after 4 steps with `identity`, `constant` and `sum`, after 2 with `self` and `sum-int`, never with `hidden`. The check does not read this list: it derives each from USE.

### Cuts

- Two processes, one object each, one shared `Counter`. A bound of 8 steps for the lock covers every step of both bodies, and so every state of TLC's graph.
- Maps of Boolean and Integer attributes only. A map of an association end, a local or a program counter is refused by USE's compiler.
- Settings steps, creation steps and the process bodies that are not straight are refused by the plugin (`REFINES_NON_PROCESS_STEP`, `UNKNOWN_STATEMENT`). The `verify-tla-plugin` journey `refines-non-process-step` drives the first, and the unit's claims cover the others. `make-broken-jar.sh ... refusal-off` shows that journey failing.
- Maps of one class, `Counter`.

## The broken variants

`make-broken-jar.sh <USE home> <plugin jar> <broken jar> [settings|map-dropped]` patches `Emitter.java` in a scratch folder and replaces the class in a copy of the jar. The checkout stays unchanged. It prints a message when the line it breaks has moved. Update the script then.

```sh
.claude/skills/verify-tla-plugin-refines/make-broken-jar.sh <USE home> <plugin jar> <broken jar>
python3 -I .claude/skills/verify-tla-plugin-refines/refines_check.py <USE home> <broken jar> <tla2tools.jar> --jobs 4
```

- `settings` (the default) makes the atomic module's `Spec` `[][TRUE]_vars`, as an atomic module that also holds the settings steps would. Measured, the check exits 1 with `FAIL 9 findings in 12 cases`. Every case where USE refuses a step reports `USE refuses <k> steps, the plugin reports no PROPERTY_VIOLATED Refines`.
- `map-dropped` removes the `WITH` clause of `Abs`. Measured, the check exits 1 with `FAIL 7 findings in 12 cases`. `locked/constant` reports `the plugin reports PROPERTY_VIOLATED Refines after 1 steps, USE refuses no step`, and `locked/self` reports `USE first refuses step 3 of a schedule, TLC's trace has 1 steps`.

The unbroken jar passes every run.

## Read a failure

- `USE refuses <k> steps, the plugin reports no PROPERTY_VIOLATED Refines`: the plugin says the model refines when USE refuses a step. The atomic module accepts a change it should not, or the map hides a difference.
- `the plugin reports PROPERTY_VIOLATED Refines after <k> steps, USE refuses no step`: the plugin refutes a model that USE accepts. The usual cause is a map that the main module reads on the wrong state, or without `self` bound to the object.
- `USE first refuses step <j> of a schedule, TLC's trace has <k> steps`: both refuse, at different depths. A step counts in one and not in the other.
- `the plugin failed`: the plugin refused the model or TLC failed. The message is the shell's own `Error:` line. A model of the scope that the plugin refuses is a finding.
- `unexpected 'Error: ...'`: USE's answer to a step is none of the four above. Read the transcript with `--keep`.
- `TLC finds <a> distinct states, the judge finds 17` and `TLC's trace has <a> states, the judge's has 2`: the anchor moved. `LockedRight.tla` and `LockedWrong.tla` are the hand-written judges of the unit.

A reference verdict can be wrong too. USE's side is the real shell, so a USE bug also shows as a difference. `verify-process` checks `step p` and the refinement scopes against PlusCal probes. Run it when the difference is in USE.

## Not covered

- Fairness and liveness under a refinement, more than two processes, more than one object per process class, a map that reads another object, and a map of more than one class.
- The refusals of refines atomic (`REFINES_NON_PROCESS_STEP`, the straight-body check), and the digest of the atomic module in `OUTPUT_MIXED`.
- The values of a trace: only its length is compared.
- Whether TLC itself is right.

## Coverage record

| File | Covered part |
|---|---|
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java` | the lowering of a refines map to `Ir.Refinement` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | the atomic module, the `Abs` instance with its `WITH` clause and `Refines == Abs!Spec` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/ModelAnalysis.java` | the refusals under refines atomic: a settings step, a creation step and a body that is not straight |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/CheckPlanner.java` | the `Refines` property in the check plan |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/PropertyCheck.java` | `PropertyCheck.Refines` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/tlc/TlcRunner.java` | the report of a violated `Abs!Spec` as `Refines` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java` | `Refinement`, `Mapped` |

Sync commit: `902730b8`. `613c6113` changed the covered code: the init operation stops with an `Assert` where USE refuses an assignment or a link, a parameter that the body assigns can be undefined, an equality reads the types that the model builds, and the reserved words come from SANY and TLC. The 12 cases have none of these forms and give the same verdicts. No broken variant was rerun. Before it, the sync commit was `7a89f5bf`. #308 to #313 (`f3f8c371`, `f8f9c34a`) and `7a89f5bf` changed the covered code. The atomic module and its `WITH` clause guard a read through an undefined reference, and `TlcRunner` also accepts the name `1_Abs!Spec`. The 12 cases give the same verdicts, 9 with a refused step, so no broken variant was rerun. Before it, the sync commit was `bc25c217`. #305 and #299 (merged at `0df0a508`) changed the covered code. An invariant binds each of its context variables, a variable with no binding is a `PluginError`, a body keeps its declared variables, the target of `new` is a frame variable, a parameter of the init operation is refused, and an operand that the spec prints more than once is bound once in a `LET`. The models of this check keep their steps and properties. `bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-refines` PASSED in 31 s. The broken variant `settings` fails the check with 9 findings. Before it, the sync commit was `64c3278a`. Round 2 of U18a (`5d8191be`) changed `StateLowering` and `Emitter`: the parameters of a settings step keep the declaration order, and a Boolean parameter with no setting ranges over `{FALSE, TRUE, Undef}` with a possibly undefined local. No model of this check has a settings step with a Boolean parameter or with two parameters, so the generated text of its models is the same and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-refines`, PASSED in 81.1 s, nine targets in parallel). No broken variant was rerun: the steps and the checked text are unchanged, so the last broken variant still covers them. Before it, the sync commit was `a2db247b`. U18a changed `Emitter` and `StateLowering`. The plugin writes a settings step with a parameter as a step operator, and a Boolean parameter with no `param_<name>` setting ranges over `{TRUE, FALSE}`. The models of this check have no settings step with a parameter, so the TLA+ of every case is the same text and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-refines`, PASSED in 70.1 s). No broken variant was rerun: the steps of the model are unchanged, so the last broken variant still covers them. Before it, the sync commit was `4c26f9cf`. U16 round 5 changed the covered files in two places. `Emitter` puts each step operator of a call record or process set in `GeneratedSpec.sources`, a map that no generated line reads, and `TlcRunner.readGraph` cuts each edge label of TLC's graph at its first parenthesis. The generated TLA+ text and the reading of TLC's messages are the same, so the atomic module and its mapping did not change, and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-refines`, PASSED in 88 s). No broken variant was rerun: the steps and the checked text are unchanged, so the last broken variant still covers them. Before it, the sync commit was `1dadbe8d`. U16 round 3 changed `Emitter` and `StateLowering`. `Emitter` adds the keys `<action>_next` to the map of action sources, which no generated line reads. `StateLowering` and `Refusals` record the element being lowered as the owner of each refusal, and the lowered model is the same. The generated TLA and the values the check compares did not change, so the model's steps did not change. The Bazel target of this skill passes on this commit in 38 s. Earlier sync: U16 (the slice) changed `Ir`, `CheckPlanner`, `Emitter`, `TlcRunner` and `Reporter`. The Bazel target of this skill passes on the new jar in 94 s: TLC's verdict on `PROPERTY Refines` is still USE's verdict. Nothing the skill describes changed. Before it, the sync commit was `91ebaa76`. This commit only drops comments from the covered files, so the check was not rerun on it. The sync commit before it was `57755125`. U15 (`57755125`) gave each outcome of `tla` its own exit status and a verdict file. The `Emitter` records the action names of `Next`, and `TlcRunner` reads TLC's output on another thread and waits with a bound, which the check's runs never reach. The spec text that the check judges did not change, and the check passed on the U15 jar: PASS 12 cases, 9 with a refused step and 3 with none. Before it, the sync commit was `cef14962`, which changes only comments in the covered files, after `983ba30a`, at which the skill was rerun. U14 makes `TlcRunner` compare the digest of the module bodies. The files of this skill pass that comparison, because the check never edits them. U14 also adds `leftAlone` to `StateLowering` and the undefined-collection rule of a quantifier to `Emitter`. The atomic module and the `Abs` instance are unchanged. The check passes on the U14 jar with 12 cases, 9 with a refused step and 3 with none (measured). To see whether the covered code changed since the sync commit, run this command.

```sh
git diff <sync commit> -- plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/ModelAnalysis.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/CheckPlanner.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/PropertyCheck.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/tlc/TlcRunner.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java
```

When it shows a change, read the change and run the check. Extend the scope if the change adds a construct. Move the sync commit only after the check passes on the new commit, or after every finding is known.
