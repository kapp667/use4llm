# Fix plan: the SOIL statement `label L: stmt`

Goal: a SOIL body may carry `label L: stmt`. A label marks a point where a later translator stage may split an operation. In USE it changes nothing: a labelled operation runs as one call and ends in the same state as the body without labels. USE never reports success or a value wrongly. Every answer is right, or an explicit error.

Spec: `spec-label.md` in this folder. Claims C11 and C12 (Filmstrip plugin, default method on `MStatementVisitor`) are out of scope for this lot and have no test. The default method on the visitor is still the smallest way to keep other `MStatementVisitor` implementors compiling, so add it if you touch the interface.

## Claims and the tests that cover them

| Claim | What a user sees | Test |
| --- | --- | --- |
| C1, C2 | A labelled `incBy` gives 103, then 104. A body with only `small` gives 1. | ShellIT `t163`, `t164`. Unit `testLabelledOperationEndsInTheStateOfThePlainOne`, `testLabelInTheElseBranchOnly`. |
| C3 | The postcondition of the operation holds for a labelled call. No extra output. | ShellIT `t165`. |
| C4 | `label a: label b: ...` fails to load: `Could not compile soil defined operation`, `` `b' ``, `cannot carry a second label`. | Unit `testSecondLabelOnTheSameStatementIsRefused`. Control `testLabelInsideTheBodyOfALabelledWhileIsAccepted`. |
| C5 | A trailing `label a:` and `label a: ;` fail to load: `` `a' ``, `is not followed by a statement`. | Unit `testLabelWithoutStatementAtTheEndOfTheBodyIsRefused`, `testLabelBeforeAnEmptyStatementIsRefused`. Control `testLabelBeforeAStatementIsAccepted`. |
| C6 | A name used twice in one body (sequence, `while`, both `if` branches) fails to load: `` `write' ``, `is used twice`. The same name in two operations or two classes loads. | Unit `testSameNameTwiceInASequenceIsRefused`, `testSameNameInsideAndOutsideAWhileIsRefused`, `testSameNameInBothBranchesOfAnIfIsRefused`, `testSameNameInTwoOperationsAndTwoClassesLoads`. |
| C7 | `label` stays an identifier (attribute, operation, local, shell variable). | ShellIT `t166`. Unit `testLabelStaysAnIdentifierInAModel`. Both pass today and must keep passing. |
| C8 | `info model` prints each label on its own line at the indent of its statement. The printed model reloads, runs the same and prints the same text. | ShellIT `t167`, `t168`. Unit `testPrintedLabelledBodyHasEachLabelOnItsOwnLineAtTheIndentOfItsStatement`, `testPrintedLabelledModelIsAFixedPointAndRunsLikeTheOriginal`. Control `testPrintedPlainBodyHasTheLayoutOfTheLabelledBodyWithoutLabelLines` passes today. |
| C9 | `!label w: r.n := 7` then `?r.n` prints `-> 7 : Integer`. `!x := 1` then `?x` still prints 1. | ShellIT `t169`. |
| C10 | The existing suites stay green. | Both commands below. |

The load-error tests assert that no model comes back, that the text names the operation compile error, that it carries a `name:line:col:` prefix, and that it holds the fragments above. A load error makes the shell exit 1, as every other model compile error does today.

## Test commands

- Unit tests (offline): `mvn -q -B -o -pl use-core test`. Only the new class: add `-Dtest=LabelledStatementTest`.
- ShellIT (needs network): `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`. A failing pair leaves `tNNN.in.expected` and `tNNN.in.actual` under `use-gui/target/test-classes/testfiles/shell`.
- Build the jar: `mvn -q -B -o -pl use-core,use-gui -am package -DskipTests`.
- Delete `docs/archunit-results/cycles-current-failure-report.txt` if a build creates it.

State before the fix: 13 of the 15 tests in `LabelledStatementTest` fail and 6 ShellIT pairs (`t163`, `t164`, `t165`, `t167`, `t168`, `t169`) fail. Everything else passes (332 unit tests with the 13, 199 ShellIT tests with the 6).

## Root cause

The `singleStat` rule in `use-core/src/main/resources/grammars/base/SoilBase.gpart` (lines 67-84) has no label alternative. The `(statStartingWithExpr)=>` alternative at line 71 takes `label` as the start of an expression statement, so `label init:` is a parse error (`missing 'end' at 'init'` in a body, `missing EOF at 'w'` in the shell). `label` itself is an ordinary identifier and must stay one.

## Smallest fix

1. Grammar, `SoilBase.gpart`. Add a `labelledStat` alternative to `singleStat` before the `(statStartingWithExpr)=>` alternative. Gate it with a semantic predicate on the three tokens: `input.LT(1).getText().equals("label")`, `IDENT` as the 2nd token, `COLON` as the 3rd. Copy the predicate style of `keyUnion` in `USEBase.gpart:554-582`. The rule reads `IDENT IDENT COLON singleStat`. Copy the shape of `whileStat` (`SoilBase.gpart:308-318`). `COLON_COLON` is a separate token, so `label a::b` does not match.
2. AST node, new `use-core/src/main/java/org/tzi/use/parser/soil/ast/ASTLabelledStatement.java`. It holds the start token, the name and the inner `ASTStatement`. `generateStatement()` refuses an inner `ASTEmptyStatement` (C5) and an inner `ASTLabelledStatement` (C4) with `CompilationFailedException`, generates the inner statement, and copies its assigned set and bound set, as `ASTWhileStatement` does. Copy that class for `printTree` and `toString`.
3. Duplicate names (C6). `ASTOperation.genStatement` (`use-core/src/main/java/org/tzi/use/parser/use/ASTOperation.java:182-192`) compiles the body through `ASTStatement.generateStatement(Context, MOperation)` (`ASTStatement.java:280`). Keep one set of label names per compiled body, opened there and filled by each `ASTLabelledStatement`. A shell statement is its own scope. The error is wrapped in `Could not compile soil defined operation`.
4. Statement, new `use-core/src/main/java/org/tzi/use/uml/sys/soil/MLabelledStatement.java`. It holds the name and the inner `MStatement`, with getters. Copy `MWhileStatement`. `execute` returns `fStatement.execute(context, result)`. `shellCommand()` gives `label <name>: <inner shellCommand>`. `toConcreteSyntax` writes the indent, `label <name>:` and a newline, then the inner statement's `toConcreteSyntax` with the same indent. `MSequenceStatement.toConcreteSyntax` adds the `;`. `processWithVisitor` calls `v.visit(this)`.
5. Visitor, `MStatementVisitor.java:46`. Add `default void visit(MLabelledStatement s)` that visits the inner statement (`s.getStatement().processWithVisitor(this)`), so other implementors keep compiling and behave as before.
6. Printer: no change. `MMPrintVisitor` calls `statement.toConcreteSyntax`.

The evaluator, the call stack and `MSystem` do not change.

## Found, not fixed

- `info model` prints `N objects total in current state.` after the `constraints` heading, so its output is not a loadable model as is.
- The printer writes a `;` after the last statement of every sequence. It reparses, because `singleStat` allows an empty statement.
- A visitor that rebuilds statements, such as `FilmstripStatementVisitor`, drops labels through the default method.
- `USECompilerTest` counts the `.use` files in its test folder (`EXPECTED = 49`). The new tests keep their models inline so that the count stays.
