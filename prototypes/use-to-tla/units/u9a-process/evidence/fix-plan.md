# Fix plan U9a: PlusCal `process` in USE

Base: `TLA+` at 03dbaef. Tests: commit 8005e3d on branch `feat-process`. The spec is `spec-u9a.md`, sections 2 to 4. The numbers below are its claims.

## Claims and their tests

| Claim | Test |
|---|---|
| 1, 3, 5 lost update, `self`, done process | ShellIT t216 |
| 2 serial order | t217 |
| 4 lock taken by `await` | t218 |
| 6 all processes blocked | t219 |
| 7 labelled `while` turns, `goto` | t220 |
| 8 `fair`, `fair+` in `info model` | t221 |
| 8 `isProcess()`, `processFairness()` | `ProcessOperationTest` (read by reflection) |
| 9 `write` prints `step p` | t222 (the file form and the replay are claim 9 in `claims/replay.cmd`) |
| 10 runtime errors, undo after a step | t223 |
| 11 compile errors | `ProcessOperationTest` |
| 12 unchanged names, labels outside a process | t224, t225, `ProcessOperationTest.testProcessAndFairStayOrdinaryNames` |

## Commands

- Unit: `mvn -q -B -o -pl use-core test` (420 tests before, 430 with the new class).
- ShellIT: `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false` (needs network; 227 pairs before, 237 with the new ones).

On the base, 9 ShellIT pairs (t216 to t224) and 9 `ProcessOperationTest` methods fail. t225 and the ordinary-names method pass. Everything else passes.

## Root cause and smallest fix

A class cannot declare a process, the shell has no `step`, and a label, a loop turn or a `goto` never ends a step. One call runs atomically through them. `MSystem` keeps only numbered blocked calls and no state per process.

1. `USEBase.gpart` (LF), rule `operationDefinition`: optional soft keywords `fair` (with an optional `+`) and `process`, recognised only when an operation name follows (as `keyLabel` and `keyAwait` in `SoilBase.gpart`). `ASTOperation.setProcess(fairness)`.
2. `MOperation`: `isProcess()`, `processFairness()` (`"none"`, `"weak"`, `"strong"`, null for a non-process). `ASTOperation.genSignature` refuses parameters, a result type and a missing SOIL body. `genFinal` checks the body's labelling rules and one process operation per class. `MMPrintVisitor.visitOperation` prints the keywords.
3. New `MProcessStep` in `uml/sys/soil`: the shell statement `step p`, the signal `Yield(label)`, `firstLabel(body)`, `checkBody(body)`.
4. `MSystem.inProcessStep()`: true when the only open call runs a process operation. Then `MLabelledStatement.execute` throws `Yield(name)`. A labelled `MWhileStatement` throws `Yield(label)` before it tests its condition again. `MGotoStatement.execute` throws `Yield(target)` instead of `Jump`. The CRLF files keep their line endings.
5. `MSystem.runProcessStep`: refuse a non-process, a done process and an open call. Start the call or restore the held frame and call. Test a held await first. Run the body from the program counter. On `Yield` or `Blocked`, keep frame, call and pc per object. At the end, exit the call and mark the process done. On failure, exit the call and leave the process where it was. On success, move the undo stack to the written history, add the step, clear undo and redo. `describeProcesses()` feeds the listing. `writeSoilStatements` prints a step as `step p`.
6. `MObjectOperationCallStatement.execute`: refuse a call of a process operation.
7. `Shell.java`: `step` lists the processes (`No processes.` when none). `step p` runs `system.execute(new MProcessStep(p), true, false, true)`. `step on` keeps its meaning and is matched first.

The exact output texts are in `spec-u9a.md` claims 1 to 11. The nine U8 transcripts must stay byte-identical.
