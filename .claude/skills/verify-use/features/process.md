# Processes and step

`process op()`, `fair process op()` or `fair+ process op()` in a class's `operations` makes each instance of the class a process that runs the body `op` with its own local variables and program counter. The shell command `step p` runs one PlusCal step of process `p`: from where it stands to the next label that control reaches, a labelled `while` turn, a `goto`, a false `await`, or the end of the body. It prints `Process p at label L.`, `Process p blocked at await <cond>.` or `Process p is done.`. `step` alone lists every process in that form, or prints `No processes.`. Two processes that step in turn can interleave as PlusCal processes do, so the lost update is reachable. `write` lists each `step p` that ran, so a replay gives the same run. The model does not load when a process body breaks the labelling rules.

## Sub-features

- `process-list` lists every process with its label, its await or `is done`.
- `process-step` runs one step, label to label, with a local kept per process between its steps.
- `process-race` reaches the lost update when two processes read before either writes.
- `process-await` stops a process at a false await, refuses its next step while the condition is false, and runs it on once the condition holds.
- `process-refused` refuses a step of a done process, a step of an object that is not a process, and a direct call of the process operation, and changes nothing.
- `process-write` lists each `step p` that ran in the output of `write`, and leaves out the refused ones.
- `process-enabled` answers `p.oclIsEnabled()` as TLA+'s `ENABLED` of the step of `p`, and moves nothing.
- `process-refines` checks each step against the map of `refines atomic`, keeps a step that refines the atomic reading, and refuses and undoes one that does not.
- `process-compile` refuses a process body that does not start with a label when the model loads.
- `process-choice` runs `either S1 | S2 end` and `with v in S do T end` in a step, with the branch and the element named by the numbers of `step p c1 c2`.
- `process-procedure` runs a call to an operation that holds a label, made in a process step, as a PlusCal procedure. Its labels and awaits end steps, its locals live in its own frame, and its end returns to the caller. A callee whose body does not start with a label, has a result type, or is already open is refused when the call runs, and the step is undone.
- `process-undone` keeps the postconditions of the held calls after a step failed and was undone.

## How to get to it (user POV)

- Write `process op() begin label L: ... end` in a class's `operations`, optionally with `fair` or `fair+` before `process`. The operation has no parameter and no result type.
- Create instances at the shell, then type `step` or `step p`.
- Type `write` to see the history, and `info model` to see the keywords.

## Driving it with drive.sh

Preconditions:

- `doctor.sh` prints `doctor: worth driving`. The jar must be built from a checkout that has processes.

