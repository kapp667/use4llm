# Fix plan U9b: PlusCal procedures, `call` and `return`, in USE processes

Base: `TLA+` at 207d08b. Tests: commit faec869 on branch `feat-procedure`. The spec is `spec-u9b.md`, sections 3 and 4. The numbers below are its claims.

## Claims and their tests

| Claim | Test |
|---|---|
| 1 lock taken inside a procedure, blocked inside it, returns | ShellIT t226 |
| 2 steps inside a procedure interleave (lost update, frame kept between steps) | t227 |
| 3 refused calls change nothing; callee with no label runs inside the step; `!l.add()` outside a process | t228 |
| 4 nested procedures, tail call, listing `in Lock::add in Lock::outer` | t229 |
| 5 `write` prints each step as `step p` | t230 |
| 6 `MProcessStep.isProcedure`, `checkProcedureBody`, `checkBody` unchanged | `ProcedureOperationTest` (new methods read by reflection) |
| 7 unchanged transcripts, ShellIT, unit tests | the existing tests (t216 to t225, `ProcessOperationTest`, `AwaitStatementTest`) |

The file form of `write` and the replay of a written file (claim 5, second half) have no committed test. `write` output is a shell print and the replay needs a file the test run does not keep. Check them with `claims/write.cmd` and `claims/replay.cmd` from the spec.

## Commands

- Unit: `mvn -q -B -o -pl use-core test` (430 tests before, 436 with the new class).
- ShellIT: `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false` (237 pairs before, 242 with the new ones). It also runs offline when the Maven cache holds the dependencies.
- Claim transcripts: `SCRATCH=<scratch dir> bash claims/runall.sh <tag> <use-gui.jar>`, compared with `claims/out-try-*.txt`.
- Probes: `bash probes/mk.sh`, then `python3 probes/states.py` (exit 0).

On the base, the 5 pairs t226 to t230 and 5 methods of `ProcedureOperationTest` fail. The base runs a labelled callee to its end inside one step, so the first step of p1 prints `Process p1 at label Crit.` where the pair expects `Process p1 at label Acq in Lock::acquire.`. The methods fail with `NoSuchMethod` for `isProcedure` and `checkProcedureBody`. Everything else passes. `testProcessBodyChecksAreUnchanged` passes on the base and must keep passing.

## Root cause and smallest fix

`MSystem.inProcessStep()` holds only when one call is open, so a callee's label never ends a step. `HeldProcess` keeps one call and one frame. `MObjectOperationCallStatement.execute` always runs the callee to its end and exits it, and a `Blocked` signal inside a callee becomes U8's error.

1. `MOperationCall` (CRLF): add `getCallerStatement()`, the statement that made the call.
2. `MProcessStep` (LF):
   - `isProcedure(op)` is true when the body of the operation holds a label.
   - `checkProcedureBody(body)` applies the rules of `checkBody` with "procedure" in the messages. `checkBody` keeps its messages for a process body.
   - `check` takes a flag that says whether a step ends right after the statement (a label or `goto` follows, or a loop turn or the body ends). It records the flag on each call statement with `setStepEndsAfter`.
3. `MObjectOperationCallStatement` (CRLF):
   - Add a key `#call<n>`, as `MAwaitStatement` has `#await<n>`, so that a held process can run on from a call.
   - In `execute`, when `inProcessStep()` holds and the callee is a procedure, refuse in this order: a broken labelling rule, a result type, the same operation already open, a call no step end follows. The texts are in claim 3.
   - Move the body run into `runCall(call, body, label, procedure)`. In a procedure, a `Yield` or a `Blocked` signal passes up without exiting the call.
   - `resume(key)` takes the next held procedure call from `MSystem.takeResumingCall()`, runs its body from its label with `runCall`, and reports a match so that the caller runs on after the call.
4. `MSystem` (LF):
   - `inProcessStep()`: the last call on the stack (the first opened) runs a process operation, and every other call runs a procedure.
   - `HeldProcess` keeps lists of calls and frames, process first. `holdProcess` pops every open call with its frame.
   - `runProcessStep` pushes every held call and frame and tests a held `await` in the top frame. It queues each procedure call with the key it runs on from (the next call statement's key, or the top label or `await` key), then runs the process body from the first procedure's call key. The queue is cleared in `finally`.
   - `describeProcess` appends ` in Class::op` per open procedure, innermost first.
   - `isCallOpen(op)` finds recursion.

Keep the line endings of each file (`MOperationCall` and `MObjectOperationCallStatement` are CRLF). The nine U8 transcripts and the ten U9a transcripts must stay byte-identical.

## Known gaps, no claim

- Rules 18 and 19 are checked when a procedure call runs, not at compile time. The translator must refuse `if c then self.l.add() end; x := 1`.
- A procedure call inside a `for` loop is refused with the rule-18 message.
- A failing postcondition of a procedure and a failed step that reused held calls are not covered.
