---
name: verify-tla-plugin-process
description: Check that the TLA+ the plugin generates for two `process` operations has the states, the transitions and the deadlocks that USE reaches with `step p1` and `step p2`. For 24 pairs of bodies with labels, `await`, `goto`, assignment, `either`, `with` and procedure calls (a call and return, a nested call, a call in a loop or a branch, two processes that call one procedure), from 3 start values, a breadth-first search through the real USE shell is compared with TLC's graph of the generated spec. Two more pairs hold a procedure call inside an `either` branch or a `with` body, which USE fails: the check passes only when the plugin refuses with `UNKNOWN_STATEMENT` and USE fails every step that reaches the call. Two lock toys also check `p.oclIsEnabled()` in every reachable state, 9 and 5 states. USE's value must equal the `ENABLED` that TLC evaluates on the generated spec. Use after any change to BodyLowering.lowerProcess, StateLowering, Emitter (the process variables, step actions, Terminating, either, with, the call and return of a procedure, and ENABLED in an invariant), ExprLowering.formula, ModelAnalysis, CheckPlanner or Ir.Processes and Ir.Formula, or when asked whether a generated process means what USE's `step p` means.
---

# Verify that the generated processes reach USE's states

The USE home is `bazel-bin/use-assembly/use_home`, built by `bazel build //use-assembly:use_home`. The plugin jar is `bazel-bin/use-assembly/use_home/lib/plugins/TlaPlugin.jar`. `<tla2tools.jar>` is the pinned TLC jar. Paths are relative to the repository root.

## The promise

For every pair of process bodies of the scope, the states that USE reaches by `step p1` and `step p2` in every order are the states of TLC's graph of the generated spec. The same holds for the moves between states. USE runs a step with `either` or `with` as `step p c1 c2 ...`. Every choice list that USE accepts is a move, so the check tries every branch and every element of a range. TLC reports a deadlock in a state exactly when USE has a state where both processes are not done and neither can step.

For the lock toys of `enabled/`, the value of `p.oclIsEnabled()` in each state of USE's graph is the value of the invariant `EnP1` or `EnP2` that the plugin generates, `ENABLED W_run_can(w)`, in the same state of TLC's graph. `oclIsEnabled()` is true when some step of the process can run from its current label, and `ENABLED` of the whole process action says the same. The first step alone is not enough. A worker at `Crit` can move while its first step `Acq` cannot.

If it breaks, the user checks an invariant on a spec that reaches a state USE never reaches, or that misses one USE reaches. TLC then says the invariant holds or fails when the opposite is true. A spec without its final stutter makes TLC report a deadlock on every run that ends well, and the user learns to ignore the report. Nothing on the console says so.

## Tools and why

No verifier runs on the plugin's Java code, so the check runs the real artifacts on every case. Two sides, written apart:

- USE's side. The real USE shell runs the commands. A breadth-first search starts from the objects after setup and runs `step p1` and `step p2` in every state. One shell run covers one level of the search for every case. A bare `step` lists each process (`at label L`, `blocked at await G`, `is done`) and a query reads the attributes. A process can step in a state when it is not done and its `step` does not leave it blocked. The check reads the shell's standard output and error as one stream, so each `Error:` line stays with its step. The refused pairs read it to see that USE fails the call.
- TLC's side. The real shell with the plugin jar writes the spec (`tla out`). TLC runs on it with `-dump dot` and deadlock checking off, so that the graph is complete. The check fails first if the cfg does not ask for deadlock checking (`CHECK_DEADLOCK TRUE`). A state of the graph with no outgoing edge is where TLC would report a deadlock.

The projection is written from the USE model, not from the plugin. A state is `(n, free, t1, t2, pc1, pc2)`: the attributes `n` and `free` of the shared object `c`, the attribute `t` of each process, and the position of each process. A position is a label, or `Done`. Inside a procedure the position is the procedure's label. USE prints `at label Rd in Counter::add3` and the spec's pc is `Rd`. A nested call prints a second `in`, which the projection drops. The stack of return points, the receiver, the parameters and the locals of a procedure are not in the projection, because USE prints none of them. USE's `blocked at await G` is the label of the step of the body that opens with `await G`: the step does not run, so the process stays at its label. The check reads that label from the body of the case. On TLC's side the position is the value of the process's pc variable. Each class holds one process, so the pool value `A0_1` carries no extra information and the variables are read by name.

