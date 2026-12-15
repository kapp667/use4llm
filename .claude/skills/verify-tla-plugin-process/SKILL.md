---
name: verify-tla-plugin-process
description: Check that the TLA+ the plugin generates for two `process` operations has the states, the transitions and the deadlocks that USE reaches with `step p1` and `step p2`. For 17 pairs of bodies with labels, `await`, `goto`, assignment, `either` and `with`, from 3 start values, a breadth-first search through the real USE shell is compared with TLC's graph of the generated spec. Use after any change to BodyLowering.lowerProcess, StateLowering, Emitter (the process variables, step actions, Terminating, either and with), ModelAnalysis, CheckPlanner or Ir.Processes, or when asked whether a generated process means what USE's `step p` means.
---

# Verify that the generated processes reach USE's states

The USE home is `bazel-bin/use-assembly/use_home`, built by `bazel build //use-assembly:use_home`. The plugin jar is `bazel-bin/use-assembly/use_home/lib/plugins/TlaPlugin.jar`. `<tla2tools.jar>` is the pinned TLC jar. Paths are relative to the repository root.

## The promise

For every pair of process bodies of the scope, the states that USE reaches by `step p1` and `step p2` in every order are the states of TLC's graph of the generated spec. The same holds for the moves between states. USE runs a step with `either` or `with` as `step p c1 c2 ...`. Every choice list that USE accepts is a move, so the check tries every branch and every element of a range. TLC reports a deadlock in a state exactly when USE has a state where both processes are not done and neither can step.

If it breaks, the user checks an invariant on a spec that reaches a state USE never reaches, or that misses one USE reaches. TLC then says the invariant holds or fails when the opposite is true. A spec without its final stutter makes TLC report a deadlock on every run that ends well, and the user learns to ignore the report. Nothing on the console says so.

## Tools and why

No verifier runs on the plugin's Java code, so the check runs the real artifacts on every case. Two sides, written apart:

- USE's side. The real USE shell runs the commands. A breadth-first search starts from the objects after setup and runs `step p1` and `step p2` in every state. One shell run covers one level of the search for every case. A bare `step` lists each process (`at label L`, `blocked at await G`, `is done`) and a query reads the attributes. A process can step in a state when it is not done and its `step` does not leave it blocked.
- TLC's side. The real shell with the plugin jar writes the spec (`tla out`). TLC runs on it with `-dump dot` and deadlock checking off, so that the graph is complete. The check fails first if the cfg does not ask for deadlock checking (`CHECK_DEADLOCK TRUE`). A state of the graph with no outgoing edge is where TLC would report a deadlock.

The projection is written from the USE model, not from the plugin. A state is `(n, free, t1, t2, pc1, pc2)`: the attributes `n` and `free` of the shared object `c`, the attribute `t` of each process, and the position of each process. A position is a label, or `Done`. USE's `blocked at await G` is the label of the step of the body that opens with `await G`: the step does not run, so the process stays at its label. The check reads that label from the body of the case. On TLC's side the position is the value of the process's pc variable. Each class holds one process, so the pool value `A0_1` carries no extra information and the variables are read by name.

A transition is a move from one state to another by one step. A step that leaves the state unchanged is not a transition, and the stutter that ends a finished run is not one either, on both sides.

The check runs a step whose body has `either` or `with` once per list of choice numbers. A list holds 0 to k numbers, where k is the number of `either` and `with` in the step. Each number is 1 to 2 for an `either`, and 1 to 3 when the step has a `with`. USE refuses a list that is too short (`The step needs a choice`), too long (`Step of p used 1 of its 2 choices`) or out of range. It also refuses a list whose chosen branch or body has a false `await` (`the chosen branch is disabled`). A refused list leaves the process at its label and changes nothing. So a step with choices ran when the process left its label, and its move is the state it reached. TLC's side needs no choice numbers, because `\/` and `\E` give every successor.

Local variables are out of scope, so the bodies keep their data in attributes (`t` is an attribute of the process class). Every state is then visible to USE's query.

## Run it

```sh
python3 -I .claude/skills/verify-tla-plugin-process/process_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR] [--only PAIR]
```

It prints `PASS <n> cases, <s> states, <t> transitions and <d> deadlock states in USE's graphs` with exit 0, or one finding per difference, then `FAIL <n> findings in <m> cases`, with exit 1. It exits 2 with `missing input: <path>` when an input is absent, or `FAIL <case>: USE: unreadable ...` when the shell output cannot be read. `--only` runs one pair (`race`, `locked`, ...). `--keep DIR` keeps the generated models, commands and the shell transcripts. It needs no privilege and writes only to a temporary folder, which it removes. Java 21 is required.

Measured at the U7 head, two runs on 4 cores with `--jobs 4` took 36 s and 34 s wall. `ci.sh` also uses 4 jobs on 4 cores. Each run covered 51 cases, 828 states, 1008 transitions and 26 deadlock states. Before U7 the 30 cases took 23 s and 22 s. In CI, `TlaPluginSkillsIT` runs `ci.sh` as one dynamic test. `ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>` runs it with `--jobs` set to the core count.

