# Fix plan U8: SOIL `await` at any depth of one operation body

Worktree branch `feat-await-full`, base d9df17f. Spec: `spec-u8.md` (claims 1 to 13 in section 3, root in section 4).

## Claims
An await is a step boundary wherever it stands (if, while, nested blocks with declarations, under labels). A false await stops the call there and what ran before stays. `resume N` runs on from just after the await: the rest of the enclosing block, then the rest of every enclosing statement (a `while` re-tests its condition), to the next false await or the end. An await under a `for` is a compile error: `await is not allowed inside a for loop; use a while loop`. `write` prints each successful `resume N` as `resume N` in order, so a replay gives the same run; refused resumes are not written. Calls that block inside another call stay an error. Top-level awaits behave as on d9df17f (t203 to t207 unchanged).

## Tests (committed, do not edit them)
- `use-core/src/test/java/org/tzi/use/parser/soil/AwaitStatementTest.java`: if, while and nested-block awaits load; an await in a `for` (also nested in an `if`) is refused with the message above.
- ShellIT pairs `use-gui/src/it/resources/testfiles/shell/`: t208 (claims 1 to 5), t209 (claim 6, write), t210 (claim 7, replay), t211 (claim 8, history of failed segments), t212 (claim 8, replay), t213 (claim 9, write after the slice toy), t214 (claim 10, loop toy), t215 (claim 12, `info model`).

Commands:
- `mvn -q -B -o -pl use-core test`
- `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false` (needs network); all 227 ShellIT cases must pass.

## Root cause
`ASTStatement.generateStatementInOperationBody` (CRLF file) refuses every await that `MAwaitStatement.indexIn` does not find among the top-level statements. `MAwaitStatement` (`topLevel`, `indexIn`, `runBody(body, from, ...)`) and `MSystem.BlockedCall.fPc` model the program counter as a top-level index, so a resume cannot re-enter a nested statement. `MSystem.runBlockedCall` also clears `fStatementEvaluationResults` on every resume, the stack that `writeSoilStatements` prints.

## Smallest fix
1. Give each `MAwaitStatement` a resume key no identifier can equal (`#await` plus a counter). Override `resume(label, ...)` to return true, running nothing, when the label is its key. The goto resume path (`MSequenceStatement`, `MConditionalExecutionStatement`, `MWhileStatement`, `MBlockStatement`, `MLabelledStatement` `.resume`) then runs the rest of every enclosing statement. Delete `topLevel`, `indexIn`, `runBody`.
2. In `MSystem` drop `fPc`; `runBlockedCall` runs `MGotoStatement.runBody(body, await.resumeKey(), ...)`.
3. In `ASTStatement` refuse only an await under a `for` (collect the awaits reachable through label, sequence, if, while and block; any other is in a `for`), with the message above.
4. History: before `runBlockedCall` clears the undo stack, append its statements and a `Resume(id)` to a new list in `MSystem` (reset in `init`); `writeSoilStatements` prints that list, then the undo stack, writing a `Resume` as `resume N`.

Keep each file's line endings (`ASTStatement.java` is CRLF). Do not edit tests.
