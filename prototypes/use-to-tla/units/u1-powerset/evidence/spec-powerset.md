# Spec: OCL `Set(T)->powerset() : Set(Set(T))` in USE (unit U1)

`s->powerset()` is the set of all subsets of `s`, TLA+'s `SUBSET s`. Base: fork `develop` at
`be5c166`. Every output below was measured with `java -jar use-gui.jar -H=<USE 7.5.0 home> -nogui
-nr <model> <cmd>` (helper `run.sh` here). Files next to this spec: `powerset.use`, `today.cmd` +
`today.out` (base jar), `claims.cmd` + `claims.out` (trial jar), `limit.use` + `limit.cmd` +
`limit.out` (trial jar, limit 16), `size.out` (timings), `fix-1.diff` (the tried change).

## 1. Behavior today

`powerset.use` declares class `Item` with an attribute `powerset : Integer` and an operation
`powerset() : Integer = 7`. On develop (`today.out`):

```
today.cmd> ?Set{1,2}->powerset()
<input>:1:10: Undefined operation named `powerset' in expression `Set(Integer)->powerset()'.
today.cmd> ?i1.powerset
-> 3 : Integer
today.cmd> ?i1.powerset()
-> 7 : Integer
today.cmd> ?Set{i1,i2}->collect(x | x.powerset())
-> Bag{7,7} : Bag(Integer)
```

The name is free: a model attribute or operation named `powerset` parses and runs. That must stay.

## 2. Behavior required

Typing decisions:
- Defined on `Set(T)` only, result `Set(Set(T))`. `Bag`, `Sequence`, `OrderedSet` are refused
  with a compile error: TLA+ `SUBSET` applies to sets only, and for a bag or sequence "subset" is
  ambiguous (sub-bags, subsequences). The user writes `->asSet()->powerset()`. `OrderedSet` is not
  `isTypeOfSet()` in USE, so it is refused too.
- `Set{}` has type `Set(OclVoid)`, so `Set{}->powerset()` is `Set{Set{}} : Set(Set(OclVoid))`.
- Undefined receiver: the operation is a strict `OPERATION`, like `flatten` and `product`, so
  `ExpStdOp.eval` returns `null` without calling it (measured: `oclUndefined(Set(Integer))->flatten()`
  gives `-> null : OclVoid`; powerset gives the same).
- An undefined element is an ordinary element, as for `including`
  (`Set{1,oclUndefined(Integer)}->including(2)` gives `-> Set{null,1,2} : Set(Integer)`).
- Size limit: a receiver with more than 16 elements is an explicit evaluation error, never a hang
  or a truncated set. Measured on this machine (4 cores, 3.5 GB max heap, one JVM per run, the
  JVM start included): n=16 took 1.6 s, n=18 took 8.8 s, n=20 took 148 s, n=21 had not finished
  after 300 s (`size.out`). 16 (65,536 subsets) is the largest size that answers in about a second.
  The error is a `MultiplicityViolationException`, the exception every USE caller already turns
  into an explicit message (`?`, SOIL statements, pre and postconditions).

Claims. Each is one line of a command file run against `powerset.use` (claims 1 to 22) or
`limit.use` (23 to 25), and the expected output is the exact shell text, exit code 0:

1. `?Set{}->powerset()` -> `-> Set{Set{}} : Set(Set(OclVoid))`
2. `?Set{1}->powerset()` -> `-> Set{Set{},Set{1}} : Set(Set(Integer))`
3. `?Set{1,2}->powerset()` -> `-> Set{Set{},Set{1},Set{2},Set{1,2}} : Set(Set(Integer))`
4. `?Set{3,1,2}->powerset()` -> `-> Set{Set{},Set{1},Set{2},Set{3},Set{1,2},Set{1,3},Set{2,3},Set{1,2,3}} : Set(Set(Integer))`
5. `?Set{1,2,3}->powerset()->size()` -> `-> 8 : Integer`
6. `?Set{1,2}->powerset()->includes(Set{1})` -> `-> true : Boolean`; with `Set{3}` -> `-> false : Boolean`
7. `?Set{1,2}->powerset()->exists(s | s->size() = 2)` -> `-> true : Boolean`
8. `?Set{1,2}->powerset()->forAll(s | s->includesAll(Set{1}))` -> `-> false : Boolean`
9. `?Set{1,2,3}->powerset()->select(s | s->size() = 2)` -> `-> Set{Set{1,2},Set{1,3},Set{2,3}} : Set(Set(Integer))`
10. `?Set{1,2}->powerset()->collect(s | s->size())` -> `-> Bag{0,1,1,2} : Bag(Integer)`
11. `?Set{'a','b'}->powerset()` -> `-> Set{Set{},Set{'a'},Set{'b'},Set{'a','b'}} : Set(Set(String))`
12. `?Set{Set{1},Set{2}}->powerset()` -> `-> Set{Set{},Set{Set{1}},Set{Set{2}},Set{Set{1},Set{2}}} : Set(Set(Set(Integer)))`
13. `?Set{1,oclUndefined(Integer)}->powerset()` -> `-> Set{Set{},Set{null},Set{1},Set{null,1}} : Set(Set(Integer))`
14. `?oclUndefined(Set(Integer))->powerset()` -> `-> null : OclVoid`
15. `?Bag{1,2}->powerset()` -> `<input>:1:10: Undefined operation `Bag(Integer)->powerset()'.`
16. `?Sequence{1,2}->powerset()` -> `<input>:1:15: Undefined operation `Sequence(Integer)->powerset()'.`
17. `?OrderedSet{1,2}->powerset()` -> `<input>:1:17: Undefined operation `OrderedSet(Integer)->powerset()'.`
18. `?Bag{1,1,2}->asSet()->powerset()` -> `-> Set{Set{},Set{1},Set{2},Set{1,2}} : Set(Set(Integer))`
19. `?Set{1}->powerset(Set{2})` -> `<input>:1:8: Undefined operation `Set(Integer)->powerset(Set(Integer))'.`
20. After `!create i1 : Item`, `!create i2 : Item`: `?Set{i1,i2}->powerset()` -> `-> Set{Set{},Set{i1},Set{i2},Set{i1,i2}} : Set(Set(Item))`,
    and `?Item.allInstances()->powerset()->exists(s | s->size() = 2 and s->forAll(x | x.powerset() = 7))` -> `-> true : Boolean`
