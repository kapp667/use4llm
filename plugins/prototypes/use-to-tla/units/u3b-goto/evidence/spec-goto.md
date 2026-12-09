# Spec: the SOIL statement `goto L` (U3b)

Base: the fork's branch `TLA+` at dc0a302 (it has `label`, `assert`, `powerset`, constants, `assume`).
Files: `evidence/claims/` holds every model, command file and measured transcript named below.
`run.sh <base|try> <model> <cmd>` runs USE without GUI with stdin closed and prints the exit code.
Explicit variable declarations are on in this fork, so bodies declare their locals.

## 1. Behavior today

`goto` is not a statement. Loading `claims/goto.use` on the base fails at parse time
(`out-base-goto-goto.cmd.txt`): `goto.use:line 9:9 missing 'end' at 'L'` and nine more parse errors, exit=1.
`unknown.use`, `otherop.use`, `intofor.use` fail the same way (`extraneous input 'Nowhere' expecting 'end'`...).
A model that uses `goto` as a name loads and runs (`names.use` + `names.cmd`, `out-base-names-names.cmd.txt`):
attribute `goto`, query operation `goto(x)`, a declared local `goto`, and the shell variable `goto` all work.

## 2. Behavior required

Semantics. `goto L` moves control to the statement labelled `L` (`label L: stmt`) in the same operation body.
The target may sit at the top level of the body, in a branch of an `if`, or in a `while` body, at any depth,
before or after the goto. Execution continues from the labelled statement as if control had reached it
normally: the rest of the enclosing statement lists run, a `while` re-tests its condition after its body,
an `if` branch ends and the statement after the `if` runs. This is PlusCal's `goto` and what the translator's
`Split` stage builds (each label is a segment, so `goto L` is `pc := "L"`). A goto does nothing to `@pre`
values, `result`, the call stack or pre/postcondition checks: they happen around the body as before.
A goto loop that never ends hangs like `while true do ... end` does today.

Claims, all on `claims/goto.use` and `claims/goto.cmd` unless named (transcript `out-try-goto-goto.cmd.txt`):

1. Forward jump skips a statement: `!c.skip()` then `?c.n` prints `-> 2 : Integer` (the `self.n := 99` is skipped).
2. Backward loop counts to 3: after `!c.n := 7`, `!c.count()` prints nothing (its postcondition
   `self.n = 3 and self.n@pre = 7` holds, so `@pre` is the value at entry), then `?c.n` prints `-> 3 : Integer`.
3. `while` and `if` around the goto: `!c.nested()` then `?c.n` prints `-> 5 : Integer`
   (a goto from inside the while body to the label on the while restarts it, a goto out of it lands after it,
   `self.n := 100` is skipped, `result` is bound by the labelled statement).
4. Jump into an `if` branch whose condition is false: `!c.intoBranch()` then `?c.n` prints `-> 14 : Integer`.
5. Jump into a `while` body: `!c.intoWhile()` then `?c.n` prints `-> 112 : Integer`
   (10, label In gives 11, the condition 11 < 13 holds, one more iteration gives 112).
6. A skipped assignment leaves a declared local undefined: `!c.skipVar()` then `?c.n` prints `-> null : OclVoid`.
7. Unknown label: loading `unknown.use` (any cmd, e.g. `info.cmd`) prints
   `unknown.use:6:2: ` / `Could not compile soil defined operation `a()' due to the following error:` /
   `unknown.use:9:4: Unknown label `Nowhere' in goto`, exit=1.
8. Label of another operation: `otherop.use` prints `otherop.use:12:4: Unknown label `A' in goto` for `b()`, exit=1.
9. Into a `for`: `intofor.use` prints `intofor.use:8:4: goto `In' cannot jump into a for loop or a nested block with declarations`, exit=1.
   The same message holds for a label inside a `begin declare ... end` nested in the body (not the body's own
   declarations): `intoblock.use` prints `intoblock.use:8:4: goto `In' cannot jump into ...`, exit=1.
10. Outside an operation body: `goto.use` + `shell.cmd` prints for `!goto L`
    `<input>:1:0: goto `L' is allowed only in an operation body`, and for
    `!begin label L: c.n := c.n + 1; goto L end` `<input>:1:31: goto `L' is allowed only in an operation body`;
    `?c.n` then prints `-> 0 : Integer` (nothing ran).
