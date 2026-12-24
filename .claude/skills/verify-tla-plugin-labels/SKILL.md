---
name: verify-tla-plugin-labels
description: Check that the TLA+ the plugin generates for an operation body with labels, goto, labelled while, if and await (run as concurrent calls) has the states that USE reaches through blocked calls and `resume`. For 15 bodies, two start values, one or two calls and two environments, a breadth-first search through the real USE shell is compared with TLC's graph of the generated spec. Use after any change to BodyLowering, Emitter, StateLowering, ModelAnalysis or Ir (CallRecords, Goto, Step), or when asked whether a generated program counter means what USE's blocked calls mean.
---

# Verify that the generated labelled bodies reach USE's states

The USE home is `bazel-bin/use-assembly/use_home`, built by `bazel build //use-assembly:use_home`. The plugin jar is `bazel-bin/use-assembly/use_home/lib/plugins/TlaPlugin.jar`. `<tla2tools.jar>` is the pinned TLC jar. Paths are relative to the repository root.

## The promise

For every body of the scope, the states that USE reaches by starting calls, running `put` and resuming blocked calls are the states of TLC's graph of the generated spec, where a state is the attributes of the object and the position of each call: not started, finished, or blocked at one await.

The harm if it breaks: the user checks an invariant on a spec that reaches a state USE never reaches, so TLC reports a violation that cannot happen, or that misses a state USE reaches, so TLC reports that an invariant holds when USE breaks it. Nothing on the console says so.

## Tools and why

No verifier runs on the plugin's Java code, so the check runs the real artifacts on every case. Two sides, written apart:

- USE's side. The real USE shell runs the commands. A breadth-first search starts from a new object and tries, in every state, a new call of the body, `!s.put()`, and `resume k` for every blocked call, also when its condition is false. One shell run covers one level of the search for every body. USE's own output gives the attributes (`?Tuple{...}`) and the blocked calls (a bare `resume` lists them with the text of their condition). Two states are the same node when their attributes and the positions of their calls are equal.
- TLC's side. The real shell with the plugin jar writes the spec (`tla out`). TLC runs on it with `-dump dot` and deadlock checking off, so that a run that ends blocked is not an error.

The projection P is written from the USE model, not from the plugin. A state is `(n, x, y, puts, positions)`. A call's position is `Idle` (not started), `Done`, or the text of the condition of the await where USE says it is blocked, such as `self.n > 0`. Calls are interchangeable, so the positions are sorted. On TLC's side, `Idle` and `Done` are the pc values of the same name. An await's pc `await_<k>` becomes the condition of the action that carries that name in the spec. The number `k` is not compared. A state of the spec where a call stands at any other pc, at a label that no await follows, is dropped: USE runs through a label and never stops there, so USE has no such state. The states with no object yet are dropped too.

The check also fails when TLC reaches a state of the projection that USE does not (a call parked where USE would run on), and when USE reaches one that TLC does not (an await that never lets the call on).

## Run it

```sh
python3 -I .claude/skills/verify-tla-plugin-labels/labels_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR] [--only BODY]
```

It prints `PASS <n> cases, <m> states in USE's graphs` with exit 0, or one finding per state, then `FAIL <n> findings in <m> cases`, with exit 1. It exits 2 with `missing input: <path>` when an input is absent, or `FAIL <body>: USE: unreadable ...` when the shell output cannot be read. `--only` runs one body. `--keep DIR` keeps every generated spec, cfg and dot file. The check needs no privilege and writes only to a temporary folder, which it removes. Java 21 is required.

Measured on 4 cores with `--jobs 4`, at the commit that created this skill: 55 s and 56 s wall in two runs, for 92 cases and 538 USE states. In CI, `TlaPluginSkillsIT` runs `ci.sh` as one dynamic test. `ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>` runs it with `--jobs` set to the core count.

Read each failure with the pstack `/statechart` skill when you need the path of steps behind a state.

## The scope

- One object `s` of class `S` with `Integer` attributes `n` (start value 0 or 1), `x`, `y` and `puts`, in the domain -1..5. `x` and `y` count the statements that ran. `n` is the guard.
- Environment `put`: an operation `put()` with `@tla(step="call")` that adds 1 to `n` when `puts < 2`. Environment `none`: no producer. With `none` and `n = 1`, every guard `self.n > 0` holds from the start, so a call that parks at an await is the failure the broken variant shows.
- Bodies, as `@tla(calls="N")` operations of 1 or 2 concurrent calls (`X` is `self.x := self.x + 1`, `Y` the same for `y`, `G1` is `self.n > 0`, `G2` is `self.n > 1`). The names are the cases' names in `labels_check.py`.
  - `assign-await`: `X; await G1; Y`. A statement before an await keeps its effect while the call is blocked.
  - `label-await`: `X; label L: await G1; Y`. An author label right before an await.
  - `two-awaits`: `X; await G1; X; await G2; Y`.
  - `await-first`: `await G1; X; label L: Y`.
  - `labels-await`: `label A: X; label B: await G1; Y`.
  - `label-between`: `await G1; label L: X; await G2; Y`.
  - `labels-only`: `label A: X; label B: Y; X`. Two labels and no await.
  - `await-last`: `X; await G1`.
  - One call only: `if-await` (`X; if self.n < 1 then await G1 end; Y`), `if-else-await`, `loop-await` (a labelled `while self.x < 2` with an await in its body), `loop-take` (the same, taking one item of `n` on each turn), `forward-goto`, `back-goto` (a goto to an earlier label, bounded by `x`) and `back-goto-await` (a goto back to a label that opens with an await).
