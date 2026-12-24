# Fix plan U7: `p.oclIsEnabled()`

Spec: `spec-u7.md` in this folder. Worktree branch `feat-enabled`, tests committed in e5201c3.

## Claims and tests

All tests are ShellIT pairs in `use-gui/src/it/resources/testfiles/shell/`.

| Claim | Test |
|---|---|
| 1 Value in every reachable state, both orders | `t242` |
| 2 Queries move nothing (`step` list, `write`) | `t243` |
| 3 Invariant fails in the two deadlock states | `t244` |
| 4 Invariant holds in the initial state | `t245` |
| 5 Boundaries: type error, undefined, refusal in a query operation, a SOIL body and a process step, shell statement | `t246` |
| 6 `enabled` and `enable()` stay identifiers (passes today) | `t247` |
| 7 Unchanged step messages | covered by the existing U4a pairs `t239`, `t240` |

Command (needs network):

	mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false

On the current code `t242` to `t246` fail because the models do not load: `Undefined operation named 'oclIsEnabled'`. The other 253 pairs pass.

## Root cause

USE has no operation that asks whether a process step can run without taking it. `MSystem.runProcessStep` takes the step on the live state, writes history and prints. `MSystem.choose`, `MAwaitStatement` and `MWithStatement` fail a disabled step with a plain `EvaluationFailedException`, which cannot be told apart from a runtime error.

## Smallest change

Follow section 4 of the spec:

- `StandardOperationsObject`: new `Op_oclIsEnabled` next to `Op_oclIsNew`. It matches one class type whose class has a process operation. Undefined object gives undefined. Keep the file's CRLF line endings.
- `MSystem.isEnabled(MObject)`: refuse while a trial, a step or a call is open. A done process gives `false`. Otherwise search choice lists depth first from the empty list. A run that lacks a choice with `k` options adds the `k` longer lists.
- `MSystem.tryStep`: run the step on a copy of the state with a fresh `StatementEvaluationResult`, restore state, variables, held and done processes and branch depth in `finally`.
- `runProcessStep` under a trial flag: skip the refinement check, history, redo stack and printing.
- Mark a disabled step (false await in a branch, empty `with` range, process still blocked) apart from any other failure. Every other failure makes `oclIsEnabled()` raise an error with the step's message.
- The range of `with` is tried for every element, in any order. The result must not depend on the order in which USE lists the options.
