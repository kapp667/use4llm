---
name: verify-tla-plugin-liveness
description: Check that TLC's verdict on the TLA+ the plugin generates for fairness (none, weak, strong, angle) and temporal properties (always, eventually, leads-to) is the verdict of USE's own state graph, for a family of counter models bounded at 3. A Python fair-cycle search over USE's graph is compared with the properties that `tla -check` reports violated. Use after any change to Emitter, CheckPlanner, CheckPlan, PropertyCheck, StateLowering, TlcRunner or Reporter, or when asked whether a generated WF, SF, angle step or property means what the USE model means.
---

# Verify that the generated fairness and properties mean what the USE model means

The USE home is `bazel-bin/use-assembly/use_home`, built by `bazel build //use-assembly:use_home`. The plugin jar is `bazel-bin/use-assembly/use_home/lib/plugins/TlaPlugin.jar`. `<tla2tools.jar>` is the pinned TLC jar. Paths are relative to the repository root.

## The promise

For every model and fairness in the scope, the properties that `tla -check` reports violated are exactly the properties that fail on USE's own behavior under that fairness.

The harm if it breaks: the user is told that a liveness property holds when a fair behavior of their model breaks it, or told it fails when no fair behavior does. TLC reports a verdict about a different system than the USE model, and nothing on the console says so.

## Tools and why

No verifier runs on the plugin's Java code, so the check runs the real artifacts on every case. Three parts, written apart:

- The real USE shell with the plugin jar generates the spec and runs TLC (`tla -check -tlc <tla2tools.jar> out`). The check reads the `PROPERTY_VIOLATED` and `INVARIANT_VIOLATED` line.
- The real USE shell gives the reference graph. For each counter value 0 to 3 and each operation, it tests the precondition, runs the call and reads the value after it.
- A Python function, `reference_violations`, searches that graph for a fair behavior that breaks each property. It is written from the TLA+ definitions of `WF`, `SF`, `[]`, `<>`, `~>` and `<<A>>_vars`, which the file quotes in a comment. It reads neither the plugin nor the generated spec.

TLC reports the properties that one counterexample breaks, not every failing property. So the check removes each reported property from the model and runs TLC again, until TLC reports none. The union is TLC's verdict. An invariant that breaks stops TLC before it checks any temporal property, so the always properties run in a model of their own.

## Run it

```sh
python3 -I .claude/skills/verify-tla-plugin-liveness/liveness_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR]
```

It prints the graph that USE gave, then `PASS <n> pairs` with exit 0, or `FAIL` with one finding per pair and exit 1. `--keep DIR` keeps each TLC run's transcript. The check needs no privilege and writes only to a temporary folder. Java 21 is required.

Measured on 4 cores with `--jobs 4`, at the commit that created this skill: 52 s and 85 s wall in two runs, for 32 pairs and 100 property verdicts. In CI, `TlaPluginSkillsIT` runs `ci.sh` as one dynamic test of `//plugins/TlaPlugin/checks:it_TlaPluginSkillsIT`. `ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>` exits 2 with `missing input: <path>` when an input is absent.

Read each failure with the pstack `/statechart` skill when you need the step sequence behind a TLC counterexample.

## The scope

- Model: class `C` with `objects="1"`, `n : Integer init: 0`, `@tla(init="C::setup")`, and the operations of one member, each with `@tla(step="call")` and a precondition. `n` stays in 0 to 3.
- Operations: `up` (`n < 3`, `n + 1`), `down` (`n > 0`, `n - 1`), `jump` (`n = 1`, to 3), `drop` (`n = 3`, to 0), `park` (`n = 2`, to 0), `back` (`n = 3`, to 2), `first` (`n = 0`, to 1).
- Members: `mono` (`up`), `cycle` (`up`, `drop`), `park` (`up`, `park`, `back`), `walk` (`down`, `jump`, `first`).
- Fairness, on every operation of the member: `none`, `weak` (`fair="weak"`), `strong` (`fair="strong"`), `angle` (weak, plus `angle="true"` on the first operation).
- Properties: always `inRange` and `notThree`, eventually `isThree` and `isZero`, leads-to `zeroIsThree` (0 `~>` 3) and `oneIsZero` (1 `~>` 0), and for `angle` the property `Angle_C_<first operation>`.
- Cases: 4 members times 4 fairness times 2 models (always, temporal). A pair is one member, one fairness, one model.
- The scope must hold a member where weak and strong give different verdicts (`park`, `walk`) and a member where none and weak differ. The check fails when it does not.