11. The keyword stays a name: `names.use` + `names.cmd` gives the same transcript on base and try,
    ending `?c.goto` -> `-> 3 : Integer` and `?goto` -> `-> 3 : Integer`.
12. Unchanged labelled body: `labelled.use` + `run.cmd` (copied from the `label` unit) gives a transcript
    byte-identical to the base (`cmp out-base-labelled.txt out-try-labelled.txt`).
13. Printing: `info model` (`info.cmd`) prints the goto on its own line, `goto L;`, at the indent of its statement.
14. Explicit errors stay explicit: `goto.use` + `result.cmd` (`skipResult()` jumps over `result := 1`) prints
    `Error: Result value of type `Integer' required on exit of operation `C::skipResult'.`, the same message
    the base gives for a body that never binds `result` (`noresult.use` + `result.cmd`).

## 3. Root cause

Not a bug: SOIL has no jump. `SoilBase.gpart`, rule `singleStat` (line 66 on), has no alternative for `goto`,
and no `MStatement` can move control except by finishing. `MObjectOperationCallStatement.execute`
(line 127) runs the body with a single `operationBody.execute(context, result)`.

## 4. Smallest fix (tried, `evidence/fix-1.diff`, applies to dc0a302 with `git apply`)

- Grammar: `singleStat` gains `(keyGoto IDENT)=> gotoStat`, with `keyGoto` a predicate on IDENT("goto")
  like `keyLabel`. `gotoStat` builds `ASTGotoStatement(start, name)`.
- `ASTGotoStatement`: refuses when the symbol table is not compiling an operation body; otherwise records
  itself in the symbol table and returns `MGotoStatement(name)`.
- `SymbolTable`: `enterOperationBody()` starts a list of gotos (null outside a body), `addGoto`, `gotos()`.
- `ASTStatement.generateStatement(Context, MOperation)`: calls `enterOperationBody()`; after the body is
  compiled, walks the compiled tree for labels, marking those inside a `for` or a nested block with
  declarations as unreachable, and checks each goto: unknown label, or unreachable label, is a
  `CompilationFailedException` at the goto.
- `MGotoStatement.execute` throws `MGotoStatement.Jump(label)`, an unchecked exception without stack trace.
  `MGotoStatement.runBody(body, ...)` runs the body, and on each `Jump` runs it again with `resume(label)`.
  `MObjectOperationCallStatement.execute` calls `runBody` instead of `operationBody.execute`.
- `MStatement.resume(label, context, result)` returns false by default. Overrides: `MLabelledStatement`
  (its own label: run the inner statement; else delegate), `MSequenceStatement` (resume the child that holds
  the label, then run the rest), `MConditionalExecutionStatement` (then or else branch), `MWhileStatement`
  (resume the body, then `execute` again, which re-tests the condition), `MBlockStatement` (resume the body
  without re-declaring). `MIterationStatement` keeps the default.
- `MStatementVisitor` gains `default void visit(MGotoStatement s) {}`.
- Keep CRLF endings. Tests to copy: `use-core/src/test/java/org/tzi/use/parser/soil/LabelledStatementTest.java`
  (and the `assert` unit's test class) for unit tests; ShellIT pairs `use-gui/src/it/resources/testfiles/shell/t163.use`
  + `t163.in` to `t168` for shell pairs.

## 5. Found, not fixed

- Base, not goto: after an operation fails its exit (`Result value ... required on exit`), the shell variable
  `c` is gone: `?c` prints `Undefined variable `c'` (claim 14 transcripts, base and try alike).
- `-nogui -nr model cmd` stays in the interactive shell after the command file and reads stdin; a harness
  must close stdin.

## 6. Corpus and unit tests on the tried build (measured)

- ShellIT on `work/try`: `Tests run: 210, Failures: 0, Errors: 0, Skipped: 0`, BUILD exit=0 (`evidence/it.log`).
- `mvn -q -B -o -pl use-core test` on `work/try`: exit=0, 401 tests, 0 failures, 0 errors (surefire reports) (`evidence/unit.log`).
