# Fix plan: the SOIL statement `assert` (unit U3a)

Goal: USE gains `assert cond [, 'msg']`. A true condition does nothing. A false or undefined condition stops the run with an explicit error. USE never reports success wrongly.

Base: the fork's `develop` at `be5c166`. Tests: commit `8f1e911` on branch `feat-soil-assert`. There is no issue. Name the feature `assert` in the commit message.

## Claims and the tests that hold them

The claim numbers are those of `spec-assert.md`. Claim 17 (assert inside a label) is not for this branch.

| Claims | Test |
| --- | --- |
| 1 to 16 | `use-core/src/test/java/org/tzi/use/parser/soil/AssertStatementTest.java`, one test per claim |
| 2 to 8, 13 | ShellIT pair `t170` |
| 9, 10, 12 | ShellIT pair `t171` |
| 14 (control, passes today) | ShellIT pair `t172` |
| 16 | ShellIT pair `t173` |
| 15 (control, passes today) | ShellIT pair `t174` |

The pre-failure paused path of claim 15 (`today/pre.cmd`) has no test. It needs an interactive `c`.

Today 14 of the 16 use-core tests fail, all for the parser (`missing 'end' at 'self'`, `missing := at 'true'`). The two controls pass: `testAssertStaysUsableAsAName` and `testOtherRunTimeFailureIsUnchanged`. The other 317 use-core tests pass.

## Commands

- use-core: `mvn -q -B -o -pl use-core test -Dtest=AssertStatementTest -Dsurefire.failIfNoSpecifiedTests=false`, then `mvn -q -B -o -pl use-core test` for the whole module.
- ShellIT (needs network): `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`.
- Delete `docs/archunit-results/cycles-current-failure-report.txt` if a build creates it.

## Root cause and smallest fix

There is no bug. The feature needs these places, all in `use-core`. The spec, section 3, has the detail.

1. `use-core/src/main/resources/grammars/base/SoilBase.gpart` (CRLF). In rule `singleStat`, add `(keyAssert inSoilExpression)=> assertStat` before `statStartingWithExpr`. Add the rules `keyAssert` (a predicate on `IDENT` with the text `assert`, like `keyLabel`) and `assertStat` (`keyAssert inSoilExpression (COMMA STRING)?`). `assert` stays a name: `assert :=`, `assert.x`, `assert.op()` parse as before.
2. New `org.tzi.use.parser.soil.ast.ASTAssertStatement` (CRLF). Model it on `ASTWhileStatement`. Compile the condition. Refuse a non-Boolean type with `CompilationFailedException`: `Assertion condition must be of Boolean type, found <Type>.` Compile the message through `ASTStringLiteral`.
3. New `org.tzi.use.uml.sys.soil.MAssertStatement` (CRLF). `execute` evaluates the condition with `EvalUtil.evaluateExpression(context, cond, false)`. It returns when the value is defined and true. Otherwise it throws `EvaluationFailedException` with `Assertion `<cond>' is false.` or `... is undefined.`, plus `\n  <msg>` when there is a message. `shellCommand` prints `assert <cond>` and `, '<msg>'`.
4. `org.tzi.use.uml.sys.soil.MStatementVisitor` (LF). Add a default `visit(MAssertStatement)` that does nothing.

The shell already prints `Error: ` plus the exception message, pops the call, undoes the whole command and continues the file. No change is needed outside these four files.

## Not in this unit

- USE exits 0 after a command file with a failed statement. A script that trusts the exit code reads a failed `assert` as success. That needs its own unit.
- A class named `assert` cannot declare an operation named `assert` (constructor rule). It is not specific to `assert`.
