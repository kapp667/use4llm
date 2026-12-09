# Fix plan: OCL `Set(T)->powerset() : Set(Set(T))` (unit U1)

Spec: `spec-powerset.md` (claims 1 to 25 and section 4, the smallest fix). Do not change the tests.

## Claims

`s->powerset()` is TLA+'s `SUBSET s`.

- Defined on `Set(T)` only (parameter `isTypeOfSet()`), result `Set(Set(T))`. `Bag`, `Sequence`,
  `OrderedSet` and any extra argument are compile errors:
  `Undefined operation `Bag(Integer)->powerset()'.`
- `Set{}` gives `Set{Set{}} : Set(Set(OclVoid))`. An undefined receiver gives `null : OclVoid`
  (kind `OPERATION` is strict). An undefined element is an ordinary element.
- More than 16 elements: `MultiplicityViolationException` with the message
  `powerset() of a set with N elements would have 2^N elements; the limit is 16 elements.`
  16 elements still answer (65,536 subsets).
- A model attribute or operation named `powerset` keeps working.

## Tests

New, uncommitted-by-you, already on the branch:

- `use-core/src/test/java/org/tzi/use/uml/ocl/expr/ExpPowersetTest.java` (26 tests, one per claim,
  plus a subset property; two are controls that pass today).
- ShellIT pairs `use-gui/src/it/resources/testfiles/shell/t180.{use,in}` and `t181.{use,in}`
  (need network; not run by the test writer).

Commands:

```
mvn -q -B -o -pl use-core test -Dtest=ExpPowersetTest -DfailIfNoTests=false
mvn -q -B -o -pl use-core test
mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false
```

Today: 24 of the 26 fail with `Undefined operation named `powerset' in expression ...`; the full
use-core run is 343 tests, 24 failures (all in `ExpPowersetTest`). Delete
`docs/archunit-results/cycles-current-failure-report.txt` if a build creates it.

## Root cause

No operation named `powerset` is registered. Set operations are registered in
`use-core/src/main/java/org/tzi/use/uml/ocl/expr/operations/StandardOperationsSet.java`,
`registerTypeOperations`, one `OpGeneric` subclass each (`Op_set_union` matches on
`params[0].isTypeOfSet()`). `ExpStdOp.eval` gives strictness to kind `OPERATION`.
The shell (`Shell.cmdQuery`) and SOIL `EvalUtil` turn a `MultiplicityViolationException` into an
explicit message.

## Smallest fix

In `StandardOperationsSet.java` (CRLF line endings: keep them) add `Op_set_powerset` and register it
after `Op_set_symmetricDifference`. Name `powerset`, kind `OPERATION`, not infix. `matches`: one
parameter that `isTypeOfSet()`, result `TypeFactory.mkSet(params[0])`. `eval`: if the receiver has
more than 16 elements throw `MultiplicityViolationException` with the message above; otherwise build
one `SetValue` per bit mask over the receiver's elements, element type from `resultType`, and return
the set of them. Imports: `java.util.ArrayList`, `java.util.List`, `MultiplicityViolationException`.
Write no other production code.

## Found, not fixed (leave alone)

- `check` prints `N/A` and counts no failure for an invariant whose evaluation throws
  `MultiplicityViolationException`.
- `MSystemState` init and derive evaluation turn that exception into undefined or an empty link set
  without a message.
- The wording for an unknown operation differs once one overload exists.
