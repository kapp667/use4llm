# Processes and step

`process op()`, `fair process op()` or `fair+ process op()` in a class's `operations` makes each instance of the class a process that runs the body `op` with its own local variables and program counter. The shell command `step p` runs one PlusCal step of process `p`: from where it stands to the next label that control reaches, a labelled `while` turn, a `goto`, a false `await`, or the end of the body. It prints `Process p at label L.`, `Process p blocked at await <cond>.` or `Process p is done.`. `step` alone lists every process in that form, or prints `No processes.`. Two processes that step in turn can interleave as PlusCal processes do, so the lost update is reachable. `write` lists each `step p` that ran, so a replay gives the same run. The model does not load when a process body breaks the labelling rules.

## Sub-features

- `process-list` lists every process with its label, its await or `is done`.
- `process-step` runs one step, label to label, with a local kept per process between its steps.
- `process-race` reaches the lost update when two processes read before either writes.
- `process-await` stops a process at a false await, refuses its next step while the condition is false, and runs it on once the condition holds.
- `process-refused` refuses a step of a done process, a step of an object that is not a process, and a direct call of the process operation, and changes nothing.
- `process-write` lists each `step p` that ran in the output of `write`, and leaves out the refused ones.
- `process-compile` refuses a process body that does not start with a label when the model loads.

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

For the promise that `step` reaches exactly the states TLC reaches on two processes, run `verify-process`.

## Gotchas

- A step clears the undo and redo stacks, as `resume` does. Commands after a step stay undoable.
- An object created after the first step is still a process. PlusCal fixes its process set at `Init`, so a trace that steps a later object has no TLC state.
- `step on` keeps its script-stepping meaning, so an object named `on` cannot be stepped.
- A local declared with `declare` is undefined until the process assigns it, while PlusCal gives it an initial value.
- USE does not detect deadlock. When every process is done or blocked, `step` only lists them.
- The other compile errors of the spec (parameters, a result type, an unlabelled `while`, an `if` with a label not followed by a label, a label in a `for`, two process operations in one class) have no journey here, because each stops the load of the whole model.