A transition is a move from one state to another by one step. A step that leaves the state unchanged is not a transition, and the stutter that ends a finished run is not one either, on both sides.

The check runs a step whose body has `either` or `with` once per list of choice numbers. A list holds 0 to k numbers, where k is the number of `either` and `with` in the step. Each number is 1 to 2 for an `either`, and 1 to 3 when the step has a `with`. USE refuses a list that is too short (`The step needs a choice`), too long (`Step of p used 1 of its 2 choices`) or out of range. It also refuses a list whose chosen branch or body has a false `await` (`the chosen branch is disabled`). A refused list leaves the process at its label and changes nothing. So a step with choices ran when the process left its label, and its move is the state it reached. TLC's side needs no choice numbers, because `\/` and `\E` give every successor.

The local variables of a process are out of scope, so the bodies keep their data in attributes (`t` is an attribute of the process class). Every state is then visible to USE's query.

A procedure's local is the exception, because USE's query cannot read it. Two histories can reach one projected state with different locals. The lost update is the example: each process has read `n`, one before the other wrote, and both stand at the write with the same `n`. A search that keeps one history per projected state misses the steps of the other. So the search keeps one node for each projected state and, per process, the global states before the steps it took since it entered a procedure. The locals are a function of those states. The check also counts USE's states told apart by what each process can do next. When a case states a count, TLC's distinct states must equal it (19 and 39 below).

## Run it

```sh
python3 -I .claude/skills/verify-tla-plugin-process/process_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR] [--only PAIR]
```

It prints `PASS <n> cases, <s> states, <t> transitions and <d> deadlock states in USE's graphs` with exit 0, or one finding per difference, then `FAIL <n> findings in <m> cases`, with exit 1. It exits 2 with `missing input: <path>` when an input is absent, or `FAIL <case>: USE: unreadable ...` when the shell output cannot be read. `--only` runs one pair (`race`, `locked`, ...). `--keep DIR` keeps the generated models, commands and the shell transcripts. It needs no privilege and writes only to a temporary folder, which it removes. Java 21 is required.

Measured, `ci.sh` on 4 cores took 86 s wall. It covers 80 cases, the 78 pairs and the 2 lock toys, 1581 states, 2076 transitions and 33 deadlock states. `--only enabled` runs the two toys alone in 7 s. Each of the 6 refused cases counts its start state, where no process can step. Without the refused cases, the 72 cases took 58 s. With only the first 51 cases, the run took 36 s and 34 s, and with the first 30 cases, 23 s and 22 s. In CI, `TlaPluginSkillsIT` runs `ci.sh` as one dynamic test. `ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>` runs it with `--jobs` set to the core count.

Read each failure with the pstack `/statechart` skill when you need the path of steps behind a state.

## The enabled toys

`enabled/lock.use` is two workers `p1` and `p2` of class `W` that share a `Lock` with `free` and `n`. `Acq` awaits `free` and takes it. `Crit` runs `either await n = 0; with v in Set{5, 7, 9} do await v > 8; n := v end | await n = 1; n := 0 end`. `Rel` frees the lock. Its invariants `SomeoneCanMove`, `EnP1` and `EnP2` read `oclIsEnabled()` under `W.allInstances()->exists`. `enabled/lock-fail.use` is the same model whose step `Rel` assigns through the unset link `other`, so USE fails the step and undoes it, and `oclIsEnabled()` is false at `Rel`.