- Cases: each body with each call count it allows, each start value and each environment, 92 in all. In each case, USE's search tries every command in every state, so every schedule of the calls, `put` and `resume` is covered, up to the state graph's own bound (`puts` at most 2, loops bounded by `x` or `y`).

### Cuts

- Each await has its own condition inside a body (`G1` and `G2`), so that USE's `blocked at await (<condition>)` names the await. Two awaits with the same text in one body are not in the scope.
- A body reads shared attributes only where USE and the spec agree on where the read happens: at the call's start, at a resume, or in a guard. A label before a read of `n` or of an attribute another call writes would let TLC interleave a step that USE cannot, and the sets differ for a reason that is not a bug. The two-call bodies read `n` only in guards.
- No `declare` local, parameter, `reuse`, or invariant. `at="quiescent"`, the program counter of `reuse` and parameters are the subject of the unit's judges.
- Deadlock is not checked: TLC runs with deadlock checking off. A call that stays blocked at the end is a state of the graph.

## The broken variant

`make-broken-jar.sh <USE home> <plugin jar> <broken jar>` patches `BodyLowering.java` in a scratch folder and replaces the class in a copy of the jar. The checkout stays unchanged. It prints a message when the line it breaks has moved. Update the script then.

The variant emits `Goto(await_k)` without the `If` that tests the condition first, so a call parks at an await even when the condition holds. The spec parses and TLC runs, so only the comparison with USE's states catches it. The unit's own claims do not all catch it: the projection of C1 and C2 ignores the pc and passes. This check keeps the position in the state.

```sh
.claude/skills/verify-tla-plugin-labels/make-broken-jar.sh <USE home> <plugin jar> <broken jar>
python3 -I .claude/skills/verify-tla-plugin-labels/labels_check.py <USE home> <broken jar> <tla2tools.jar> --jobs 4
```

Measured: exit 1 with `FAIL 134 findings in 92 cases`. Example: `assign-await/calls=1/n0=1/none: TLC reaches (1, 1, 0, 0, ('self.n > 0',)), USE has no such state`. In words: with `n = 1` and no producer, the call must run through the await. The broken spec stops the call at the await after `x` was increased, a state USE never reaches. The unbroken jar passes.

## Read a failure

- `TLC reaches S, USE has no such state`: the spec has a state that USE does not. A call is parked at an await whose condition holds, or a label is a step where USE runs on, or an await's continuation was split. Rerun with `--only BODY --keep DIR` and read `c<i>/out/M.tla`.
- `USE reaches S (by <commands>), TLC has no such state`: USE reaches a state the spec cannot, such as a call that never parks or a resume the spec forbids. The commands are the shortest path that USE gave.
- `the plugin wrote no spec`: the plugin refused the body. The line after it is the shell's own error. A body of the scope that the plugin refuses is a finding.
- `TLC failed`: TLC could not parse or run the spec. The end of its output is in the message.

A reference state can be wrong too. USE's side is the real shell, so a USE bug shows as a difference too: `verify-await` and `verify-goto` check USE's await and goto alone. Run them when the difference is in USE.

## Not covered

- The scope line of a run. A labelled step of a call record or a process is an operator `<action>_<label>`, which no entry of `GeneratedSpec.sources` names, so `tla -check` reports its operation as never enabled and ends in a partial pass (found at `1dadbe8d`, journey `labelled-body-lowered` of `verify-tla-plugin`). This check judges the graph, not the scope line.
- Parameters, locals, `reuse`, `at="quiescent"`, fairness, and the invariants of a calls model. The unit's claims (C8, C9) cover them with hand-written judges.
- More than 2 concurrent calls, more than 2 awaits in a body, a label before a read of shared state with 2 calls, and an await in a nested block (refused, `AWAIT_IN_NESTED_BLOCK`).
- The numbers in the pc names `await_<k>`. The spec says body order. The plugin numbers the awaits from the last one back, so a body with two awaits names the second `await_1` (measured, `two-awaits`). This check names an await by its condition.
- Whether TLC itself is right.

## Coverage record

