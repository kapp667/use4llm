# Fix plan: model constants and `assume` (unit U2)

Spec: `spec-constants.md` (claims 1 to 12), measured outputs in `claims/`.

## Tests to make pass

- use-core: `mvn -q -B -o -pl use-core test -Dtest=ModelConstantsTest` (27 tests, one class
  `org.tzi.use.parser.ModelConstantsTest`). Today 21 fail with `no viable alternative at input ':'`
  (the grammar has no `constants` block); 6 controls pass. Then the whole suite:
  `mvn -q -B -o -pl use-core test` (344 tests today, only the 21 new ones fail).
- ShellIT pairs `use-gui/src/it/resources/testfiles/shell/t190` to `t198` (`.use` + `.in`), run with
  `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`
  (needs network). t190 to t197 fail today; t198 passes today and must keep passing. The pairs
  expect each `Error:` line once (the tried diff printed `Error: Error:`).

## Claims and where they are tested

| Claim | Test |
| --- | --- |
| 1 constant in inv, pre, post, body, query, derived op | `ModelConstantsTest` (load, declared types, type checks, allowed types, blocks anywhere), t190 |
| 2 variable shadows constant | `testVariablesShadowConstants`, `testParameterShadowsConstantInBody`, t191 |
| 3 nothing runs before values | t192 |
| 4 false or undefined assumption | `testAssumption*`, t193 |
| 5 value type error, undefined value | t194 |
| 6 missing or unknown name | t195 |
| 7 values fixed, `reset` | t196 |
| 8 model errors at load | `testConstantOfTypeRealIsRefused`, `testOtherConstantTypesAreRefused`, `testDuplicate*`, `testConstantNamedLike*` |
| 9 constant cannot be assigned | `testConstantCannotBeAssignedInAnOperationBody`, `testConstantCannotBeAssignedInTheShell` (statement `N := 8` refused, message names `N` and says constant) |
| 10 names stay free | `testNamesConstantsAndAssumeStayFree`, `testNamesStayFreeInThePrintedModel`, `testNamesStayFreeBesideAConstantsBlock`, t198 |
| 11 `info model` round trip | `testInfoModelPrintsConstantsAndAssumptions`, `testConstantsArePrintedAfterTheEnums`, `testPrintedModelRoundTrips`, t197 |
| 12 models without constants unchanged | `testModelWithoutConstants*`, `testVariableCanStillBeAssigned`, `testUnknownNameIsStillUndefined` |

Claim 7's "empty state" refusal (`Constants can only be given values in the empty state.`) cannot be
reached from the shell once commands are blocked before values, so no test pins it.

## Root cause

USE has no notion of a constant. `USEBase.gpart` rule `model` has no alternative for it, `MModel` stores
none, `ASTOperationExpression.gen` (lines 196 to 225) resolves a bare name only to a variable, an implicit
property or a classifier, and `MSystem` holds no values. SOIL compiles an expression only if every free
name is in its symbol table (`ASTStatement.generateExpression`, line 377).

## Smallest fix (from `fix-1.diff`, which builds and passes all but claim 9 and the doubled prefix)

- Grammar: soft keywords `constants` and `assume` (semantic predicates, only at the start of a top-level
  definition); rules `constantsDefinition[ASTModel]` and `assumption[ASTModel]` as alternatives of `model`.
  Silence the new ANTLR `warning(200)` (syntactic predicate) and confirm parsing.
- `ASTModel` keeps the declarations; checks type (Integer, Boolean, String, Set of one), duplicates, clashes
  with attributes and roles, assumption type Boolean. `MModel` stores ordered maps name to type and name to
  assumption expression.
- New expression `ExpConstant` reading `system.constantValue(name)`; `ExpressionVisitor.visitConstant`
  throws `UnsupportedOperationException` by default (the ModelValidator then refuses it explicitly);
  `ExpressionPrintVisitor` prints the bare name; `AbstractCoverageVisitor` no-op.
- `ASTOperationExpression.gen`: after the variable lookup and before the implicit source, a model constant
  gives `ExpConstant`. `ASTStatement.generateExpression`: a model constant is not an undefined variable.
- `MSystem`: values map, cleared by `reset`; `setConstantValues` enforces claims 4 to 7.
- `Shell`: command `constants`, guard before the dispatch (claim 3); `MMPrintVisitor.visitModel` prints
  claim 11.
- Still to add (claim 9): refuse a SOIL assignment to a model constant name, in the statement generation of
  `ASTVariableAssignment`, in the shell and in operation bodies; the message names the constant and says it is
  a model constant. Print `Error:` once, not twice.
