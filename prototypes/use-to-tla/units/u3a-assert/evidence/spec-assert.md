# Spec: the SOIL statement `assert` (unit U3a)

Goal: USE gains the SOIL statement `assert`, the equivalent of PlusCal's `assert P` and of TLC's `Assert(P, msg)`. When its condition is true, the statement does nothing. When the condition is false or undefined, it stops the run with an explicit error. USE never reports success wrongly.

Base: the fork's `develop` at `be5c166`. Every output below was measured in this session with `java -jar use-gui.jar -H=<USE 7.5.0 home> -nogui -nr <model> <cmd>`, through `evidence/run.sh`. The `Picked up JAVA_TOOL_OPTIONS` lines are filtered out. "Base" is the jar built from `develop`. "Tried" is the jar built with `fix-1.diff`.

## 1. Behavior today

### 1a. The parser refuses `assert`

The command file is `today/parse.cmd`, run against `today/fail.use`. The output is `today/parse.out`.

```
parse.cmd> !assert true
<input>:line 1:7 missing := at 'true'
parse.cmd> !assert(true)
<input>:1:0: Expression `assert(true)' does not give a reference to an operation.
parse.cmd> !assert 1 = 1, 'msg'
<input>:line 1:7 missing := at '1'
<input>:line 1:12 missing EOF at ','
```

In an operation body, `assert self.n, 'not Boolean'` fails to load with `missing 'end' at 'self'` (`claims/nb.base.out`).

### 1b. `assert` is an ordinary name and must stay one

The model is `today/kw.use` and the command file is `today/kw.cmd`. The model has an attribute `assert`, a query operation `assert(x)`, and a local variable `assert`. The shell also uses `assert` as a variable. Output (`today/kw.out`), exit 0:

```
kw.cmd> !a.run()
kw.cmd> ?a.assert
-> 6 : Integer
kw.cmd> !assert := 9
kw.cmd> ?assert
-> 9 : Integer
kw.cmd> !assert := a
kw.cmd> !assert.setAssert(40)
kw.cmd> ?a.assert
-> 40 : Integer
kw.cmd> !assert.assert := 41
kw.cmd> ?a.assert
-> 41 : Integer
kw.cmd> ?assert.assert(1)
-> 2 : Integer
```

A class named `assert` with an operation `assert` is refused today for an unrelated reason: `Definition of constructor 'assert' only possible in data types`. So `kw.use` names its class `K`.

### 1c. A statement that fails at run time inside an operation body

The model is `today/fail.use` and the command file is `today/undef.cmd`. `stepUndef()` runs `self.n := 1; d.n := 2; self.n := 3`, where `d` is a declared variable of class `C` that is never assigned. Output (`today/undef.out`):

```
undef.cmd> !c.stepUndef()
Error: The value of expression `d' is undefined.
undef.cmd> ?c.n
-> 0 : Integer
undef.cmd> info opstack
no active operations.
undef.cmd> !c.n := 5; c.stepUndef(); c.n := 7
Error: The value of expression `d' is undefined.
undef.cmd> ?c.n
-> 0 : Integer
undef.cmd> ?'command file continues'
-> 'command file continues' : String
```

This is the `EvaluationFailedException` path, which is the closest existing run-time failure:

- USE prints one line, `Error: ` followed by the exception message.
- The call is popped. `info opstack` prints `no active operations.`
- USE undoes the whole shell command. That includes the earlier `self.n := 1` of the same call and the `c.n := 5` that comes before the call in the same `!` line.
- The command file continues with the next line.
- The exit code is 0.

A failed nested precondition takes a different path (`today/pre.out`). USE prints `[Error] 1 precondition ... does not hold`, pauses evaluation, and accepts only `?`, `:`, `help`, `info`, and `c`. After `c`, it prints `Error: precondition false in operation call ...` and undoes the command (`?c.n` is 0). The pause is a debugger feature of preconditions and postconditions. `assert` must not use it. `assert` takes the `EvaluationFailedException` path, so USE gains no new failure mode.

### 1d. USE already counts an undefined check as failed

The model is `today/preundef.use`, where `pre p: self.b` and `b` is undefined. USE reports `1 precondition ... does not hold` with `self.b : OclVoid = null` (`today/preundef.out`). The SOIL `if` sends an undefined condition to the `else` branch without an error (read: `MConditionalExecutionStatement.execute`). Branching that way is control flow, not a check.

## 2. Behavior required

### Syntax

```
assert <Boolean expression>
assert <Boolean expression>, '<string literal>'
```

- `assert` is a keyword only at the start of a statement and only when an expression follows it. `assert :=`, `assert.x`, `assert.op()` and `assert.x :=` still parse as before. The grammar uses a semantic predicate, `keyAssert`, the same way `label` uses `keyLabel`.
- A comma separates the message. This form matches TLC's `Assert(P, msg)`, which keeps the condition first and the message second. Java's form `assert P : msg` is a poor fit, because `:` in SOIL and OCL means "has type" (`declare x : C`, `let x : T`). After a full expression, no SOIL or OCL rule takes a comma, so the comma is unambiguous.
- The message is a string literal, not an expression. It is a constant that a translator can copy into `Assert(P, "msg")`, and evaluating it cannot fail. `assert true, 'a' + 'b'` and `assert true, 3` are parse errors.
- The condition must be of type Boolean. Any other type is a compile error. In a model, the operation fails to load and USE exits 1. In the shell, the command is refused.
- An undefined condition fails the same way as a false one. Three facts support this choice. TLC's `Assert` fails on any value that is not `TRUE`. USE already reports an undefined precondition as one that does not hold (1d). Treating undefined as a pass would report success for a condition nobody showed to be true, which is the silent error this work exists to stop.

### Error text

When the condition is false, USE prints this line:

```
Error: Assertion `<condition>' is false.
```