- USE's side is a breadth-first search over `step p1` and `step p2`, with one shell run per level. At `Crit` it tries every list `1 1`, `1 2`, `1 3` and `2`. A state is `(pc1, pc2, n, free)`, and each state keeps the two values of `?p.oclIsEnabled()`. A step is a move when the process leaves its label. A state reached twice must give the same two values.
- TLC's side is the spec of `tla out` with the operators `PcOf`, `TheLock` and `Row == PrintT(<<PcOf("p1"), PcOf("p2"), Lock_n[TheLock], Lock_free[TheLock], EnP1, EnP2>>)` appended. Every `INVARIANT` line of the cfg is replaced by `INVARIANT Row`, and deadlock checking is off. `lock-fail.use` has a step that USE refuses. TLC must stop there with the message of that step, and the states then come from `CanSpec`, whose steps are the ones that `ENABLED` reads. The printed rows are the states with the two `ENABLED` values. TLC must find 9 distinct states for `lock.use` and 5 for `lock-fail.use`, the counts of the hand-written PlusCal judges `Lock.tla` and `LockFail.tla` of `verify-process` (its scopes `enabled` and `enabledfail`).
- The two sets of rows must be equal. A row that only USE has, or only TLC has, is a finding.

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
- Procedures are operations of `Counter` with labels. A process step calls one as `self.c.name(args)` in its last statement. A label is unique in a case, across the process bodies and the procedures, because the spec names an action after its label. The procedures:
  - `add(k)`: `declare l : Integer; Rd: l := self.n; Wr: self.n := l + k`. The lost update inside a procedure, as in `ProcRace.tla`.
  - `acquire()`: `Acq: await self.free; self.free := false`. `release()`: `Rel: self.free := true`.
  - `bump(k)`: `Bp: self.n := self.n + k`.
  - `outer(k)`: `O1: self.inner(k); O2: self.n := self.n + 10`, and `inner(k)`: `I1: self.n := self.n + k`. These make a call from a procedure.
- The process bodies that call them:
  - `proc-race`: `Start: c.add(1)`. The call ends the process, and its judge is `ProcRace.tla`.
  - `proc-call`: `Start: c.add(1)`, then `End: t := N`. A return to the next label.
  - `proc`: `Start: c.acquire()`, `Crit: c.add(1)`, `Leave: c.release()`. Its judge is `Proc.tla`. A callee that opens with an await.
  - `proc-nested`: `Start: c.outer(1)`, then `End: t := N`. A call that makes a call, and the return of the inner call to `O2`.
  - `proc-loop`: `Call: c.bump(1)`, `Next: t := t + 1; if t < 2 then goto Call end`, `Fin: free := true`. A call in a loop.
  - `proc-branch`: `Pick: if n < 1 then c.bump(1) end`, then `End: t := N`. A call inside a branch.
- Refused pairs: `proc-either` (`Alt: either self.c.bump(1) | self.c.bump(2) end`, then `End: t := N`) and `proc-with` (`Alt: with v in Set{1, 2} do self.c.bump(v) end`, then `End`), each with itself, from the 3 start values: 6 cases. A refused pair has no graph to compare, because since U16 the plugin cuts the two `run` operations out of the spec with a slice and writes the rest. It agrees only when all of these hold, and each failure is a finding:
  - The `tla: slice` line removes `A0::run(UNKNOWN_STATEMENT),B0::run(UNKNOWN_STATEMENT)`, the two operations that hold the call. A pair whose slice keeps them is a finding, and so is a slice that removes them with another code.
  - Each of `p1` and `p2` has a step that USE fails with the call error. USE gives the other steps the error of a choice list that is too short or out of range, and none runs without an error.
  - USE makes no move: the search reaches one state, the start.