- **Run.** `drive.sh .claude/skills/verify-use/journeys/process <evidence>/process` must print `PASS`.
- **List.** The first `step` prints `Process p1 at label Read.`, `Process p2 at label Read.`, `Process q1 at label Acq.` and `Process q2 at label Acq.`.
- **Race.** `step p1` then `step p2` print `Process p1 at label Write.` and `Process p2 at label Write.`, and `?c.n` gives `-> 0 : Integer`. Both read 0. The next `step p1` and `step p2` print `is done.`, and `?c.n` gives `-> 1 : Integer`. One update is lost, as in TLC's `Race.tla`.
- **Done refused.** `step p1` prints `Error: Process p1 is done.` and `?c.n` still gives `-> 1 : Integer`.
- **Call refused.** `!p1.run()` prints ``Error: Operation `Inc::run' is the body of a process; run its steps with `step p1'.``. `step c` prints ``Error: Object `c' is not a process: class `Counter' has no process operation.``.
- **Lock.** `step q1` takes the lock and prints `Process q1 at label Read.`. `step q2` prints `Process q2 blocked at await self.c.free.` and the query gives `Tuple{n=0,free=false}`. The next `step q2` prints ``Error: Process q2 is still blocked: `self.c.free' is false.``. After q1 steps to `Rel` and to its end, q2 steps through `Read`, `Write` and `Rel` to `Process q2 is done.`, and the query gives `Tuple{n=2,free=true}`. No update is lost.
- **Write.** `write` prints the setup, then exactly the 13 steps that ran, each as `step p` without `!`. The refused steps are not in it.
- **Compile error.** `drive.sh .claude/skills/verify-use/journeys/process-bad <evidence>/process-bad` must print `PASS`. Loading prints ``model.use:5:10: In process operation `run': the body of a process operation must start with a label.`` and USE exits with status 1.

## Procedures

A call to an operation whose body holds a label, made in a process step, is a PlusCal procedure. The call ends the step at the callee's first label. The callee's labels, labelled `while` turns, `goto` statements and false awaits end steps. Its parameters and locals stay in its own frame between steps. The end of its body returns to the caller, which runs on in the same step to its next label or its end. The listing names each open procedure, innermost first, as in `Process p1 at label Read in Lock::add.` A callee with no label runs to its end inside the step, as before.

- **Run.** `drive.sh .claude/skills/verify-use/journeys/process-procedure <evidence>/process-procedure` must print `PASS`.
- **Call.** `step p1` prints `Process p1 at label Acq in Lock::acquire.` The next `step p1` takes the lock, returns and prints `Process p1 at label Crit.`
- **Blocked inside.** `step p2` prints `Process p2 at label Acq in Lock::acquire.`, then `Process p2 blocked at await self.free in Lock::acquire.` The query gives `Tuple{n=0,free=false}`. The next `step p2` prints ``Error: Process p2 is still blocked: `self.free' is false.``
- **Steps inside.** The steps of p1 print `at label Read in Lock::add.`, `at label Write in Lock::add.`, `at label Leave.`, `at label Rel in Lock::release.`, then `is done.` p2 then runs from `Crit` to `is done.` in the same way, and the query gives `Tuple{n=2,free=true}`.
- **Refused procedure.** The callee `late()` of process `b` starts with an assignment. `step b` prints ``Error: In procedure `Lock::late': the body of a procedure must start with a label. The step of b is undone.`` The listing still shows `Process b at label Start.`, and the query still gives `Tuple{n=2,free=true}`. USE undid the assignment before the label.

The other refusals (a result type, a recursive call, and a call that no label follows) and nested procedures have no journey here. The spec's claims cover them.

## Refinement map

A model-level clause `refines atomic`, after the classes, with optional lines `map C::a = <OCL>`, declares that each `step p` refines the atomic reading: every process body run as one step, labels ignored. An attribute with no map maps to itself. After each step that succeeds, USE accepts it when the mapped state is unchanged, or when some process body run atomically from the mapped state before the step gives the mapped state after it. Otherwise `step p` prints an error and undoes the step.

- **Run.** `drive.sh .claude/skills/verify-use/journeys/process-refines <evidence>/process-refines` must print `PASS`. The model maps `Counter::free = true` and leaves `Gate::free` unmapped.
- **Right map.** The lock processes `q1` and `q2` step as in the `process` journey, from `at label Read.` to `is done.`, with no refinement error, and the query gives `Tuple{n=2,free=true}`.
- **Wrong map.** `step g1` takes the unmapped gate and prints `Error: Step of g1 does not refine atomic: the mapped value of g.free goes from true to false, and no process body run atomically from the mapped state before the step gives the mapped state after it. The step of g1 is undone.` `?g.free` still gives `-> true : Boolean`, the listing still shows `Process g1 at label Acq.`, and the next `step g1` prints the same error.
- **Write.** `write` prints the setup and the 9 steps of `q1` and `q2` that ran. Neither `step g1` is in it.
- **Compile error.** `drive.sh .claude/skills/verify-use/journeys/process-refines-bad <evidence>/process-refines-bad` must print `PASS`. Loading prints ``model.use:42:15: `refines atomic' maps `Counter::m', which is not an attribute of `Counter'.`` and USE exits with status 1.

The other compile refusals (a map of an unknown class, a map of the wrong type, a map given twice, `refines` onto another model, a model with associations, no process operation, a process operation with a pre- or postcondition) and changes outside steps have no journey here. The spec's claims cover them.

For the promise that `step` reaches exactly the states TLC reaches on two processes, and accepts exactly the steps TLC's refinement check accepts, run `verify-process`.

## Either and with

`either S1 | S2 | ... end` and `with v in S do T end` are PlusCal's `either` and `with` inside a process step. The shell command `step p c1 c2 ...` takes one number per `either` and `with` that the step runs, in the order they run. For `either`, the number names a branch. For `with`, it names an element of `S` in the order that `?S` prints. A step that reaches a choice with no number left prints the options and is undone. A false `await` in the chosen branch, a number out of range and an empty range each print an error and undo the step.

- **Run.** `drive.sh .claude/skills/verify-use/journeys/process-choice <evidence>/process-choice` must print `PASS`. The model is the `Choice.tla` toy of `verify-process`, with `p.free = Set{1}`, and a process `b` that runs `with v in self.s do self.got := v end`.
- **No choice.** `step w1` prints ``Error: The step needs a choice at `either': 1 for await (self.p.x > 0); self.p.x := (self.p.x - 1), 2 for self.p.x := (self.p.x + 2). The step of w1 is undone.`` `step w1 2` prints ``Error: The step needs a choice at `with v in (self.p.free - self.p.held)': 1 for 1. The step of w1 is undone.`` The query still gives `Tuple{x=0,held=Set{}}`, and the listing still shows `Process w1 at label A.`
- **Full step.** `step w1 2 1` prints `Process w1 is done.`, and the query gives `Tuple{x=2,held=Set{1}}`.
- **Empty range.** `step w2 2 1` prints ``Error: The range of `with v in (self.p.free - self.p.held)' is empty: the step is disabled. The step of w2 is undone.`` The query still gives `Tuple{x=2,held=Set{1}}`, and the listing shows `Process w2 at label A.`
- **Printed order.** `?b.s` gives `-> Set{5,7,9} : Set(Integer)`. `step b` prints ``Error: The step needs a choice at `with v in self.s': 1 for 5, 2 for 7, 3 for 9. The step of b is undone.`` `step b 1` prints `Process b is done.`, and `?b.got` gives `-> 5 : Integer`.