Read each failure with the pstack `/statechart` skill when you need the path of steps behind a state.

## The scope

- Two processes over one object `c` with `Integer n` and `Boolean free`. Process `p1` is the object of class `A<i>`, `p2` of class `B<i>`, each with `c : Counter` and `t : Integer`, and one `process run()`. `p1` and `p2` may have different bodies. The model that the plugin reads builds the objects in `World::setup`. The model that the shell reads builds them with commands. Both model texts are generated from the same body.
- A body is a list of steps `label L: [await G;] statements`. USE requires a process body to start with a label. The statements are assignments to `n`, `free` and `t`, `if ... then goto L end`, and several statements in one step.
- The bodies, with `N` for `self.c.n` and `FREE` for `self.c.free`:
  - `race`: `Read: t := N` then `Write: N := t + 1`. The lost update.
  - `locked`: `Acq: await FREE; FREE := false`, then `Read`, `Write`, `Rel: FREE := true`.
  - `wait`: `V: N := N + 1`, then `W: await FREE; N := N + 10`. A process that waits for another to open the gate.
  - `open`: `R: t := N`, then `S: FREE := true`.
  - `goto-loop`: `S: N := N + 1`, `F: if N < 3 then goto S end`, `E: t := N`. A goto back, and a fall through when the condition is false.
  - `await-loop`: `S: await N < 2; N := N + 1`, `F: if N < 2 then goto S end`. A goto to a step that opens with an await.
  - `two-awaits`: `A: await FREE; FREE := false`, then `B: await N > 0; N := N - 1; FREE := true`.
  - `atomic`: one step `A: N := N + 1; t := N`.
  - `either`: `E: either await FREE; FREE := false | N := N + 1 end`, then `R: t := N`. A branch opened by an await, and a branch with none.
  - `with`: `W: with v in Set{1, 2} - Set{N, N + 1} do await v > N; t := v; N := v end`, then `X: t := t + 1`. A range that depends on the state and is empty for `n = 1`, and a body opened by an await, false for `n = 2`.
  - `wide`: `W: with v in Set{1, 2, 3} - Set{N} do t := v; N := N + v end`. A range of 3 elements.
  - `nested`: `P: either await FREE; with v in Set{1, 2} - Set{t} do t := v; N := N + v end | await N < 2; N := N + 1 end`, then `Q: FREE := true`. A `with` inside an `either` branch that an await opens, and a second branch opened by an await.
- Pairs: `race` with `race`, `locked` with itself and with `race`, `wait` with itself and with `open`, `goto-loop` with itself, `await-loop` with itself and with `goto-loop`, `two-awaits` with itself, `atomic` with `race`: 10 pairs. Seven pairs hold choices: `either` with itself and with `race`, `with` with itself and with `either`, `with-wide-race`, `nested` with itself and with `open`: 17 pairs in all.
- Start values `(n, free)`: `(0, false)`, `(0, true)`, `(1, true)`. 51 cases in all. In each case USE's search tries `step p1` and `step p2` in every state, so every order of the steps is covered, up to the state graph's own bound (every loop ends by its condition).
- Deadlocks occur, measured on USE's side, with the gate closed in `locked`, `locked-race` and `wait`. They also occur in `await-loop` and `await-loop-goto` once `n` reaches 2, and in `two-awaits`. The other pairs have none, and their finished runs must not count as deadlocks.

### Cuts

- Each await has its own guard text inside a body, so that USE's `blocked at await G` names the step. Two steps with the same guard text in one body are not in the scope.
- No `declare` local, parameter, precondition, `fair process` or procedure call. The unit's claims judge fairness. Procedure calls are the scope of a later unit, which extends this skill.
- A step holds at most one `either` or one `with` per level. An `either` inside a `with` body, two choices in a row inside one step and a `with` over an element that is itself a Set are not in the scope. The nested case is a `with` inside an `either` branch.
- A step with a choice has no step-level await (`await` first, then `either`). The await that opens a branch or a body is inside the choice.
- The `any` expression (`AnyOf`) is not in the scope. The unit's claim C1 judges it with `pick.use` against a hand-written probe.
- Every state of a spec is a state after `World::setup`. The set of processes is fixed: one object per process class.
- The program counter of a body whose first statement is not a label is not covered: USE refuses such a body.
- Whether TLC itself is right.

## The broken variants

`make-broken-jar.sh <USE home> <plugin jar> <broken jar> [terminating|await|either|branch-await|with-await]` patches `Emitter.java` in a scratch folder and replaces the class in a copy of the jar. The checkout stays unchanged. It prints a message when the line it breaks has moved. Update the script then.

```sh
.claude/skills/verify-tla-plugin-process/make-broken-jar.sh <USE home> <plugin jar> <broken jar>
python3 -I .claude/skills/verify-tla-plugin-process/process_check.py <USE home> <broken jar> <tla2tools.jar> --jobs 4
```

