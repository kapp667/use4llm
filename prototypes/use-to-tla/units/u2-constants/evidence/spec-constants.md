# Spec: model constants and `assume` (unit U2)

Goal: a USE model declares named constants with assumptions over them, the equivalent of TLA+'s `CONSTANT N` and `ASSUME P(N)`. The values are given once, in the shell, before anything runs. Every OCL expression of the model reads a constant by its bare name. A value that breaks an assumption is refused with an explicit error, and the model then runs nothing.

Base: the fork's `develop` at `be5c166`. "Base" is the jar built from `develop`; "tried" is the jar built with `fix-1.diff`. Every output below was measured with `java -jar <jar> -H=<USE 7.5.0 home> -nogui -nr <model> <cmd>` (`run.sh`), stdin from `/dev/null`, `Picked up` and banner lines filtered out. All files are in `claims/`.

## 1. Behavior today

- **No constants.** A model writes a literal, a one-object class or a derived attribute instead. The block `constants` does not parse: base on `c.use` prints `c.use:line 4:4 no viable alternative at input ':'` and exits 1 (`c.base.out`).
- **`constants` and `assume` are ordinary names and must stay so.** `kw.use` has a class `constants`, attributes `assume` and `constants` of class `K`, an association `assume`. `kw.cmd` also uses both as shell variables. Base output (`kw.out`, first half), exit 0: `?x.inc()` gives `-> 5 : Integer`, `?constants` gives `-> 2 : Integer` after `!constants := 2`, `?assume` gives `-> 3 : Integer`, `?constants.allInstances()` gives `-> Set{} : Set(OclVoid)`. (A class `constants` with an operation `constants()` is refused today for an unrelated reason: `Definition of constructor ... only possible in data types`.)
- **Name resolution today** (`ASTOperationExpression.gen`, lines 196-225): a bare name without parentheses is first a variable (`self`, parameter, `let`, iterator, shell variable), then a property of the implicit source (`self.n`), then a classifier. Otherwise `Undefined variable`.

## 2. Behavior required

Syntax, anywhere among the model's top-level definitions after `model M`, any number of each:

```
constants
  N : Integer
  Names : Set(String);      -- ';' optional, as for attributes
  Debug : Boolean
assume Positive: N > 0      -- name required, then ':' and a Boolean expression
```

`constants` and `assume` are soft keywords (semantic predicates, like `class` and `association`), recognised only at the start of a top-level definition. Allowed types: Integer, Boolean, String, and `Set` of one of them. No default value in the model (TLA+ has none). Values are given by the shell command `constants N = 3, Names = Set{'a', 'b'}, Debug = false` (the text after `constants` is parsed as the parts of an OCL `Tuple{...}` literal, without shell variables). One command gives every constant at once; the assumptions are then checked in declaration order.

Claims. "Error line" means the line starts with `Error:` (the tried diff prints `Error: Error:`; the coder must print it once).

