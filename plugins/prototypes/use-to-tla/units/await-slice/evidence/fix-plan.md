# Fix plan: a minimal `await cond` statement (stop and resume an operation body)

Spec: `evidence/spec-await.md` (claims 1 to 18, models and command files in `evidence/claims/`). Worktree: branch `feat-await-slice`.

## Tests that must go green (committed, currently red)

| Test | Claims |
|---|---|
| ShellIT `t203` | 1 to 8: block, list, still blocked, two blocked, undo refused, resume after another call, finish, resume errors |
| ShellIT `t204` | 9 to 12 and 14: two awaits and goto loop, undefined condition, not a whole command, failure after resume, await outside a body |
| ShellIT `t205` | 16: `await` still works as a name (passes today, must keep passing) |
| ShellIT `t206` | 18: `info model` prints `await (cond);` on its own line under `label Wait:` |
| ShellIT `t207` | 13: postcondition failure after resume, `c`, call discarded |
| `AwaitStatementTest` (use-core) | 15: top-level await loads; await in `if` or `while` and a non-Boolean condition are compile errors with the exact messages |

Commands:
- Unit: `mvn -q -B -o -pl use-core test`
- ShellIT (needs network): `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`

Claim 17 (labelled and goto models unchanged) is covered by the existing ShellIT pairs t200 to t202 and the unit tests; they must stay green.

## Root cause

Not a bug: SOIL cannot stop a body. `SoilBase.gpart` rule `singleStat` has no `await`, and `MObjectOperationCallStatement.execute` runs the whole body in one shell command and pops its frame and call in the `finally`. `openter` keeps a call on top of the stack, so no second call can run beside it.

## Smallest fix

The spec's section 5 lists it; in short:
- Grammar `SoilBase.gpart` (CRLF): `singleStat` gains `await <expression>` with `await` a contextual keyword (an identifier whose text is `await`), so `await` stays usable as a name.
- New `ASTAwaitStatement`: Boolean check, registers itself in the `SymbolTable` (refused outside an operation body), builds `MAwaitStatement`. `ASTStatement.generateStatement(Context, MOperation)` refuses awaits that are not top-level statements of the body.
- New `MAwaitStatement`: `execute` throws an unchecked `Blocked` when the condition is false and an error when it is undefined; runs a body from a given statement index.
- `MGotoStatement` (CRLF): `runBody` can start from a label.
- `MObjectOperationCallStatement` (CRLF): on `Blocked` ask `MSystem.blockCall`; when the call is a whole shell command it is held (frame copy, program counter), otherwise fail with the "inside another call or a compound command" message.
- `MSystem`: list of blocked calls off both stacks, numbered from 1, `resumeBlockedCall(id)` run through `execute` (undone on failure), postconditions with the `@pre` state of the first entry, `undo` and `redo` refused while a call is blocked, each resume empties the undo and redo stacks, list reset in `init()`.
- `MStatementVisitor`: `default void visit(MAwaitStatement s) {}`.
- `Shell.java`: `resume` and `resume N`.
- Keep the CRLF or LF ending of every file; new files are LF.
- Without `await` and `resume` nothing changes.