- Procedure pairs: each of `proc-race`, `proc-call`, `proc`, `proc-nested`, `proc-loop` and `proc-branch` with itself, and `proc-nested` with `race`. That is 7 pairs and 21 cases. Two processes call the same procedure in every pair but the last. At the start `(0, true)`, `proc-race` has 19 distinct states in TLC and 19 in USE, and `proc` has 39 and 39. Those are the counts of the judges `ProcRace.tla` and `Proc.tla`, and the check fails when either count differs. The projection merges the states of `proc-race` to 17 on both sides, because states that differ only in the local `l` of `add` print alike.
- Pairs: `race` with `race`, `locked` with itself and with `race`, `wait` with itself and with `open`, `goto-loop` with itself, `await-loop` with itself and with `goto-loop`, `two-awaits` with itself, `atomic` with `race`: 10 pairs. Seven pairs hold choices: `either` with itself and with `race`, `with` with itself and with `either`, `with-wide-race`, `nested` with itself and with `open`: 17 pairs of the first kind.
- Start values `(n, free)`: `(0, false)`, `(0, true)`, `(1, true)`. That is 51 cases for the first 17 pairs, 72 with the procedure pairs, and 78 with the refused pairs. In each case USE's search tries `step p1` and `step p2` in every state, so every order of the steps is covered, up to the state graph's own bound (every loop ends by its condition).
- Deadlocks occur, measured on USE's side, with the gate closed in `locked`, `locked-race` and `wait`. They also occur in `await-loop` and `await-loop-goto` once `n` reaches 2, and in `two-awaits`. The other pairs have none, and their finished runs must not count as deadlocks.

### Cuts

- Each await has its own guard text inside a body, so that USE's `blocked at await G` names the step. Two steps with the same guard text in one body are not in the scope.
- No `declare` local of a process, no precondition and no `fair process`. The unit's claims judge fairness. The parameter and the local of a procedure are in the scope only through the state they write, which is `n`.
- A call is the last statement of its step, in the step itself or inside an `if` branch. A call inside an `either` branch or a `with` body has no spec to compare. USE fails it when the step runs (`Procedure ... is called from ..., which no label, goto or end of a loop turn or body follows`) and undoes the step, so the check covers it as a refusal, below.
- No recursive procedure, procedure with a result, tail call or unlabelled callee. The plugin refuses them, and the `verify-tla-plugin` journey `procedure-recursive-refused` drives the first.
- A step holds at most one `either` or one `with` per level. An `either` inside a `with` body, two choices in a row inside one step and a `with` over an element that is itself a Set are not in the scope. The nested case is a `with` inside an `either` branch.
- A step with a choice has no step-level await (`await` first, then `either`). The await that opens a branch or a body is inside the choice.
- The `any` expression (`AnyOf`) is not in the scope. The unit's claim C1 judges it with `pick.use` against a hand-written probe.
- Every state of a spec is a state after `World::setup`. The set of processes is fixed: one object per process class.
- The program counter of a body whose first statement is not a label is not covered: USE refuses such a body.
- Whether TLC itself is right.

## The broken variants

`make-broken-jar.sh <USE home> <plugin jar> <broken jar> [terminating|await|either|branch-await|with-await|return-done|choice-call|enabled-first]` patches `Emitter.java` (`BodyLowering.java` for `choice-call`) in a scratch folder and replaces the class in a copy of the jar. The checkout stays unchanged. It prints a message when the line it breaks has moved. Update the script then.

```sh
.claude/skills/verify-tla-plugin-process/make-broken-jar.sh <USE home> <plugin jar> <broken jar>
python3 -I .claude/skills/verify-tla-plugin-process/process_check.py <USE home> <broken jar> <tla2tools.jar> --jobs 4
```

Make the variants `enabled-first`, `enabled-true` and `enabled-outside` the same way, with the name as the last argument of `make-broken-jar.sh`.