1. **Constant in invariant, pre, post, body, query, derived operation.** `c.use` + `c.cmd`. After `constants N = 3, ...`: `?N + 1` gives `-> 4 : Integer`; `?Names` gives `-> Set{'a','b'} : Set(String)`; `!a.deposit(2)` twice then `?a.balance` gives `-> 3 : Integer` (body caps at `N`, post `capped` holds); `?a.limit()` gives `-> 6 : Integer`; `check` reports `` `Account::underCap': OK `` and, after `!a.balance := 10`, `FAILED`; `!a.deposit(5)` fails the precondition `small: (x <= N)` and shows `N : Integer = 3`. Measured: `c.try.out`.
2. **A variable shadows a constant.** `?a.shadow(7)` (parameter `N`) gives `-> 7`; `?let N = 9 in N` gives `-> 9`. Measured.
3. **Nothing runs before the values are given.** In `c.cmd`, `?N`, `?1 + 1`, `!create b : Account` and `check` before `constants` each print one error line `The model constants N, Names, Debug have no values. Give them first with the command `constants'.` and print no `->` line; the state stays empty. Blocked commands: `?`, `??`, `!`, `:`, `check`, `gen ...`. Allowed: `constants`, `info`, `reset`, `open`, `help`, `quit`. Measured.
4. **A false assumption.** `a.use` (`assume Positive: N > 0`) + `a.cmd`: `constants N = 0` prints an error line `Assumption `Positive' is false: (N > 0)`; no value is kept, so the next `?1` is refused as in claim 3. Measured (`a.try.out`). An undefined result prints `is undefined` instead of `is false`.
5. **A type error in a value.** `constants N = 'x'` prints an error line `The value of constant `N' has type `String', expected `Integer'.` An undefined value (`N = oclUndefined(Integer)`) is refused with `The value of constant `N' is undefined.` (not measured).
6. **Missing or unknown name.** `constants M = 1` and `constants N = 2, M = 1` print `` `M' is not a constant of the model. `` A command that omits a declared constant prints `No value for constant `K'.` No value is kept in any of these cases. Measured (first), the second by reading the code.
7. **Values are fixed.** A second `constants ...` after success prints `The constants already have values. Use `reset' to give new values.` and `?N` still gives the old value. Giving values when the state holds an object or link is refused with `Constants can only be given values in the empty state.` After `reset`, `constants N = 5` succeeds and `?N` gives `-> 5`. Measured (`a.try.out`, `c.try.out`).
8. **Model errors, all at load, exit 1.** `bad.use`, tried output (`bad.try.out`): `Constant `R' has type `Real'. A constant has type Integer, Boolean, String, or a Set of one of them.`; `Constant `balance' is already declared.`; `Constant `balance' has the name of an attribute or role of class `C'.`; `Assumption `Bad' has type `Integer'. An assumption must be of type Boolean.` A duplicate assumption name is refused with `Assumption `X' is already declared.`
9. **A constant cannot be assigned.** `!N := 8` when `N` is a constant must print an error line naming `N` as a model constant, and `?N` must still give `-> 3`. NOT met by the tried diff: it creates a shell variable `N` that shadows the constant (`c.try.out`: `?N` gives `-> 8`). The same refusal applies to `N := ...` in an operation body.
10. **The names stay free.** `kw.use` + `kw.cmd`: the tried transcript equals the base transcript (`kw.out`, both halves identical).
11. **`info model` round trip.** `info model` on `c.use` prints, after the enums, `constants` with one indented `N : Integer` line per constant, then per assumption `assume Positive :` and the expression `(N > 0)` indented on the next line; constant reads print as the bare name. The printed model (`printed.use`) run with `c.cmd` gives `c.try.out` again, apart from timings and the banner (`c.printed.out`). Measured.
12. **Models without constants are unchanged.** No new output, no blocked command. The use-core unit tests and ShellIT must pass as on base (not run here).

## 3. Root cause

USE has no notion of a constant: the grammar rule `model` (`USEBase.gpart`, lines 47-72) has no alternative for it, `MModel` stores none, `ASTOperationExpression.gen` (lines 196-225) resolves a bare name only to a variable, an implicit property or a classifier, and `MSystem` holds no values. SOIL compiles an expression only if every free name is in its symbol table (`ASTStatement.generateExpression`, line 377), so a constant in an operation body is refused as `Variable `N' ... is undefined` unless that check skips constants.

## 4. Smallest fix

`fix-1.diff` (12 files, 340 added lines, no deleted line; built with `mvn -o`, unit tests not run) does this:
- Grammar: two soft keywords `keyConstants`, `keyAssume`; rules `constantsDefinition[ASTModel]` and `assumption[ASTModel]` as alternatives of `model`. ANTLR prints a new `warning(200)` at `USE.g:179` and `Generator.g:448` (the `( IDENT COLON type )*` loop); the coder should silence it (for example a syntactic predicate) and confirm parsing.
- `ASTModel`: keeps the declarations; step (1a') adds constant types to `MModel` with the type and duplicate checks; step (5a') checks clashes with attributes and roles and compiles assumptions (Boolean).
- `MModel`: ordered maps name to type and name to assumption expression.
- New `ExpConstant` expression: evaluates to `system.constantValue(name)`, throws if absent; `ExpressionVisitor.visitConstant` default throws `UnsupportedOperationException` (so the ModelValidator refuses it explicitly), overridden by `ExpressionPrintVisitor` (prints the name) and `AbstractCoverageVisitor` (no-op).
- `ASTOperationExpression.gen`: step (7a), after the variable lookup and before the implicit source: a model constant gives `ExpConstant`.
- `ASTStatement.generateExpression`: a free name that is a model constant is not an undefined variable.
- `MSystem`: values map, cleared by `reset`; `setConstantValues` enforces claims 4-7.
- `Shell`: command `constants`, and the guard of claim 3 before the dispatch; `MMPrintVisitor.visitModel` prints claim 11.
- Missing in the tried diff: claim 9 (refuse SOIL assignment to a constant name, in `ASTVariableAssignment`'s statement generation), and the doubled `Error:` prefix.

Tests to copy: the ShellIT pairs `use-gui/src/it/resources/**/testfiles/shell/tNNN.use` + `tNNN.in` for claims 1-11; the use-core parser tests that load `.use` files with expected errors for claim 8.

## 5. Found, not fixed

- After a failed precondition, the shell stays in "Evaluation is paused" and, with stdin open, waits for input at the end of the command file instead of exiting (seen once with `-nr`; with stdin from `/dev/null` it exits 0).
- A shell `?` whose evaluation throws anything but `MultiplicityViolationException` prints `INTERNAL ERROR` with a stack trace (`Shell.cmdQuery`); `ExpVariable` with an unbound name does the same.
- USE exits 0 after a command file in which a command failed (as in the `assert` spec).