When the condition is undefined, USE prints this line:

```
Error: Assertion `<condition>' is undefined.
```

When the statement has a message, USE adds a second line, the message indented by two spaces. `<condition>` is the compiled expression as USE prints it elsewhere, with parentheses around each binary operation, for example `(self.n < 0)`. The effect on state and on the run is exactly that of 1c.

### Claims

Unless a claim says otherwise, the model is `claims/asrt.use` and the command file is `claims/asrt.cmd`. The tried output is `claims/asrt.try.out`.

1. **A true condition changes nothing.** `claims/same/with/same.use` holds `assert self.n > 0, 'n is positive'` and an `assert` in an `if` branch. `claims/same/without/same.use` is the same model without them. Run each with `claims/same/same.cmd`. The tried transcript of the first model is byte-identical to the base transcript of the second model. It is also byte-identical to the tried transcript of the second model. Measured: `cmp` prints nothing and exits 0. The transcript shows `-> 2`, then `-> 4`, then `no active operations.`
2. **A true condition in a body lets the run continue.** `!c.okStep()` prints nothing, and `?c.n` gives `-> 2 : Integer`.
3. **A false condition with a message.** `!c.badStep()` prints `Error: Assertion `(self.n < 0)' is false.` and then `  n must be negative`. After it, `?c.n` gives `-> 2 : Integer`, so the earlier `self.n := 100` is undone. `info opstack` prints `no active operations.`
4. **A failed assert undoes the whole shell command.** `!c.n := 5; c.badStep(); c.n := 7` prints the same two lines as claim 3, and `?c.n` gives `-> 2 : Integer`.
5. **An undefined condition fails.** `!c.undefStep()` evaluates `assert d.n > 0` with `d` unassigned. It prints `Error: Assertion `(d.n > 0)' is undefined.` and no message line, and `?c.n` stays `-> 2 : Integer`.
6. **An assert in a branch that does not run is not checked.** `!c.inIf(false)` prints nothing, and `?c.n` gives `-> 12 : Integer`.
7. **An assert in an `if` branch that runs.** `!c.inIf(true)` prints `Error: Assertion `(self.n = 99)' is false.` and then `  in if`. `?c.n` stays `-> 12 : Integer`.
8. **An assert in a `while` body.** After `!c.n := 0`, `!c.inWhile()` passes the assert at `n = 1` and fails at `n = 2`. It prints `Error: Assertion `(self.n <> 2)' is false.` and then `  in while`. `?c.n` gives `-> 0 : Integer`, so every iteration is undone.
9. **An assert in the shell.** `!assert c.n = 0` prints nothing. `!assert c.n = 3, 'shell message'` prints `Error: Assertion `(c.n = 3)' is false.` and then `  shell message`. `!assert c.n = 0; c.n := 4` runs the assignment, and `?c.n` gives `-> 4 : Integer`. `!assert(c.n = 5)` is an assert of a parenthesized condition. It prints `Error: Assertion `(c.n = 5)' is false.` Today the same line is an error, so no valid input changes meaning.
10. **A non-Boolean condition in the shell.** `!assert c.n` prints `<input>:1:0: Assertion condition must be of Boolean type, found Integer.`
11. **A non-Boolean condition in a model.** Run `claims/nb.use` with any command file. Output (`claims/nb.try.out`), exit 1:
    ```
    nb.use:6:2: 
    Could not compile soil defined operation `bad()' due to the following error:
    nb.use:8:4: Assertion condition must be of Boolean type, found Integer.
    ```