- `terminating` (the default) leaves `Terminating` out of `Next`. The spec parses and TLC runs. Measured, the check exits 1 with `FAIL 150 findings in 51 cases` (`FAIL 55 findings in 30 cases` before U7). With `--only race` it prints `race/n=0/free=false: TLC reports a deadlock in (2, False, 0, 1, 'Done', 'Done'), a process of USE can step or both are done`, with 9 findings in 3 cases, one for each state where both processes are done. A run that ends well is then a deadlock for TLC. The states and transitions still match, so only the deadlock comparison catches it.
- `await` drops the await of every process step, so a blocked process steps. Measured, the check exits 1 with `FAIL 499 findings in 51 cases`. One finding is `locked/n=0/free=false: TLC reaches (2, False, 0, 1, 'Rel', 'Rel'), USE has no such state`. Both processes took the lock.
- `either` keeps only the first branch of every `either`. Measured, the check exits 1 with `FAIL 469 findings in 51 cases`. With `--only either` it exits 1 with `FAIL 127 findings in 3 cases`, and the first finding is `either/n=0/free=false: USE reaches (1, False, 0, 0, 'E', 'R') (by p2 2), TLC has no such state`. Choice 2 of USE takes the branch `N := N + 1`, which the spec lost.
- `branch-await` drops the await that opens an `either` branch, so a branch that USE refuses runs in the spec. Measured, the check exits 1 with `FAIL 259 findings in 51 cases`. With `--only nested` it exits 1 with `FAIL 120 findings in 3 cases`: `nested/n=0/free=false: TLC moves (1, False, 0, 0, 'Q', 'P') to (3, False, 0, 2, 'Q', 'Q'), USE has no such transition`.
- `return-done` sends the return of a procedure to the end of the process instead of the label after the call (`Emitter.ret` sets the pc to `Done`). Measured, the check exits 1 with `FAIL 1659 findings in 72 cases`. With `--only proc-call` it exits 1 with `FAIL 252 findings in 3 cases`, and the first is `proc-call/n=0/free=false: USE reaches (1, False, 0, 0, 'End', 'End') (by p1 ; p1 ; p2 ; p2 ; p1 ; p2), TLC has no such state`. USE runs on to `End` and the spec ends the process. With `--only proc` it exits 1 with `FAIL 191 findings in 3 cases`. With `--only proc-race` it still passes, because the call ends the process and the label after it is `Done`. The unbroken jar passes each of these runs.
- `with-await` drops the await that opens a `with` body, so an element that USE refuses is chosen in the spec. Measured, the check exits 1 with `FAIL 58 findings in 51 cases`. With `--only with` it exits 1 with `FAIL 44 findings in 3 cases`: `with/n=0/free=true: TLC moves (2, True, 0, 3, 'W', 'Done') to (1, True, 1, 3, 'X', 'Done'), USE has no such transition`.
- `choice-call` removes the refusal of a procedure call inside an `either` or a `with` (`BodyLowering.inChoice`), so the plugin lowers a call that USE fails. Measured, the check exits 1 with `FAIL 3 findings in 3 cases` for each of `--only proc-either` and `--only proc-with`: `proc-either/n=0/free=false: the plugin wrote a spec, it must refuse with UNKNOWN_STATEMENT: USE fails the call`.
- `enabled-first` makes `ENABLED` read only the first step of the process: `Emitter` writes `W_run_can_Acq` where it writes `W_run_can`. Measured, with `--only enabled` the check exits 1 with `FAIL 12 findings in 2 cases`. For `lock.use` the four states where a worker can move but not at `Acq` differ. One pair is `enabled-lock: USE has ('Crit', 'Acq', 0, False, True, False), TLC has no such row` and `TLC has ('Crit', 'Acq', 0, False, False, False), USE has no such row`. The unbroken jar passes the same run with 9 and 5 states.
- `enabled-true` writes `TRUE` for `ENABLED`, and `enabled-outside` drops the refusal of `oclIsEnabled()` outside an invariant. Measured, `enabled-true` with `--only enabled` exits 1 with `FAIL 24 findings in 2 cases`, and one finding is `enabled-lock-fail: TLC has ('Crit', 'Acq', 0, False, True, True), USE has no such row`. The `verify-tla-plugin` journeys `enabled-invariant-violated` and `enabled-refused` fail on these two jars.

The unbroken jar passes every run.

## Read a failure

