# Spec U9b: PlusCal procedures, `call` and `return`, in USE processes

Base: the fork's branch `TLA+` at 207d08b (U9a: `process` operations and the shell command `step p`).
Goal: USE is right or explicitly wrong, and the transformed USE gives the states a hand-written PlusCal probe gives. U9b lets a process call a PlusCal procedure: steps inside it, an `await` that blocks the process inside it, and a return to the caller.
Decision and rejected forms: `triage.md` (class D4). The files named below are in `claims/` and `probes/` next to this spec.
Run: `SCRATCH=<scratch dir> bash claims/runall.sh <tag> <use-gui.jar>` runs every claim (USE home 7.5.0 release, `-nogui -nr`, stdin closed). It writes `claims/out-<tag>-<model>-<cmd>.txt`. The first line of each command file names its model. Probes: `bash probes/mk.sh`, then `python3 probes/states.py` (exit 0 when every USE state of claims 1 and 2 is a TLC state).

## 1. Behavior today

`claims/proc.use`: class `Lock` has the labelled operations `acquire()` (`label Acq: await self.free; self.free := false`), `add(k : Integer)` (`declare t`; `label Read: t := self.n; label Write: self.n := t + k`) and `release()` (`label Rel: self.free := true`). Class `Inc` has `process run()` with `label Start: self.l.acquire(); label Crit: self.l.add(1); label Leave: self.l.release()`. Class `Racer` has `process run()` with `label Start: self.l.add(1)`.