| File | Covered part |
|---|---|
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java` | the cut of a body into steps at labels, goto, labelled while, if and await |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java` | the call-record action of a `calls` operation |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | the pc variable, the step actions, `Terminating` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/ModelAnalysis.java` | the refusals of a body with labels and await |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java` | `CallRecords`, `Goto`, `Step` |

Sync commit: `902730b8`. `613c6113` changed the covered code: the init operation stops with an `Assert` where USE refuses an assignment or a link, a parameter that the body assigns can be undefined, an equality reads the types that the model builds, and the reserved words come from SANY and TLC. No body of this check assigns a parameter or inserts a link in the init operation. The check passes, and no broken variant was rerun. Before it, the sync commit was `7a89f5bf`. #308 to #313 (`f3f8c371`, `f8f9c34a`) and `7a89f5bf` changed the covered code. In the generated text of the bodies, the names that two branches bind now carry different numbers, and the check passes. The broken variant matched a line of `BodyLowering` that had changed. It is repaired and fails the check again: 134 findings in 92 cases. Before it, the sync commit was `bc25c217`. #305 and #299 (merged at `0df0a508`) changed the covered code. An invariant binds each of its context variables, a variable with no binding is a `PluginError`, a body keeps its declared variables, the target of `new` is a frame variable, a parameter of the init operation is refused, and an operand that the spec prints more than once is bound once in a `LET`. The models of this check keep their steps and properties. `bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-labels` PASSED in 160 s. The broken jar of `make-broken-jar.sh` fails the check with 134 findings. Before it, the sync commit was `64c3278a`. Round 2 of U18a (`5d8191be`) changed `StateLowering` and `Emitter`: the parameters of a settings step keep the declaration order, and a Boolean parameter with no setting ranges over `{FALSE, TRUE, Undef}` with a possibly undefined local. No model of this check has a settings step with a Boolean parameter or with two parameters, so the generated text of its models is the same and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-labels`, PASSED in 187.1 s, nine targets in parallel). No broken variant was rerun: the steps and the checked text are unchanged, so the last broken variant still covers them. Before it, the sync commit was `a2db247b`. U18a changed `Emitter` and `StateLowering`. The plugin writes a settings step with a parameter as a step operator, and a Boolean parameter with no `param_<name>` setting ranges over `{TRUE, FALSE}`. The models of this check have no settings step with a parameter, so the TLA+ of every case is the same text and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-labels`, PASSED in 91.3 s). No broken variant was rerun: the steps of the model are unchanged, so the last broken variant still covers them. Before it, the sync commit was `4c26f9cf`. U16 round 5 changed the covered files in two places. `Emitter` puts each step operator of a call record or process set in `GeneratedSpec.sources`, a map that no generated line reads, and `TlcRunner.readGraph` cuts each edge label of TLC's graph at its first parenthesis. The generated TLA+ text and the reading of TLC's messages are the same, so the steps of a labelled body did not change, and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-labels`, PASSED in 111 s). No broken variant was rerun: the steps and the checked text are unchanged, so the last broken variant still covers them. Before it, the sync commit was `1dadbe8d`. U16 round 3 changed `Emitter` and `StateLowering`. `Emitter` adds the keys `<action>_next` to the map of action sources, which no generated line reads. `StateLowering` and `Refusals` record the element being lowered as the owner of each refusal, and the lowered model is the same. The generated TLA and the values the check compares did not change, so the model's steps did not change. The Bazel target of this skill passes on this commit in 125 s. Earlier sync: U16 (the slice) changed `Ir`, `Emitter`, `StateLowering`, `CheckPlanner`, `TlcRunner` and `Reporter`. The Bazel target of this skill passes on the new jar in 176 s: the graph of the labelled bodies is still USE's graph. TLC now runs with `-dump dot,actionlabels`, which does not change the states or edges the check compares. Nothing the skill describes changed. Before it, the sync commit was `91ebaa76`. This commit only drops comments from the covered files, so the check was not rerun on it. The sync commit before it was `57755125`. U15 (`57755125`) gave each outcome of `tla` its own exit status and a verdict file. The `Emitter` now records the action names of `Next` for the verdict file and the scope line, and the shell and the runner changed their reports. The spec text that the check judges did not change, and the check passed on the U15 jar: PASS 92 cases, 538 states. Before it, the sync commit was `cef14962`, which changes only comments in the covered files, after `983ba30a`, at which the skill was rerun. U14 adds `leftAlone` to `StateLowering` and the undefined-collection rule of a quantifier to `Emitter`. No body of this skill holds a quantifier, and the call records and the labelled body steps are unchanged. The check passes on the U14 jar with 92 cases and 538 states in USE's graphs (measured). To see whether the covered code changed since the sync commit, run this command.

```sh
git diff <sync commit> -- plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/ModelAnalysis.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java
```

When it shows a change, read the change, run the check, and extend the scope if the change adds a construct. Move the sync commit only after the check passes on the new commit, or after every finding is known.