- `TLC reaches S, USE has no such state`: the spec has a state that USE does not. A process stepped past an await that is false, or a label is a step where USE runs on, or a goto went to the wrong label.
- `USE reaches S (by <steps>), TLC has no such state`: USE reaches a state the spec cannot. The steps are the shortest path that USE gave: for example, a step that the spec forbids, or an assignment that the spec drops.
- `USE moves A to B, TLC has no such transition` and the reverse: both have the states but a step goes somewhere else.
- `TLC reports a deadlock in S, a process of USE can step or both are done`: a state with no step in the spec. Both done and no `Terminating` stutter is the usual cause. `no process of USE can step in S, TLC finds a step` is the reverse: the spec lets a process through where USE blocks it.
- `the plugin wrote no spec` or `the plugin printed no slice line`: the plugin refused the whole model, or printed nothing. The text after it is the shell's own error. A body of the scope that the plugin removes or refuses is a finding. The refused pairs `proc-either` and `proc-with` are the exception: the removal of their `run` operations is the expected result.
- `the plugin kept the operations with the call`, or `the slice line lacks UNKNOWN_STATEMENT`: the plugin lowers a procedure call inside an `either` or a `with`, which USE fails, or removes it with another code.
- `no step of p1 reached the call and failed with the refusal USE gives`, `USE ran without an error` and `USE made a move`: USE's side of a refused pair is not what the pair says. Read the shell transcript with `--keep`.
- `the cfg does not check deadlock`: the generated cfg lost `CHECK_DEADLOCK TRUE`, so TLC would report no deadlock.
- `TLC failed`: TLC could not parse or run the spec. The end of its output is in the message.

A reference state can be wrong too. USE's side is the real shell, so a USE bug also shows as a difference. `verify-process` checks `step p` alone against PlusCal probes, and `verify-await` and `verify-goto` check await and goto. Run them when the difference is in USE.

## Not covered

- The scope line of a run. A labelled step of a call record or a process is an operator `<action>_<label>`, which no entry of `GeneratedSpec.sources` names, so `tla -check` reports its operation as never enabled and ends in a partial pass (found at `1dadbe8d`, journey `labelled-body-lowered` of `verify-tla-plugin`). This check judges the graph, not the scope line.
- The locals (`declare`) of a process, preconditions, `fair process` and liveness, and `refines atomic`. The values of a procedure's parameters and locals, which USE does not print. They show through `n`. A call inside an `either` branch or a `with` body that a label, a goto or the end of the step would follow (USE accepts no position inside a choice), a `goto` after a call, a callee with no label, and the refusals of recursion, a result and a tail call. The `any` expression, two choices in one branch, and the order of the elements of a range. TLC's `\E` has no order, and the check compares sets of states, so USE's order only picks which list reaches which state. The unit's claims judge fairness and the loop with hand-written PlusCal.
- `oclIsEnabled()` outside the two lock toys. In a step body, an `await`, a precondition or a query it is refused with `ENABLED_OUTSIDE_INVARIANT`, which the unit's claims cover. The toys use `exists` over `allInstances()` and `and`. The claims alone cover `or`, `not`, `implies` and `forAll`.
- More than two processes, more than one object per process class, and a process class created after the initial state (refused with `LATE_PROCESS_CREATION`).
- The refusals `AWAIT_NOT_FIRST`, `PROCESS_WITHOUT_INIT` and `LATE_PROCESS_CREATION`: the `verify-tla-plugin` journeys drive the first two.
- Whether TLC itself is right.

## Coverage record

| File | Covered part |
|---|---|
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java` | the cut of a process body into steps at labels, goto, if and a step that opens with an await, `either` and `with` with the await that opens a branch or a body, a call statement with the label after it, and the refusal of a procedure call inside `either` and `with` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java` | the lowering of a `process` operation and the procedures it calls to `Ir.Processes`, and of an invariant to a formula |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/ExprLowering.java` | `formula`: `oclIsEnabled()` on a variable under and, or, not, implies and `exists` or `forAll` over `allInstances()`, and the refusal of `oclIsEnabled()` elsewhere |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | the pc variable of a process class, its step actions, `Terminating`, the disjunction of an `either`, the `\E` of a `with`, and the stack, the call and the return of a procedure, and `ENABLED` of a process action in an invariant |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/ModelAnalysis.java` | the process refusals, the process set and the refusal of a recursive procedure |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/CheckPlanner.java` | the check plan of a process model, deadlock checking on |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java` | `Processes`, `Goto`, `Step`, `Either`, `Branch`, `With`, `Procedure`, `ProcCall`, `Formula`, `EnabledOf` |

