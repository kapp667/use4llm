# Fix plan U9c: the refinement map `refines atomic`

Spec: `spec-u9c.md` (claims 1 to 8). Base: fork `TLA+` at f8e9f7c.

## Tests (committed on feat-refines)

- `use-core/src/test/java/org/tzi/use/parser/soil/RefinementTest.java`: claim 7 (`MModel.refinement()` is one entry, null, or an empty map) and the compile errors of claims 5 and 6. It reads `refinement()` through reflection.
- ShellIT pairs `t231` (claim 1), `t232` (claim 2), `t233` (claim 3), `t234` (claim 4), `t235` and `t236` (claim 8, controls that pass today).

Commands:

    mvn -q -B -o -pl use-core test
    mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false

## Root cause

- `USEBase.gpart` (rule `model`) has no clause for a refinement: `refines atomic` is a parse error.
- `MModel` has no place to keep a refinement.
- `MSystem.runProcessStep` records a step with no check beyond the operation's own.

## Smallest fix

1. Grammar: model-level alternative `refinesDefinition` with soft keywords `keyRefines` and `keyMap` (as `keyConstants` and `keyAssume`). It calls `ASTModel.addRefines(token)` and `ASTModel.addRefinementMap(cls, attr, expr)`. `refines` and `map` stay ordinary names elsewhere (t235).
2. `ASTModel.genRefinement`, after pre- and postconditions are generated: report the compile errors of claims 5 and 6 with the exact messages and positions, generate each map expression with `self` in scope, call `MModel.setRefinement(map)`.
3. `MModel.refinement()`: `Map<MAttribute, Expression>`, null when the model has no `refines`.
4. `MSystem.runProcessStep`: when `refinement()` is not null, copy the state before the step; after the step and before recording it, check the mapped state before and after. Equal (stutter) or equal to `Run(q)` from the mapped state before, for some process q in name order: accept. Otherwise restore the held frame, remove p from the done set and throw `EvaluationFailedException` with the message of section 2 of the spec, so `execute` undoes the step.
5. `MSystem.atomicRun(q, pre, step)`: run q's whole body on a copy of the pre-step state in which each mapped attribute has its mapped value, with a fresh variable environment and labels not ending the step (`inProcessStep()` false). Read every attribute, then restore state, variables and call stack in `finally`. Any exception, `Blocked` included, means `Run(q)` is disabled.

Keep LF line endings in the four production files. Changes outside `step p` (for example `!c.n := 5`) are not checked (t234).
