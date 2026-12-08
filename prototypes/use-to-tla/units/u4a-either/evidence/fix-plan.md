# Fix plan U4a: PlusCal `either` and `with` as SOIL statements

Spec: `spec-u4a.md` (claims 1 to 16 in its section 3). Branch `feat-either` on `TLA+` (e85ddb4).

## Claims and the tests that cover them

| Claims | Test |
|---|---|
| 2 to 10 (choice errors, full step, `write` replay) | ShellIT `t237` |
| 11 (empty `with` range, `Set{1}`) | ShellIT `t238` |
| 12, 13 (outside a step, label in a branch) | ShellIT `t239` |
| 1 (successor set, second path to `x=4`) | ShellIT `t240` (the whole enumeration is `claims/enum.sh`: `distinct: 7` and `distinct: 3`) |
| 15 (`either` and `with` stay identifiers) | ShellIT `t241` (passes today, must keep passing) |
| 14 and the accepted forms | `use-core` `EitherWithTest` |
| 16 | every other ShellIT pair, `t216` to `t236` included, and `mvn -pl use-core test` |

## Commands

- `mvn -q -B -o -pl use-core test` (EitherWithTest)
- `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false` (needs network; t237 to t240 fail today, t241 passes)

## Root cause

USE has no statement for a choice. `SoilBase.gpart` `singleStat` has no rule for `either` or `with`, and `MSystem.runProcessStep` runs one deterministic path. `or` cannot separate SOIL branches because the OCL rule `conditionalOrExpression` takes every `or`, so the branch separator is `|`.

## Smallest fix

See section 5 of the spec and `fix-1.diff` (9 files). In short:

- `SoilBase.gpart`: rules `eitherStat` (`keyEither stat BAR` predicate) and `withStat` (`keyWith IDENT 'in'` predicate). Keep CRLF endings of `SoilBase.gpart` and `ASTStatement.java`.
- `ASTEitherStatement`, `ASTWithStatement` (the range must be a `Set`), `MEitherStatement`, `MWithStatement`.
- `MSystem`: queue of choices for the time of `runProcessStep`, `choose`, branch depth; unused choices fail the step and undo it.
- `MProcessStep`: parse `step p c1 c2 ...`, refuse a non-number, print the numbers in the shell command (so `write` replays).
- `MAwaitStatement.execute`: a false await inside a branch fails and undoes the step.
- `ASTStatement.collectResumableAwaits`: an await inside `either` or `with` never blocks.