Sync commit: `bc25c217`. #305 and #299 (merged at `0df0a508`) changed the covered code. An invariant binds each of its context variables, a variable with no binding is a `PluginError`, a body keeps its declared variables, the target of `new` is a frame variable, a parameter of the init operation is refused, and an operand that the spec prints more than once is bound once in a `LET`. A local of a call record can now be bound in a `LET`, and the models of this check keep their steps. `bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-process` PASSED in 278 s. The broken variant `await`, on `--only locked`, fails the check with 243 findings. Before it, the sync commit was `64c3278a`. Round 2 of U18a (`5d8191be`) changed `StateLowering` and `Emitter`: the parameters of a settings step keep the declaration order, and a Boolean parameter with no setting ranges over `{FALSE, TRUE, Undef}` with a possibly undefined local. No model of this check has a settings step with a Boolean parameter or with two parameters, so the generated text of its models is the same and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-process`, PASSED in 196.8 s, nine targets in parallel). No broken variant was rerun: the steps and the checked text are unchanged, so the last broken variant still covers them. Before it, the sync commit was `a2db247b`. U18a changed `Emitter` and `StateLowering`. The plugin writes a settings step with a parameter as a step operator, and a Boolean parameter with no `param_<name>` setting ranges over `{TRUE, FALSE}`. The models of this check have no settings step with a parameter, so the TLA+ of every case is the same text and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-process`, PASSED in 213.4 s). No broken variant was rerun: the steps of the model are unchanged, so the last broken variant still covers them. Before it, the sync commit was `4c26f9cf`. U16 round 5 changed the covered files in two places. `Emitter` puts each step operator of a call record or process set in `GeneratedSpec.sources`, a map that no generated line reads, and `TlcRunner.readGraph` cuts each edge label of TLC's graph at its first parenthesis. The generated TLA+ text and the reading of TLC's messages are the same, so the steps of a process did not change, and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-process`, PASSED in 315 s). No broken variant was rerun: the steps and the checked text are unchanged, so the last broken variant still covers them. Before it, the sync commit was `1dadbe8d`. U16 round 3 changed `Emitter` and `StateLowering`. `Emitter` adds the keys `<action>_next` to the map of action sources, which no generated line reads. `StateLowering` and `Refusals` record the element being lowered as the owner of each refusal, and the lowered model is the same. The generated TLA and the values the check compares did not change, so the model's steps did not change. The Bazel target of this skill passes on this commit in 138 s. Earlier sync: U16 (the slice) changed one expectation. A pair with a procedure call inside `either` or `with` no longer gets a whole refusal: the slice removes its `run` operations with `UNKNOWN_STATEMENT`, and the plugin writes the rest of the spec with `GENERATED_PARTIAL` and exit 3. The check now reads that slice line. The two lock toys and the 78 pairs agree as before (the Bazel target passes in 134 s), so the model of what a lowered process means did not move. Before it, the sync commit was `91ebaa76`. This commit only drops comments from the covered files, so the check was not rerun on it. This commit only drops comments from the covered files, so the check was not rerun on it. The sync commit before it was `57755125`. U15 (`57755125`) gave each outcome of `tla` its own exit status and a verdict file. The `Emitter` now records the action names of `Next`. The spec text that the check judges did not change, and the check passed on the U15 jar: PASS 80 cases, 1581 states, 2076 transitions and 33 deadlock states. Before it, the sync commit was `cef14962`, which changes only comments in the covered files, after `983ba30a`, at which the skill was rerun. U14 adds `leftAlone` to `StateLowering` and the undefined-collection rule of a quantifier to `Emitter`. The steps of a process body are unchanged, and the quantifiers of the two lock toys range over `W.allInstances()`, which is never undefined. The check passes on the U14 jar with 80 cases, 1581 states, 2076 transitions and 33 deadlock states (measured). To see whether the covered code changed since the sync commit, run this command.

```sh
git diff <sync commit> -- plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/BodyLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/ModelAnalysis.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/CheckPlanner.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java
```

When it shows a change, read the change and run the check. Extend the scope if the change adds a construct. Move the sync commit only after the check passes on the new commit, or after every finding is known.
