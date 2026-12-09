# Spec: a minimal `await cond` slice in SOIL (stop and resume an operation body)

Base: the fork's branch `TLA+` at d1a667a (it has `label`, `assert`, `goto`, `powerset`, constants).
Files: `evidence/claims/` holds every model, command file and measured transcript named below.
`claims/run.sh <base|try> <model> <cmd>` runs USE without GUI with stdin closed and prints `exit=N`.
`base` is a clone of the worktree at d1a667a, `try` is the same with `evidence/fix-1.diff` applied (both under `$WORK`).
Explicit variable declarations are on in this fork, so bodies declare their locals.

Answer of the unit: yes, USE's evaluator can stop an operation body at `await cond;` and resume it after other
calls changed the state. The tried diff touches 10 files (2 new) and passes the corpus.

## 1. Behavior today

- `await` is not a statement. Loading `claims/pc.use` on the base fails at parse time
  (`out-base-pc.txt`): `pc.use:line 30:22 missing 'end' at 'self'` and more parse errors, `exit=1`.
- A model that uses `await` as a name loads and runs (`names.use` + `names.cmd`, `out-base-names.txt`):
  attribute `await`, parameter `await` of `store`, `!c.store(2)` then `?c.await` prints `-> 3 : Integer`. The shell variable
  `!await := 5` then `?await` prints `-> 5 : Integer`.

How USE keeps a call open today (read on the base; paths under `use-core/src/main/java/org/tzi/use/`):

- One call stack and one variable environment per system: `uml/sys/MSystem.java:100` `Deque<MOperationCall> fCallStack`,
  `:91` `VariableEnvironment fVariableEnvironment`, whose frames are a `Deque<Map<String,Value>>`
  (`util/soil/VariableEnvironment.java:60`).
- `enterNonQueryOperation` (`MSystem.java:568`) pushes a frame with `self` and the arguments (`:576-580`), pushes the
  `MOperationCall` (`:588`), checks preconditions, and copies the pre-state for `@pre` into the call (`:605`,
  `MOperationCall.java:76` `fPreState`). `exitNonQueryOperation` (`:706`) checks the result type and the
  postconditions against `getPreState()` (`:724`), then `exitCurrentNonQueryOperation` (`:979`) pops the call and the frame.
- `openter`/`opexit` keep a contract-only call open across shell commands simply by leaving it on top of both stacks:
  `MEnterOperationStatement.execute` (`uml/sys/soil/MEnterOperationStatement.java:114`) calls
  `enterNonQueryOperation(..., true)` and returns; `opexit` calls `exitNonQueryOperation` on the top call.
  The shell runs both with `undoOnFailure=false` (`use-gui/.../main/shell/Shell.java:653-656`). Only the top call is open:
  every later call nests inside it.
- A shell command is undone as a unit: `MSystem.execute` (`:1362`) runs the statement, collects its inverse statement in a
  `StatementEvaluationResult`, pushes it on `fStatementEvaluationResults` (`:1385`), and on failure runs the inverse at once
  (`:1393`). `undo` (`:1414`) pops and runs the last inverse.
- `label` and `goto` run inside one `execute`: `MObjectOperationCallStatement.execute` (`uml/sys/soil/MObjectOperationCallStatement.java:96`)
  calls `MGotoStatement.runBody` (`:127`), which runs the body and, on each `Jump`, runs it again from the label with
  `MStatement.resume(label, ...)` (`MGotoStatement.java:55-70`, `MSequenceStatement.resume`). Nothing survives the end of
  `execute`: the frame is popped in the `finally` at `:150`.