The other errors (a choice out of range, too many choices, a choice that is not a number, `either` and `with` outside a step, a label inside a branch, a range that is not a `Set`) and `write` of the numbers have no journey here. The spec's claims cover them.

For the promise that the choices reach exactly the states TLC reaches on `Choice.tla`, run `verify-process`.

## oclIsEnabled

`p.oclIsEnabled() : Boolean` is TLA+'s `ENABLED` of the step of process `p`. It is `true` when some list of choices runs one step of `p` with no failure and without a block at an await. Evaluating it changes neither the state, nor where each process stands, nor `write`. A done process gives `false`. It type-checks only on a class with a process operation. A step that fails is undone, as `step p` undoes it, so it counts as disabled. It is an error only while an operation call or a process step is open.

- **Run.** `drive.sh .claude/skills/verify-use/journeys/process-enabled <evidence>/process-enabled` must print `PASS`.
- **Enabled.** At the start, `?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled()}` gives `-> Tuple{p1=true,p2=true} : Tuple(p1:Boolean,p2:Boolean)`.
- **Blocked.** After `step p1` and `step p2` (`Process p2 blocked at await self.l.free.`), the query gives `Tuple{p1=true,p2=false,n=0,free=false}`. p1 at `Crit` is enabled, although only the choice list `1 3` runs its step. The listing that follows is unchanged.
- **Done.** After `step p1 1 3` and `step p1` (`Process p1 is done.`), the query gives `Tuple{p1=false,p2=true,n=9,free=true}`. The listing still shows p2 blocked, and its await now holds.
- **Call open.** `?l.ask(p2)`, a query operation, gives `-> Could not evaluate. oclIsEnabled() is evaluated only when no operation call or process step is open.`
- **Not a process.** `?l.oclIsEnabled()` gives ``<input>:1:2: Undefined operation `Lock.oclIsEnabled()'.``
- **Failing step.** Process `f` of class `F`, created after `write`, has one step `label A: self.o.n := 1`, and its link `o` is never set. `?f.oclIsEnabled()` gives `-> false : Boolean`. `step f` prints ``Error: The value of expression `self.o' is undefined. The step of f is undone.`` Then `?Tuple{f = f.oclIsEnabled(), p2 = p2.oclIsEnabled()}` gives `-> Tuple{f=false,p2=true} : Tuple(f:Boolean,p2:Boolean)`, and the listing shows `Process f at label A.`
- **Nothing moved.** `step` still lists `Process p1 is done.` and `Process p2 blocked at await self.l.free.`, and `write` lists exactly the four steps that ran.