On 207d08b a labelled callee runs to its end inside the step. Its labels do not cut, so a process takes one step per caller label (`out-base-proc-lock.txt`):
- `step p1` prints `Process p1 at label Crit.` (the whole `acquire` ran).
- With the lock taken, `step p2` prints `Error: Call `self.l.acquire()' blocked at `await self.free' inside another call or a compound command. Only a call that is a whole shell command can block. The step of p2 is undone.`
- `race.cmd` gives `Process r1 is done.` after one step and `?l.n` gives `-> 2 : Integer`. No order of `step` reaches the lost update that `ProcRace.tla` reaches (`out-base-proc-race.txt`).

## 2. The semantics, measured on PlusCal

Probes (`probes/`, translated with `pcal.trans`, TLC with `-deadlock -dump`, `CONSTANT defaultInitValue = defaultInitValue`):
- `Proc.tla`: procedures `acquire()` (`Acq: await free; free := FALSE; return`), `add(k)` with local `t` (`Read: t := n; Write: n := t + k; return`) and `release()` (`Rel: free := TRUE; return`); `process Inc \in {"p1","p2"}` with `Start: call acquire(); Crit: call add(1); Leave: call release()`. TLC: 39 distinct states. The only state with both processes `"Done"` has `n = 2`. In 10 states one process is at `Acq` while `free = FALSE`, for example `pc = [p1 |-> "Crit", p2 |-> "Acq"]`, `stack = [p1 |-> <<>>, p2 |-> <<[pc |-> "Crit", procedure |-> "acquire"]>>]`.
- `ProcRace.tla`: the same `add(k)`, and `process Inc` with `Start: call add(1)`. TLC: 19 distinct states. It holds both processes `"Done"` with `n = 1`, the lost update inside the procedure.

USE form. The call statement stays as it is: `self.l.add(1)`. There is no new syntax.
- Procedure. A call made in a process step is a procedure call when the dispatched operation's body holds a label (`MProcessStep.isProcedure`). "In a process step" means that the first open call runs the process operation and every other open call is a procedure call (`MSystem.inProcessStep()`). A callee with no label still runs to its end inside the step, as today, and so does every call it makes. An `await` that blocks in such a callee stays U8's error.
- Call. The call evaluates its arguments and enters the operation, which checks its preconditions, in the caller's step. The procedure body starts with a label, so the step ends there. This is PlusCal's `call`, where `pc` becomes the procedure's first label.
- Steps inside. The procedure's labels, labelled `while` loops, `goto` statements and false `await` statements end steps as in a process body (U9a). Its parameters and `declare` locals live in its own frame, kept between steps. The process holds a stack of calls: the process call, then each open procedure call with its frame. Each lower call waits at the call statement that made the next call.
- Return. The end of the procedure body is `return`. The operation exits and checks its postconditions, and the caller runs on in the same step up to the next label, `goto`, end of a loop turn or end of its body. PlusCal does the same: `return` sets `pc` to the label after the call, the caller's loop label, the `goto` target or `"Done"`. A procedure that ends right after calling another procedure is a tail call, as PlusCal's `call Q(); return`.
- Labelling rules. The checks of U9a's `MProcessStep.checkBody` (first statement labelled, every `while` labelled, rule 19, no label in a `for`) apply to the procedure body when the procedure is called. The messages say "procedure" instead of "process". Rule 18: a procedure call must be followed by a label, a `goto`, the end of a `while` turn, or the end of a body. `checkBody` records this on each call statement, and the call checks it.
- Listing. `step` and each `step p` name every open procedure, innermost first: `Process p1 at label Read in Lock::add.`, `Process p2 blocked at await self.free in Lock::acquire.`, `Process p7 at label A in Lock::add in Lock::outer.`
- `write` and replay. Unchanged from U9a: each step is written as `step p`, and replaying the steps rebuilds the stacks.

Comparison rule for the judge. A USE state after a sequence of `step` commands is a TLC state where:
- `pc[p]` is the label in the listing, `"Done"` for a done process, and for `blocked at await` the label of the step (as U9a);
- the procedure on top of `stack[p]` is the innermost `in C::op` of the listing (PlusCal's `procedure` field), with an empty stack when the listing names none;
- the shared variables are equal.
PlusCal keeps a procedure's parameters and locals as global variables that `return` resets to their earlier values (pluscal.md rule 23). USE drops the frame. Compare them only while the procedure is open.

## 3. Behavior required (claims)

Setup used by claims 1 and 4, `claims/setup.cmd`: `l : Lock` with `free = true` and `n = 0`, and `p1, p2 : Inc` with `l`. Each quoted line is a whole output line.

1. Lock taken inside a procedure (`proc.use` + `lock.cmd`, `out-try-proc-lock.txt`).
   - `step` prints `Process p1 at label Start.` and `Process p2 at label Start.`.
   - `step p1` prints `Process p1 at label Acq in Lock::acquire.`, and `step p1` again prints `Process p1 at label Crit.`.
   - `step p2` prints `Process p2 at label Acq in Lock::acquire.`, then `step p2` prints `Process p2 blocked at await self.free in Lock::acquire.`.
   - `step` lists `Process p1 at label Crit.` and `Process p2 blocked at await self.free in Lock::acquire.`, and `?l.n` gives `-> 0 : Integer`.
   - p1 steps print `Process p1 at label Read in Lock::add.`, `Process p1 at label Write in Lock::add.`, then `Process p1 at label Leave.`.
   - `step p2` prints `Error: Process p2 is still blocked: `self.free' is false.`.
   - p1 steps print `Process p1 at label Rel in Lock::release.`, then `Process p1 is done.`.
   - p2 steps print `Process p2 at label Crit.`, `... at label Read in Lock::add.`, `... at label Write in Lock::add.`, `... at label Leave.`, `... at label Rel in Lock::release.`, then `Process p2 is done.`.
   - `step p1` prints `Error: Process p1 is done.`, and `?l.n` gives `-> 2 : Integer`.
2. Steps inside a procedure interleave (`proc.use` + `race.cmd`, `out-try-proc-race.txt`). With `r1, r2 : Racer`, `step r1`, `step r2`, `step r1`, `step r2` print `Process r1 at label Read in Lock::add.`, `Process r2 at label Read in Lock::add.`, `Process r1 at label Write in Lock::add.` and `Process r2 at label Write in Lock::add.`. Then `step r1` and `step r2` print `Process r1 is done.` and `Process r2 is done.`, and `?l.n` gives `-> 1 : Integer`. This is the lost update of `ProcRace.tla`, and it shows that the frame keeps `k` and `t` between steps.
3. Errors and kept behaviour (`procbad.use` + `errors.cmd`, `out-try-procbad-errors.txt`). Process `pN` has `which = N`, and `l.free` is false. Each error step changes nothing, and the listing that follows shows every process where it was.
   - `step p1` (callee `late()`, label not first) prints `Error: In procedure `Lock::late': the body of a procedure must start with a label. The step of p1 is undone.`
   - `step p2` (callee `withResult() : Integer`) prints `Error: Procedure `Lock::withResult' has a result type; a procedure returns no value. The step of p2 is undone.`
   - `step p3` prints `Process p3 at label Rec in Lock::rec.`. The second `step p3` (`rec` calls `rec`) prints `Error: Procedure `Lock::rec' is already open in this process; a procedure cannot call itself. The step of p3 is undone.`
   - `step p4` (`self.l.add(); self.l.n := 5`) prints `Error: Procedure `Lock::add' is called from `self.l.add()', which no label, goto or end of a loop turn or body follows; label the statement after the call. The step of p4 is undone.`
   - `step p6` (callee `waits()`, no label, `await` false) prints U8's error, unchanged: `Error: Call `self.l.waits()' blocked at `await self.free' inside another call or a compound command. Only a call that is a whole shell command can block. The step of p6 is undone.`
   - `step p5` (callee `plain()`, no label) prints `Process p5 at label Fin.`, and `?l.n` gives `-> 10 : Integer`: the callee ran inside the step.
   - `!l.add()` outside a process runs to its end as today, and `?l.n` gives `-> 11 : Integer`.