12. **The message must be a string literal.** `!assert true, 'a' + 'b'` prints `<input>:line 1:17 missing EOF at '+'`. `!assert true, 3` prints `<input>:line 1:13 mismatched input '3' expecting STRING`. Neither changes the state.
13. **The command file continues after every failure above.** The last line prints `-> 'command file continues' : String`, and the exit code is 0, as in 1c.
14. **`assert` stays usable as a name.** This claim covers a case that works today and must keep working. Run `today/kw.use` with `today/kw.cmd`. The tried transcript (`today/kw.try.out`) is byte-identical to the base transcript (`today/kw.out`).
15. **Other run-time failures do not change.** Run `today/fail.use` with `today/undef.cmd` and with `today/pre.cmd`. The tried transcripts are byte-identical to the base transcripts.
16. **`info model` prints the assert and the printed model reloads.** `info model` on `claims/asrt.use` prints `assert (self.n > 0);` and `assert (self.n < 0), 'n must be negative';` at the indent of their statement (`claims/printed.use`). Running `claims/asrt.cmd` on the printed model gives the same transcript as on `claims/asrt.use`, apart from the prompt prefix. Measured: `diff` exits 0.
17. **An assert inside a labelled statement.** This claim is inferred and was not run, because `label` exists only on the fork's `TLA+` branch. After `develop` is merged into `TLA+`, `label L: assert self.n > 0` must parse and must behave as the bare assert. `labelledStat` takes a `singleStat`, and `assertStat` is a `singleStat`. The test for this claim belongs on the `TLA+` branch, not in this unit.

## 3. Root of the change

There is no bug. The feature needs these places, all in `use-core`:

- `use-core/src/main/resources/grammars/base/SoilBase.gpart`, rule `singleStat`. Add the alternative `(keyAssert inSoilExpression)=> assertStat` before `statStartingWithExpr`. Add the rules `keyAssert`, a predicate on `IDENT` with the text `assert`, and `assertStat`, which is `keyAssert inSoilExpression (COMMA STRING)?`. The file has CRLF line endings.
- A new AST node, `org.tzi.use.parser.soil.ast.ASTAssertStatement`. `generateStatement` compiles the condition, refuses a non-Boolean type with `CompilationFailedException`, and compiles the message through `ASTStringLiteral`, which already unescapes the literal. The model for this node is `ASTWhileStatement`.
- A new statement, `org.tzi.use.uml.sys.soil.MAssertStatement`. `execute` evaluates the condition with `EvalUtil.evaluateExpression(context, cond, false)`. It returns when the value is defined and true. Otherwise it throws `EvaluationFailedException` with the text of section 2. `shellCommand` prints `assert <cond>` and `, '<msg>'` when the statement has a message. The inherited `toConcreteSyntax` is enough for `info model`.
- `org.tzi.use.uml.sys.soil.MStatementVisitor`. Add a default `visit(MAssertStatement)` that does nothing, so existing visitors compile unchanged. This file has LF line endings.

The shell's existing handling of `EvaluationFailedException` already prints `Error:`, pops the call, undoes the command, and continues the file. So `assert` needs no change outside these four files. The new Java files use CRLF, like the other files in `soil/`.

## 4. Smallest change

Add a statement form `assert cond [, 'msg']` to SOIL. Compile it to a statement that does nothing when `cond` is true and throws the same exception as any other failing statement when `cond` is false or undefined. `fix-1.diff` is the tried change: 4 files, 188 added lines, no deleted line. With it, `mvn -q -B -o -pl use-core test` exits 0, and surefire reports 317 tests with 0 failures, 0 errors, and 0 skipped. ShellIT was not run, because it needs network access.

Tests to copy:

- JUnit: `LabelledStatementTest` on the fork's `TLA+` branch (commit `3ed049d`, `use-core/src/test/java/org/tzi/use/parser/soil/LabelledStatementTest.java`). It parses and runs SOIL in a small model. On `develop`, `use-core/src/test/java/org/tzi/use/parser/soil/StatementGenerationTest.java` and `use-core/src/test/java/org/tzi/use/uml/sys/soil/MWhileStatementTest.java` are the nearest examples.
- ShellIT: the pair `use-gui/src/it/resources/testfiles/shell/t162.use` and `t162.in`. In `t162.in`, a line that starts with `*` is expected output. The next free numbers on `develop` are `t163` and later, but the `TLA+` branch already uses `t163` to `t169` for `label`. Use `t170` and later, so that the two branches merge without a clash.

## 5. Found, not fixed

- USE exits 0 after a command file in which a statement failed (1c, claim 13). A script that trusts the exit code reads a failed `assert` as success. The fix belongs to its own unit, for example an option that makes the first `Error:` set a nonzero exit code.
- A class named `assert` cannot declare an operation named `assert`, because USE reads that operation as a constructor (`Definition of constructor 'assert' only possible in data types`). This rule applies to every class whose name equals an operation name, so it is not specific to `assert`.