### Cuts

- One object of `C`. The pool of one object is the plugin's documented bound.
- Fairness goes on all operations of a member together. With fairness on one operation, no member of this family separated weak from strong.
- A safety property does not depend on fairness. The always properties still run under each fairness, so a fairness conjunct that breaks the spec shows.
- Deadlock checking, `new` steps and queries over more than one object are not in the family. `verify-tla-plugin` covers the deadlock verdict through a journey.

## The broken variants

`make-broken-jar.sh <USE home> <plugin jar> <broken jar> [wf|sf]` patches `Emitter.java` in a scratch folder and replaces the class in a copy of the jar. The checkout stays unchanged. It prints a message when the line it breaks has moved. Update the script then.

- `wf` (the skill's broken variant): an emitter that drops `WF`. `Spec` carries `WF_vars(FALSE /\ A)`, which no state enables, so weak fairness constrains nothing. The spec parses and TLC runs, so only the comparison with USE's graph can catch it.
- `sf`: an emitter that lowers strong fairness as weak fairness.

```sh
.claude/skills/verify-tla-plugin-liveness/make-broken-jar.sh <USE home> <plugin jar> <broken jar> wf
python3 -I .claude/skills/verify-tla-plugin-liveness/liveness_check.py <USE home> <broken jar> <tla2tools.jar> --jobs 4
```

Measured: `wf` exits 1 with `FAIL 6 findings in 32 pairs`. Example: `cycle/weak/temporal: TLC reports [Eventually_C_isThree, Eventually_C_isZero, LeadsTo_C_oneIsZero_isZero, LeadsTo_C_zeroIsThree_isThree], the reference gives no violation`. In words: without `WF`, the counter may stop at 1 forever, so TLC reports four properties that hold in every fair behavior. `sf` exits 1 with `FAIL 2 findings in 32 pairs`, on `park/strong` and `walk/strong`. The unbroken jar passes.

## Read a failure

- `TLC reports X, the reference gives Y`: the generated spec and the USE graph disagree on the properties of one pair. If TLC reports more, the spec is less fair than USE. If TLC reports fewer, the spec is fairer than USE or checks less. Rerun with `--keep` and read the transcript of that pair. To see the generated spec, run `tla -check -tlc <tla2tools.jar> out` on the model of the pair by hand.
- `the shell refused or failed`: the plugin refused the model or TLC did not run. The line is the shell's own error.
- `scope: no member where ...`: the family no longer tells two fairness columns apart. Add a member.

A reference verdict can be wrong too. `reference_violations` quotes the TLA+ definitions it implements. Check it against `tla-reference` before you change the plugin on its word.

## Not covered

- Fairness on a single operation of a member, and a mix of weak and strong in one model.
- More than one object, `Real` or `String` attributes, `init` operations other than `setup`, and operations with more than one statement.
- `infinitelyOften` and other property kinds. The plugin refuses them.
- Whether TLC itself is right.

## Coverage record

| File | Covered part |
|---|---|
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | the `WF_vars` and `SF_vars` conjuncts of `Spec`, the property definitions and the `PROPERTY` lines of the cfg |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/CheckPlanner.java` | the fairness map and the property list built from the settings |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/CheckPlan.java` | the plan's fairness and property fields |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/PropertyCheck.java` | the kinds of property and the angle form |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java` | the lowering of the queries that a property names |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/tlc/TlcRunner.java` | the reading of TLC's violated-property and deadlock messages |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/shell/Reporter.java` | the `PROPERTY_VIOLATED` and `DEADLOCK` lines |

Sync commit: `64c3278a`. Round 2 of U18a (`5d8191be`) changed `StateLowering` and `Emitter`: the parameters of a settings step keep the declaration order, and a Boolean parameter with no setting ranges over `{FALSE, TRUE, Undef}` with a possibly undefined local. No model of this check has a settings step with a Boolean parameter or with two parameters, so the generated text of its models is the same and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-liveness`, PASSED in 113.3 s, nine targets in parallel). No broken variant was rerun: the steps and the checked text are unchanged, so the last broken variant still covers them. Before it, the sync commit was `a2db247b`. U18a changed `Emitter` and `StateLowering`. The plugin writes a settings step with a parameter as a step operator, and a Boolean parameter with no `param_<name>` setting ranges over `{TRUE, FALSE}`. The models of this check have no settings step with a parameter, so the TLA+ of every case is the same text and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-liveness`, PASSED in 85.9 s). No broken variant was rerun: the steps of the model are unchanged, so the last broken variant still covers them. Before it, the sync commit was `4c26f9cf`. U16 round 5 changed the covered files in two places. `Emitter` puts each step operator of a call record or process set in `GeneratedSpec.sources`, a map that no generated line reads, and `TlcRunner.readGraph` cuts each edge label of TLC's graph at its first parenthesis. The generated TLA+ text and the reading of TLC's messages are the same, so the fairness conjuncts and property definitions did not change, and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-liveness`, PASSED in 87 s). No broken variant was rerun: the steps and the checked text are unchanged, so the last broken variant still covers them. Before it, the sync commit was `1dadbe8d`. U16 round 3 changed `Emitter` and `StateLowering`. `Emitter` adds the keys `<action>_next` to the map of action sources, which no generated line reads. `StateLowering` and `Refusals` record the element being lowered as the owner of each refusal, and the lowered model is the same. The generated TLA and the values the check compares did not change, so the model's steps did not change. The Bazel target of this skill passes on this commit in 78 s. Earlier sync: U16 (the slice) changed `CheckPlanner`, `Emitter`, `TlcRunner` and `Reporter`. The Bazel target of this skill passes on the new jar in 113 s: the properties that `tla -check` reports violated are still those of USE's graph. The verdict file gains a `slice` list and a `never_enabled` list, which the check does not read. Nothing the skill describes changed. Before it, the sync commit was `91ebaa76`. This commit only drops comments from the covered files, so the check was not rerun on it. The sync commit before it was `57755125`. U15 (`57755125`) gave each outcome of `tla` its own exit status and a verdict file. The `Emitter` records the action names of `Next`, `Reporter` reports each verdict with its status, and `TlcRunner` parses the violated properties of TLC's plural line into a list of names, which the check reads through the verdict of the runner. The spec text that the check judges did not change, and the check passed on the U15 jar: PASS 32 pairs, 100 property verdicts, 29 pairs with a violation. Before it, the sync commit was `cef14962`, which changes only comments in the covered files, after `983ba30a`, at which the skill was rerun. U14 adds the scope line to `Reporter`, renames `NoError.generated` to `initial` and compares the digest of the module bodies in `TlcRunner`, and adds `leftAlone` to `StateLowering` and the undefined-collection rule of a quantifier to `Emitter`. The fairness conjunct, the properties and every TLC message mean what they meant. Every counter model of this skill has a step that leaves the initial state, so none ends in `ONLY_INITIAL_STATES`. The check passes on the U14 jar with 32 pairs and 100 property verdicts (measured). To see whether the covered code changed since the sync commit, run this command.

```sh
git diff <sync commit> -- plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/CheckPlanner.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/CheckPlan.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/PropertyCheck.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/tlc/TlcRunner.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/shell/Reporter.java
```

When it shows a change, read the change, run the check, and extend the family if the change adds a construct. Move the sync commit only after the check passes on the new commit, or after every finding is known.