21. (keeps working) After `!set i1.powerset := 3`: `?i1.powerset` -> `-> 3 : Integer`; `?i1.powerset()` -> `-> 7 : Integer`
22. (keeps working) `?Set{i1,i2}->collect(x | x.powerset())` -> `-> Bag{7,7} : Bag(Integer)`
23. `?Set{1..16}->powerset()->size()` -> `-> 65536 : Integer`
24. `?Set{1..17}->powerset()->size()` -> `-> Could not evaluate. powerset() of a set with 17 elements would have 2^17 elements; the limit is 16 elements.`
25. `!set i1.powerset := Set{1..17}->powerset()->size()` -> `Error: Evaluation of expression `Set {1..17}->powerset->size' failed due to following reason:` then
    `  powerset() of a set with 17 elements would have 2^17 elements; the limit is 16 elements.`, and `i1.powerset` stays undefined.

Hidden-check material for the test writer: any n from 0 to 16 gives `2^n` from `->size()`, and every
element of the result `->includes` only elements of `s` (`powerset()->forAll(t | s->includesAll(t))`).

## 3. Root cause (where the change goes)

No operation named `powerset` is registered. Set operations are registered in
`use-core/src/main/java/org/tzi/use/uml/ocl/expr/operations/StandardOperationsSet.java`,
`registerTypeOperations` (lines 19-34), one `OpGeneric` subclass each (`Op_set_union`, line 44,
matches on `params[0].isTypeOfSet()`). `ExpStdOp.eval` (`use-core/.../ocl/expr/ExpStdOp.java`,
lines 285-313) gives strictness for free to kind `OPERATION`. The shell's `cmdQuery`
(`use-gui/.../main/shell/Shell.java`, line 1382) and SOIL `EvalUtil` (line 67) turn a
`MultiplicityViolationException` into an explicit message.

## 4. Smallest fix

In `StandardOperationsSet.java` (CRLF line endings: keep them), add one class `Op_set_powerset`
and register it after `Op_set_symmetricDifference`. Name `powerset`, kind `OPERATION`, not infix.
`matches`: one parameter that `isTypeOfSet()`, result `TypeFactory.mkSet(params[0])`. `eval`: if
the receiver has more than 16 elements, throw `MultiplicityViolationException` with the message of
claim 24; otherwise build one `SetValue` per bit mask over the receiver's elements, with the
element type taken from `resultType`, and return the set of them. Imports: `java.util.ArrayList`,
`java.util.List`, `MultiplicityViolationException`. The tried change is `fix-1.diff` (79 lines);
all claims above were measured on it.

Tests to copy: `use-core/src/test/java/org/tzi/use/uml/ocl/expr/ExpStdOpTest.java` (unit tests
of standard operations), the expression file `use-core/src/test/resources/org/tzi/use/parser/test_expr.in`,
and for the shell claims a `use-gui/src/it/resources/testfiles/shell/tNNN.use` + `tNNN.in` pair
run by `ShellIT` (`t024.in` already exercises collection operations).

## 5. Found, not fixed

- `check` hides an invariant whose evaluation throws: with `limit.use` (invariant
  `Set{1..17}->powerset()->size() > 0`), `check` prints `checking invariant (1) `Item::Big': N/A`
  and `checked 1 invariant in 0.010s, 0 failures.` An N/A invariant is not counted as a failure.
  The same holds for any `MultiplicityViolationException` today (`limit.out`).
- `MSystemState` evaluation of init and derive expressions (lines 1478, 1498) turns a
  `MultiplicityViolationException` into undefined or an empty link set without a message.
- The base wording for an unknown operation (`Undefined operation named `powerset' in expression
  ...`) differs from the wording once one overload exists (`Undefined operation `Bag(Integer)->powerset()'.`).