4. Nested procedures (`procbad.use` + `errors.cmd`). `outer()` is `label O: self.add()`. `step p7` prints `Process p7 at label O in Lock::outer.`, then `Process p7 at label A in Lock::add in Lock::outer.`, then `Process p7 at label Fin.` (`add` and `outer` return in one step, a tail call), and `?l.n` gives `-> 12 : Integer`.
5. `write` and replay (`proc.use` + `write.cmd`, then `replay.cmd`). After `step p1`, `step p2`, `step p1`, `step p2`, `step p1`, `write` prints the setup commands, then exactly these five `step` lines. `write written.soil` writes the same. `replay.cmd` reads it and prints the same five step lines. Its `step` lists `Process p1 at label Read in Lock::add.` and `Process p2 blocked at await self.free in Lock::acquire.`, and `?Tuple{n = l.n, free = l.free}` gives `-> Tuple{n=0,free=false} : Tuple(n:Integer,free:Boolean)` (`out-try-proc-replay.txt`).
6. Unit level. After `proc.use` compiles, `MProcessStep.isProcedure(op)` is true for `Lock::acquire`, `add` and `release`, and false for `plain` and `waits`. `MProcessStep.checkProcedureBody(body of procbad.use's late)` returns `the body of a procedure must start with a label`. For a process body, `MProcessStep.checkBody` returns the same results as on 207d08b.
7. Unchanged.
   - The ten U9a claim transcripts are byte-identical base against try: pairs race/race, race/serial, race/errors, race/write, race/replay, locked/locked, stuck/stuck, loop/loop, bad/info and names/names.
   - The nine U8 transcripts are byte-identical (`claims/u8/` of U9a).
   - ShellIT passes 237/237 (`it.log`), and `mvn -pl use-core test` passes 430/430 (`unit.log`), on the tried build.

## 4. Root of the change

- `use-core/.../uml/sys/MSystem.java` (LF). `inProcessStep()` holds only when one call is open, so a callee's label never ends a step. `HeldProcess` keeps one call and one frame. `holdProcess` pops one call. `runProcessStep` restores one call.
- `use-core/.../uml/sys/soil/MObjectOperationCallStatement.java` (CRLF), `execute`. It always runs the callee to its end and exits it in `finally`. A `Blocked` signal becomes U8's error, and it has no `resume` to run on inside a held callee.
- `use-core/.../uml/sys/soil/MProcessStep.java` (LF), `checkBody`. The labelling rules apply to process bodies only.

Smallest change, in plain words. It was tried as `fix-1.diff`: 4 production files, 176 lines added and 31 removed, line endings kept. `patch.py` applies it to a checkout of 207d08b.
1. `MOperationCall` (CRLF): a getter `getCallerStatement()` for the statement that made the call.
2. `MProcessStep`:
   - `isProcedure(op)` is true when the op's body holds a label.
   - `checkProcedureBody(body)` runs `checkBody`'s rules with "procedure" in the messages.
   - `check` takes a flag that says whether a step ends right after the statement: a label or `goto` follows, or a loop turn or the body ends. It records the flag on each call statement (`setStepEndsAfter`).
3. `MObjectOperationCallStatement`:
   - A key `#call<n>`, as `MAwaitStatement`'s `#await<n>`, so that a held process can run on from a call.
   - In `execute`, when `inProcessStep()` holds and the callee is a procedure, refuse in this order: a broken labelling rule, a result type, the same operation already open, and a call no step end follows (claim 3).
   - The body run moves into `runCall(call, body, label, procedure)`. In a procedure, a `Yield` or a `Blocked` signal passes up without exiting the call.
   - `resume(key)` takes the next held procedure call from `MSystem.takeResumingCall()`, runs its body from its label with `runCall`, and reports a match so the caller runs on after the call.