- `terminating` (the default) leaves `Terminating` out of `Next`. The spec parses and TLC runs. Measured, the check exits 1 with `FAIL 150 findings in 51 cases` (`FAIL 55 findings in 30 cases` before U7). With `--only race` it prints `race/n=0/free=false: TLC reports a deadlock in (2, False, 0, 1, 'Done', 'Done'), a process of USE can step or both are done`, with 9 findings in 3 cases, one for each state where both processes are done. A run that ends well is then a deadlock for TLC. The states and transitions still match, so only the deadlock comparison catches it.
- `await` drops the await of every process step, so a blocked process steps. Measured, the check exits 1 with `FAIL 499 findings in 51 cases`. One finding is `locked/n=0/free=false: TLC reaches (2, False, 0, 1, 'Rel', 'Rel'), USE has no such state`. Both processes took the lock.
- `either` keeps only the first branch of every `either`. Measured, the check exits 1 with `FAIL 469 findings in 51 cases`. With `--only either` it exits 1 with `FAIL 127 findings in 3 cases`, and the first finding is `either/n=0/free=false: USE reaches (1, False, 0, 0, 'E', 'R') (by p2 2), TLC has no such state`. Choice 2 of USE takes the branch `N := N + 1`, which the spec lost.
- `branch-await` drops the await that opens an `either` branch, so a branch that USE refuses runs in the spec. Measured, the check exits 1 with `FAIL 259 findings in 51 cases`. With `--only nested` it exits 1 with `FAIL 120 findings in 3 cases`: `nested/n=0/free=false: TLC moves (1, False, 0, 0, 'Q', 'P') to (3, False, 0, 2, 'Q', 'Q'), USE has no such transition`.
- `with-await` drops the await that opens a `with` body, so an element that USE refuses is chosen in the spec. Measured, the check exits 1 with `FAIL 58 findings in 51 cases`. With `--only with` it exits 1 with `FAIL 44 findings in 3 cases`: `with/n=0/free=true: TLC moves (2, True, 0, 3, 'W', 'Done') to (1, True, 1, 3, 'X', 'Done'), USE has no such transition`.

The unbroken jar passes every run.

## Read a failure

- `TLC reaches S, USE has no such state`: the spec has a state that USE does not. A process stepped past an await that is false, or a label is a step where USE runs on, or a goto went to the wrong label.
- `USE reaches S (by <steps>), TLC has no such state`: USE reaches a state the spec cannot. The steps are the shortest path that USE gave: for example, a step that the spec forbids, or an assignment that the spec drops.
- `USE moves A to B, TLC has no such transition` and the reverse: both have the states but a step goes somewhere else.
- `TLC reports a deadlock in S, a process of USE can step or both are done`: a state with no step in the spec. Both done and no `Terminating` stutter is the usual cause. `no process of USE can step in S, TLC finds a step` is the reverse: the spec lets a process through where USE blocks it.
- `the plugin wrote no spec`: the plugin refused the body. The line after it is the shell's own error. A body of the scope that the plugin refuses is a finding.
- `the cfg does not check deadlock`: the generated cfg lost `CHECK_DEADLOCK TRUE`, so TLC would report no deadlock.
- `TLC failed`: TLC could not parse or run the spec. The end of its output is in the message.

A reference state can be wrong too. USE's side is the real shell, so a USE bug also shows as a difference. `verify-process` checks `step p` alone against PlusCal probes, and `verify-await` and `verify-goto` check await and goto. Run them when the difference is in USE.

## Not covered

- Locals (`declare`), parameters, preconditions, `fair process` and liveness, procedure calls, `refines atomic` and `oclIsEnabled`. The `any` expression, two choices in one branch, and the order of the elements of a range. TLC's `\E` has no order, and the check compares sets of states, so USE's order only picks which list reaches which state. The unit's claims judge fairness and the loop with hand-written PlusCal.
- More than two processes, more than one object per process class, and a process class created after the initial state (refused with `LATE_PROCESS_CREATION`).
- The refusals `AWAIT_NOT_FIRST`, `PROCESS_WITHOUT_INIT` and `LATE_PROCESS_CREATION`: the `verify-tla-plugin` journeys drive the first two.
- Whether TLC itself is right.

## Coverage record

| File | Covered part |
|---|---|
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java` | the cut of a process body into steps at labels, goto, if and a step that opens with an await, and `either` and `with` with the await that opens a branch or a body |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java` | the lowering of a `process` operation to `Ir.Processes` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | the pc variable of a process class, its step actions, `Terminating`, and the disjunction of an `either` and the `\E` of a `with` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/ModelAnalysis.java` | the process refusals and the process set |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/CheckPlanner.java` | the check plan of a process model, deadlock checking on |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java` | `Processes`, `Goto`, `Step`, `Either`, `Branch`, `With` |

Sync commit: `f8e27ac1`. U7 added `either` and `with` to this skill's scope, and the check passes on the U7 jar through `it_TlaPluginSkillsIT`. To see whether the covered code changed since the sync commit, run this command.

```sh
git diff <sync commit> -- plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/ModelAnalysis.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/CheckPlanner.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java
```

When it shows a change, read the change and run the check. Extend the scope if the change adds a construct. U8 adds procedures. Move the sync commit only after the check passes on the new commit, or after every finding is known.