The refusals in a SOIL body and in an `await`, a step that fails other than through an undefined object, an `either` whose first branch fails, and the invariant `check` have no journey here. The spec's claims cover them.

For the promise that `oclIsEnabled()` equals TLC's `ENABLED` in every reachable state of `Lock.tla` and `LockFail.tla`, run `verify-process`.

## Postconditions after an undone step

A step that fails at run time is undone, and the next `step p` must run as if the failed attempt never happened. The postconditions of the open calls, the procedure and the process operation, are checked when each call returns. A failed postcondition pauses the shell and prints its report. The command `c` continues and prints ``Error: postcondition false in operation call `C::bump(self:p)'. The step of p is undone.`` For the process call, the line has no `The step of p is undone.`

- **Run.** `drive.sh .claude/skills/verify-use/journeys/process-undone <evidence>/process-undone` must print `PASS`. The model has `bump()` with `post Small: self.n < 5` and `process run()` with `post Few: self.m < 50`. A `reset` separates the two halves.
- **Procedure.** With `n = 0` and `d = 0`, three steps reach `Process p at label P2 in C::bump.` The fourth `step p` prints ``Error: Assertion `(self.d > 0)' is false. The step of p is undone.`` and the query gives `Tuple{n=1,m=0}`. After `!p.d := 1`, `step p` pauses with the report of the failed `Small`, and `c` prints the postcondition error of `C::bump(self:p)`. The listing still shows `Process p at label P2 in C::bump.` and the query still gives `Tuple{n=1,m=0}`.
- **Process.** With `n = -10` and `d = 1`, `step p` reaches `Process p at label C.` After `!p.d := 0`, the failed step is undone and the query gives `Tuple{n=-4,m=1}`. After `!p.d := 1`, `step p` prints `Process p at label D.` The next `step p` pauses with the report of the failed `Few`, and `c` prints the postcondition error of `C::run(self:p)`. The listing still shows `Process p at label D.` and the query gives `Tuple{n=-4,m=11}`. A step that skips `Few` prints `Process p is done.` and gives `m=111`.

For the same promise over every schedule of steps, toggles of `d` and `oclIsEnabled()` trials, run `verify-process`.

## Gotchas

- A step clears the undo and redo stacks, as `resume` does. Commands after a step stay undoable.
- An object created after the first step is still a process. PlusCal fixes its process set at `Init`, so a trace that steps a later object has no TLC state.
- `step on` keeps its script-stepping meaning, so an object named `on` cannot be stepped.
- A local declared with `declare` is undefined until the process assigns it, while PlusCal gives it an initial value.
- USE does not detect deadlock. When every process is done or blocked, `step` only lists them.
- The other compile errors of the spec (parameters, a result type, an unlabelled `while`, an `if` with a label not followed by a label, a label in a `for`, two process operations in one class) have no journey here, because each stops the load of the whole model.