4. `MSystem`:
   - `inProcessStep()`: the last call on the stack (the first opened) runs a process operation, and every other call runs a procedure.
   - `HeldProcess` keeps lists of calls and frames, process first.
   - `holdProcess` pops every open call with its frame.
   - `runProcessStep` pushes every held call and frame, and tests a held `await` in the top frame. It queues each procedure call with the key it runs on from: the next call statement's key, or the top label or `await` key. Then it runs the process body from the first procedure's call key. The queue is cleared in `finally`.
   - `describeProcess` appends ` in Class::op` per open procedure, innermost first.
   - `isCallOpen(op)` finds recursion.

Tests to copy:
- `use-core/src/test/java/org/tzi/use/parser/soil/AwaitStatementTest.java`, the U9a part (`MOperation.isProcess`), for claim 6.
- ShellIT pairs `use-gui/src/it/resources/testfiles/shell/t216.use`/`.in` to `t225` for the shell claims. New pairs start at `t226`; the last existing pair is `t225`.

## 5. Expected states for the translator unit's PlusCal judge

Toy `claims/proc.use`, judge `probes/Proc.tla` (ids `"p1"` and `"p2"` stand for the objects). `probes/states.py` checks each row below against `Proc.dump`. Every row is a TLC state, and all 15 rows pass. These are the states of claim 1 in order, with "top" the procedure on top of `stack`:

| USE command | pc p1 | top p1 | pc p2 | top p2 | n | free |
|---|---|---|---|---|---|---|
| setup | Start | | Start | | 0 | TRUE |
| `step p1` | Acq | acquire | Start | | 0 | TRUE |
| `step p1` | Crit | | Start | | 0 | FALSE |
| `step p2` | Crit | | Acq | acquire | 0 | FALSE |
| `step p2` (blocked) | Crit | | Acq | acquire | 0 | FALSE |
| `step p1` | Read | add | Acq | acquire | 0 | FALSE |
| `step p1` | Write | add | Acq | acquire | 0 | FALSE |
| `step p1` | Leave | | Acq | acquire | 1 | FALSE |
| `step p1` | Rel | release | Acq | acquire | 1 | FALSE |
| `step p1` | Done | | Acq | acquire | 1 | TRUE |
| `step p2` | Done | | Crit | | 1 | FALSE |
| p2 steps to Read, Write, Leave, Rel | Done | | ... | add, add, -, release | 1, 1, 2, 2 | FALSE |
| `step p2` | Done | | Done | | 2 | TRUE |

`race.cmd` against `ProcRace.tla` gives 7 rows, all TLC states, and ends in both `"Done"` with `n = 1`.

How the translator reads a procedure:
- An operation that holds a label and is called from a process body, or from a procedure, becomes `procedure C_op(params) variables <declare locals> begin <body> end procedure`.
- A call statement to it becomes `call C_op(obj, args)`, with the callee's `self` passed as a parameter, because a PlusCal procedure has no object [inferred].
- The end of the body becomes `return`.
- The translator adds no label. USE has already checked rules 16 to 19 on each procedure body that ran.
- Broken variant for the judge [inferred]: a translator that writes the callee inline (U9a's reading) makes `add` one step, and TLC no longer reaches `n = 1` with both done in `ProcRace`.

## 6. Found, not fixed (and left out)

- Rules 18 and 19 are checked when a procedure call runs, not when the model compiles. Whether a call is a procedure call depends on the dispatched operation. Example: in `if c then self.l.add() end; x := 1` with `c` false, USE accepts the step, and PlusCal refuses the model. The translator must refuse such a model.
- A procedure call inside a `for` loop is refused at the call with the rule-18 message, because `check` does not visit `for` bodies [inferred from the code, no claim].
- Left out: recursion and procedures with a result type (both refused, claim 3); an early `return` (write a `goto` to a last label); a procedure called from a labelled operation outside any process (runs to its end as today).
- Pre- and postconditions of a procedure run at its call step and its return step. PlusCal has none. A failing postcondition is not covered by a claim.
- A failed step exits the procedure calls it opened, but the held calls it pushed again are reused objects marked as failed. This is the U9a gap ("A failing step ... not covered by a claim"), now for every held call.