What stop-and-resume needs, and what the slice uses for each: a program counter (the index of the next top-level statement
of the body), a frame of SOIL variables (a copy of the call's frame map), and a way to hold a call that is not on top of the
stack (a list of blocked calls in `MSystem`, off both stacks; each resume pushes it back for one segment).

## 2. Behavior required

Semantics.
- `await cond` is a SOIL statement allowed only as a top-level statement of an operation body: an element of the body's
  statement sequence (inside the body's own `declare` block), optionally under `label L:`. `cond` is Boolean.
- Reached with `cond` true, it does nothing. Reached with `cond` false, the call stops before the next statement. If the call
  is the whole shell command (`!o.op(args)`, and no other call is open), the command succeeds, prints
  `Call N <command> blocked at await <cond>.` and the call becomes blocked call N (N counts from 1 per system).
  Its effects so far stay. The call leaves the call stack, and the system keeps its frame of locals, `result` and parameters.
- `resume` lists the blocked calls, one `describe` line each in blocking order, or `No blocked calls.`.
- `resume N` re-evaluates the await condition of call N in its own frame. False: an error, nothing changes, the call stays
  blocked. True: the call runs from the statement after the await to its next await (it blocks again, same N, same message)
  or to its end (`Call N <command> finished.`). At the end, the result type and the postconditions are checked as for any
  call, with `@pre` the state at the call's first entry. Preconditions were checked once, at first entry.
- An error in a resumed segment (runtime error, assertion, postcondition) undoes that segment only, discards the call, and
  says so. The segments it ran before stay. This is PlusCal's stuck-or-error choice of `gaps.md` notion 4, made explicit.
- Undo: `undo` and `redo` are refused while any call is blocked. Each resume empties the undo and redo stacks, so a segment
  that other calls have seen is never undone.
- `goto` keeps working in a body with awaits; `label L: await c; ...; goto L` loops back to the await.
- A model or command without `await` and without `resume` behaves exactly as on the base.

Claims (model `claims/pc.use`, setup `claims/setup.cmd`; transcripts `out-try-*.txt`). Output lines are exact:

1. Block (`pc.cmd`): `!c1.take()` prints `Call 1 !c1.take() blocked at await (self.buf.n > 0).`; then
   `?Tuple{n = b.n, got1 = c1.got, ticket1 = c1.ticket}` prints `-> Tuple{n=0,got1=0,ticket1=1} : ...` (the statement before
   the await ran, the rest did not).
2. List: `resume` then prints `Call 1 !c1.take() blocked at await (self.buf.n > 0).`
3. Stays blocked: `resume 1` prints `Error: Call 1 !c1.take() is still blocked: `(self.buf.n > 0)' is false.` and the next
   query prints the same tuple as in claim 1.
4. Two blocked at once: `!c2.take()` prints `Call 2 !c2.take() blocked at await (self.buf.n > 0).`; `resume` prints both
   lines, call 1 first.
5. Undo refused: `undo` prints `Error: Cannot undo while a call is blocked at await.`
6. Resume after another call: `!p.put()` then `resume 2` prints `Call 2 !c2.take() finished.`; the query prints
   `Tuple{n=0,got1=0,got2=1,ticket2=1}`. Postcondition `one` (`self.ticket = self.ticket@pre + 1`) holds silently, which
   shows `@pre` is the state at first entry (at resume time `ticket` was already 1).
7. `resume 1` still fails as in claim 3; after `!p.put()`, `resume 1` prints `Call 1 !c1.take() finished.`, `resume` prints
   `No blocked calls.`, the query prints `Tuple{n=0,got1=1,got2=1,ticket1=1}`, `undo` prints `Error: nothing to undo`.
8. Resume errors: `resume 1` (finished) and `resume 7` print `Error: No blocked call 1.` / `Error: No blocked call 7.`;
   `resume x` prints `Error: resume expects the number of a blocked call, found `x'.`
9. Two awaits in one body and a goto loop (`more.cmd`): `!c1.twice()` blocks as call 1; after `!p.put()`, `resume 1` blocks
   again with the same line (`n=0,got1=0`); after another `!p.put()`, `resume 1` finishes with `n=0,got1=2`. `!c2.loop()`
   (`label Top: await ...; ...; if self.got < 2 then goto Top end`) blocks as call 2, blocks again after one put and resume,
   and finishes after the second, with `n=0,got2=2`.
10. Undefined condition: `!c1.undef()` prints `Error: Await condition `(self.buf.u > 0)' is undefined.`, and no call is blocked.
11. Not a whole command: `!c1.outer()` (body `self.twice()`) prints
    ``Error: Call `self.twice()' blocked at `await (self.buf.n > 0)' inside another call or a compound command. Only a call that is a whole shell command can block.``
    and `!begin c1.twice() end` prints the same with `` `c1.twice()' ``; both commands are undone, `resume` prints
    `No blocked calls.` and the state is unchanged (`n=0,got1=2`).
12. Failure after resume: `!c1.bad()` blocks as call 3; after `!p.put()`, `resume 3` prints
    `Error: Assertion `(self.buf.n > 5)' is false.` then `Call 3 !c1.bad() is discarded; the commands it ran before stay.`;
    the query prints `n=1,got1=2` (the segment's decrement is undone), `resume` prints `No blocked calls.`
13. Postcondition after resume: after `!b.n := 0`, `!c1.badPost()` blocks as call 4; after `!p.put()`, `resume 4` shows the
    usual postcondition report of `never` and pauses; `c` prints
    `Error: postcondition false in operation call `Consumer::badPost(self:c1)'.` then
    `Call 4 !c1.badPost() is discarded; the commands it ran before stay.`; the query prints `n=1,got1=2`.
14. Outside an operation body: `!await b.n > 0` prints `<input>:1:0: await is allowed only in an operation body`, and
    `!begin await b.n > 0 end` prints `<input>:1:6: await is allowed only in an operation body`.
15. Compile errors, each `exit=1` with `info.cmd`: `errnested.use` (await inside an `if`) prints
    `errnested.use:6:2: ` / `Could not compile soil defined operation `a()' due to the following error:` /
    `errnested.use:9:6: await is allowed only as a top-level statement of an operation body`;
    `errtype.use` (`await self.n`, Integer) prints `errtype.use:8:4: Await condition must be of Boolean type, found Integer.`
16. The keyword stays a name: `names.use` + `names.cmd` gives a transcript byte-identical on base and try
    (`cmp out-base-names.txt out-try-names.txt`).
17. Unchanged models: `labelled.use` + `run.cmd` and `goto.use` + `goto.cmd` (copied from the goto unit) give transcripts
    byte-identical to the base (`cmp out-base-labelled.txt out-try-labelled.txt`, same for `goto`).
18. Printing: `info model` on `pc.use` prints the await on its own line, `await (self.buf.n > 0);`, under `label Wait:`.

## 3. The toy model for the PlusCal judge

`claims/pc.use` + `claims/toy.cmd` (`out-try-toy.txt`). One buffer counter `n`, producer `p.put()` (`n := n + 1`), two
consumers `c1`, `c2` whose `take()` is `ticket := ticket + 1; label Wait: await n > 0; n := n - 1; got := got + 1`.
The PlusCal probe: `variables n = 0, got = [c \in {"c1","c2"} |-> 0]`; `process P = "p"` with one step `n := n + 1`
(repeated as often as the trace needs); `process C \in {"c1","c2"}` with labels `T: ticket := ...;` and
`Wait: await n > 0; n := n - 1; got[self] := got[self] + 1`. Each USE command is one PlusCal step; a blocked call is a
process whose `pc` is `"Wait"`; `resume N` that finishes is the step of `Wait`; a refused `resume` is a disabled step.
States USE must print, `(n, got1, got2)` after each step:

| step | USE command | state | blocked calls |
|---|---|---|---|
| 0 | setup | (0,0,0) | none |
| 1 | `!c1.take()` | (0,0,0) | 1 at Wait |
| 2 | `!c2.take()` | (0,0,0) | 1, 2 at Wait |
| 3 | `!p.put()` | (1,0,0) | 1, 2 |
| 4 | `resume 2` | (0,0,1) | 1 |
| - | `resume 1` | refused, still blocked | 1 |
| 5 | `!p.put()` | (1,0,1) | 1 |
| 6 | `resume 1` | (0,1,1) | none |

Every PlusCal interleaving is reachable by choosing the order of commands and `resume N`; USE never steps a call whose
await is false.

## 4. Root cause

Not a bug: SOIL cannot stop a body. `SoilBase.gpart` rule `singleStat` (line 66 on) has no `await`, and
`MObjectOperationCallStatement.execute` (`:96-160`) runs the whole body inside one shell command and pops its frame and call
in the `finally` at `:139-158`. The only open-call mechanism, `openter`, keeps the call on top of the stack, so a second call
cannot run beside it.

## 5. Smallest change (tried, `evidence/fix-1.diff`, applies to d1a667a with `git apply`; 10 files, 2 new)

- Grammar `use-core/src/main/resources/grammars/base/SoilBase.gpart` (CRLF): `singleStat` gains
  `(keyAwait inSoilExpression)=> awaitStat`, with `keyAwait` a predicate on IDENT("await") like `keyAssert`.
- New `parser/soil/ast/ASTAwaitStatement.java`: checks the Boolean type, records itself with its compiled statement in the
  symbol table (refused outside an operation body), returns `MAwaitStatement`.
- `util/soil/SymbolTable.java` (CRLF): `enterOperationBody()` also starts a map of awaits; `addAwait`, `awaits()`.
- `parser/soil/ast/ASTStatement.generateStatement(Context, MOperation)` (CRLF): after the goto checks, refuses each await
  whose `indexIn(body)` is -1.
- New `uml/sys/soil/MAwaitStatement.java`: `execute` throws `Blocked(this)` (unchecked, no stack trace) when the condition is
  false, an error when undefined; `topLevel(body)`, `indexIn(body)` (an await or a label chain around it), and
  `runBody(body, from, ...)` that runs the top-level statements from `from` and hands a `Jump` to `MGotoStatement.runBody`;
  nested `Resume(id)`, the statement `resume N` runs.
- `uml/sys/soil/MGotoStatement.java` (CRLF): `runBody` gains an overload that starts from a label; `Jump.getLabel()`.
- `uml/sys/soil/MObjectOperationCallStatement.java` (CRLF): catches `Blocked`; asks `MSystem.blockCall`; on yes returns
  without exiting the call; on no fails the call with the claim 11 message.
- `uml/sys/MSystem.java`: `BlockedCall` (id, call statement, `MOperationCall`, body, frame copy, pc, await), the list,
  `blockCall` (only when the call is the only one on the stack and the whole top-level statement), `hold` (copy frame, pop
  call and frame, print), `resumeBlockedCall(id)` = `execute(new Resume(id), undoOnFailure=true, storeResult=false, notify=true)`,
  `runBlockedCall` (re-push frame and call, check the await, run on, block again or exit with postconditions, discard on
  error), the undo/redo guard, and the list reset in `init()`.
- `uml/sys/soil/MStatementVisitor.java`: `default void visit(MAwaitStatement s) {}`.
- `use-gui/.../main/shell/Shell.java`: `resume` and `resume N` dispatch and `cmdResume`.
- Keep CRLF where the base has it (checked with `file`: every changed file keeps its ending; new files are LF).
- Tests to copy: `use-core/src/test/java/org/tzi/use/parser/soil/GotoStatementTest.java` (and `AssertStatementTest`) for unit
  tests; ShellIT pairs `use-gui/src/it/resources/testfiles/shell/t201.use` + `t201.in` (next free number t203) for shell pairs.

## 6. Found, not fixed

- Limit of the slice, inferred: `resume` is not recorded in the session history, so `write` of a session with resumes does not replay it.
- Limit of the slice, inferred: the operation-entered and -exited events of a blocked call interleave with other calls, so a
  sequence diagram may draw them nested.
- Risk, inferred, not run: a generator or plugin that runs a top-level operation call through `MSystem.execute` could block it.
- Base, measured: an operation named `set` cannot be called from the shell. `!c.set(2)` prints
  `<input>:line 1:1 mismatched input '.' expecting :=` and does nothing. It showed up while writing `names.use`, so the operation is named `store` there.
- Base, inferred from `MSystem.java:1269-1277`: a failed call's inverse statement restores its local variables after its frame
  is popped, so the undo writes them into the caller's frame. Not measured.

## 7. Corpus and unit tests on the tried build (measured)

- `mvn -q -B -o -pl use-core test` on `work/try`: exit=0, 414 tests, 0 failures, 0 errors (surefire reports) (`evidence/unit.log`).
- ShellIT on `work/try`: `Tests run: 214, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS, exit=0 (`evidence/it.log`).
  No model of the corpus uses `await` as a statement, so this is the blast-radius proof that nothing else changed.
