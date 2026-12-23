---
name: verify-tla-plugin-expr
description: Check that the value TLC computes for the TLA+ the plugin generates from a standard OCL expression is the value USE computes. For 12,105 expressions of depth 2 or less over Integer (`+ - * div mod`, unary `-`, `size`, `count`, `if`), Boolean (comparisons, `and or xor implies not`, `includes`, `excludes`, `includesAll`, `isEmpty`, `notEmpty`, `exists`, `forAll`, also over a collection that is undefined), String (`concat`, `size`, `=`), Set(Integer) (`union`, `intersection`, `-`, `select`, `reject`, `collect->asSet`, `flatten`), Sequence (`subSequence`, `union`, `sortedBy`), Bag (`union`, `count`, `size`, `=`), Map (`put`, `get`, `keys`, `=`) and Tuple (`.first`, `=`, `product`), plus `powerset()` and `functions()` at their limits, each written as a query of a model whose Integer attribute runs from -3 to 3, USE's value in each of the 7 states must equal the value TLC prints for the generated operator, undefined results included, and a query past a limit must stop `tla -check` with USE's limit message. 36 expressions of depth 1 to 6 put an undefined operand at each depth. 24 invariants over a class with two objects (zero, one, two and three context variables, `self`, a bare attribute, shadowed names) must have the verdict of USE's `check` in every state. One USE run and one TLC run per chunk of 600 expressions. Use after any change to the lowering or the emission of an invariant and its context variables, to the names of the bindings of a LET, to ExprLowering (the `stdOp` rows, `ExpIf`, `ExpLet`, `ExpSelect`, `ExpReject`, the quantifiers over a collection that can be undefined, `asSet(collect(...))`, ranges, the tuple, bag and map literals), the lowering of a query in StateLowering, the expression and query emission in Emitter, the prelude operators in Prelude (UXor, UseDiv, UseMod, UsePow, UseSubSeq, SortByKeys, MapGet, the Bag operators, PowersetGuard and FunctionsGuard), the mapping of TLC's message 2111 in TlcRunner, or Ir.Expr, or when asked whether a generated expression means what USE evaluates.
---

# Verify that a generated expression has USE's value

The USE home is `bazel-bin/use-assembly/use_home`, built by `bazel build //use-assembly:use_home`. The plugin jar is `bazel-bin/use-assembly/use_home/lib/plugins/TlaPlugin.jar`. `<tla2tools.jar>` is the pinned TLC jar. Paths are relative to the repository root.

## The promise

For every expression of the grammar below and every state of the model, the operator that `tla out` writes for the query that holds the expression has the value that USE's evaluator gives the query. An undefined result in USE (division by zero, `mod` by zero) is `Undef` in TLC. `div` rounds toward zero and `mod` takes the sign of the dividend, as in USE, through `UseDiv` and `UseMod`, never through TLA+'s `\div` and `%`. A sequence, a bag or a map has USE's elements, counts or entries. Past a limit of `powerset()` (more than 16 elements) or `functions()` (more than 65,536 maps), TLC stops with USE's own limit message, and `tla -check` prints it as `EVALUATION_ERROR`.

If it breaks, a generated invariant, guard or assignment computes another number than USE does, and `tla -check` reports a pass or a violation that USE would not give. A user reads that verdict as USE's, so a wrong value is silent.

## Tools and why

No verifier runs on the plugin's Java code, so the check runs the real artifacts on every expression. Two sides, written apart:

- USE's side. The real USE shell loads the model, creates the object and runs `? c.q<i>()` for every query in each state. `!c.inc()` moves from one state to the next. USE's own evaluator is the judge: the plugin is the side under test.
- The plugin's side. The real shell with the plugin jar runs `tla out` on the same model. The check adds one invariant `Row` to the generated module, which prints `<<n, "q<i>", C_q<i>(...)>>` for every query in every state, and runs TLC with only that invariant. Past a limit, the check runs `tla -check -tlc` in the shell and reads the `Error: tla: EVALUATION_ERROR` line, because TLC stops the whole run there. The call passes the state variables that the operator reads, as the signature in the generated text lists them.

Both runs print every value, so a difference names the expression, the state and both values. A chunk costs one shell run for USE, one for the plugin and one TLC run, not one per expression.

## Run it

```sh
python3 -I .claude/skills/verify-tla-plugin-expr/expr_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR] [--only I|B|S|Z|Q|G|M|L|N] [--count]
```

It prints one line per chunk, then `PASS <n> expressions, <v> values equal` with exit 0, or up to 40 findings, then `FAIL <k> findings in <n> expressions`, with exit 1. It exits 2 with `missing input: <path>` when an input is absent. `--count` prints the number of expressions per type and runs nothing. `--only` runs the chunks of one type (`I` Integer, `B` Boolean, `S` String, `Z` Set(Integer), `Q` Sequence, `G` Bag, `M` Map), `L`, the limits, or `N`, the invariants and the deep nests. `--only N` takes about 5 s on 4 cores. `--keep DIR` keeps the generated models, commands and specs. It needs no privilege and writes only to a temporary folder, which it removes. Java 21 and Python 3 are required.

Measured at U12, `ci.sh` on 4 cores takes 60 s wall for 12,097 expressions (25 chunks and 3 limit runs). U14 adds 8 expressions to the Boolean chunks. At U14 a run with `--jobs 2` while another check used the cores took about 4 minutes. In CI, `TlaPluginSkillsIT` runs `ci.sh` as one dynamic test. `ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>` runs it with `--jobs` set to the core count.

## The scope

The query model has one object of class `C` with `n : Integer` (starts at -3, `inc` adds 1 up to 3, so 7 states), `p : Boolean` (`inc` sets it to `n >= 0`) `u : Set(Integer)` and `z : Integer`. No step sets `u` or `z`, so both are undefined in every state. Each expression is the body of a query `q<i>() : <type>`, and an invariant `c<i>: self.q<i>() = self.q<i>() or true` makes the plugin lower it. TLC evaluates the operators in the 7 states after the object exists.

- Operands, with no operation of the grammar in them. Integer: `self.n`, `(-3)`, `2`. Boolean: `true`, `self.p`. String: `''`, `'a'`, `'ab'`. Set(Integer): `Set{1, 2}`, `Set{-1, self.n}`, `Set{self.n..2}`. Sequence(Integer): `Sequence{1, 2, 3}`, `Sequence{self.n, -1}`, `Sequence{3, 1, 2}`, `Sequence{self.n..2}`, which is empty in the state `n = 3`. Bag(Integer): `Bag{1, 1, 2}`, `Bag{self.n, 2, 2}`, `Bag{1..3, self.n}`. Map(Integer, Integer): `Map{1 |-> 2, 2 |-> self.n}`, `Map{1 |-> 1, 1 |-> 2}` with a repeated key, `Map{self.n |-> 1}`. Tuple: `Tuple{first=1, second=2}`, `Tuple{first=self.n, second=2}`, `Tuple{first=2, second=self.n}`. Index: `1`, `2`, `self.n`. Undefined collection: `self.u`, read only by `exists` and `forAll`.
- Depth 1: one operation applied to operands.
  - Integer: `+ - * div`, `mod`, unary `-`, `size` of a String and of a Set, `count`, `if ... then ... else ... endif`.
  - Boolean: `self.u->exists(x | P)` and `self.u->forAll(x | P)` for the four predicates. USE gives an undefined value for each (#252). `< <= > >= = <>` over Integers, `and or xor implies = <>` over Booleans, `not`, `= <>` over Strings, `=` over Sets, `includesAll`, `includes`, `excludes`, `isEmpty`, `notEmpty`, and `exists` and `forAll` with one of four predicates.
  - Set: `select` and `reject` with one of four predicates, `collect(...)->asSet()` with one of four bodies, `union`, `intersection`, `-`.
  - String: `concat`.
  - Sequence: `subSequence` with two indexes, undefined when a position lies outside the sequence, `union`, `sortedBy` with the keys `x`, `-x`, `x.mod(2)` and `x * x`, the last two with ties, `size`, `=`.
  - Tuple: `.first`, `.second`, `=`, `<>`, `product` of two Sets with `size` and with `includes` of a tuple.
  - Bag: `union` with a Bag and with a Set, `count`, `size`, `=`, and `flatten` of a Set of two Bags.
  - Map: `put`, `get` with a present and a missing key, `keys`, `=`.
  - Sets of collections: `flatten` of a Set of two Sets and of a Set of two Sequences, `powerset()->size()`, `powerset()->includes`, `functions()->size()`.
  - The predicates are `x > 0`, `x <= self.n`, `x.mod(2) = 0` and `x * x > 2`. The bodies are `x + 1`, `x * x`, `-x` and `x div 2`. A predicate or body belongs to its operation, so an iterator over an operand has depth 1.
- Depth 2: the same operation with exactly one operand replaced by a depth-1 expression, and the other operands left as operands. Only these depth-1 expressions nest: Integer arithmetic (`+ - * div mod` and unary `-`), `and or xor implies not = <>` over Booleans, `select`, `reject`, `collect->asSet`, `union`, `intersection`, `-` and `concat`, and of the new rows `subSequence`, the Sequence and Bag `union`, `put` and `keys`. Comparisons, `size`, `count`, `if`, the membership tests and the quantifiers are outer operations only. The new operations `product`, `flatten`, `powerset`, `functions`, `count` of a Bag, `get` and `put` take operands at depth 1 only, and `sortedBy` never nests.
- Limits, each at the empty input, the limit and the limit plus one. Six queries run in one state with a value: `Set{3..2}->powerset()->size()` (1), `Set{1..16}->powerset()->size()` (65,536), `Set{3..2}->functions(Set{1, 2})->size()` (1), `Set{1, 2}->functions(Set{3..2})->size()` (0), `Set{1..16}->functions(Set{1, 2})->size()` (65,536) and `Set{1}->functions(Set{1..65536})->size()` (65,536). Three queries stop in USE with a limit message: `Set{1..17}->powerset()->size()`, `Set{1..17}->functions(Set{1, 2})->size()` and `Set{1}->functions(Set{1..65537})->size()`. The plugin passes when `tla -check -tlc` prints `Error: tla: EVALUATION_ERROR` followed by USE's message, word for word.
- Count, by `--count`: 12,096 expressions, 3,209 Integer, 5,152 Boolean, 63 String, 2,107 Set(Integer), 1,160 Sequence, 378 Bag and 27 Map. Each is compared in 7 states. With the 6 limit queries (compared in one state) and the 3 queries past a limit, `ci.sh` runs 12,105 expressions and compares 84,678 values (measured at U14). The 36 deep nests and the 24 invariants bring a run to 12,165 expressions and 85,434 values, measured at 96 s with `--jobs 4` on 4 cores. Integer values lie in -3..3 at the operands and grow only through arithmetic. Zero divisors come from `self.n` in the state `n = 0`.
- A value is compared by its spelling after normalization. Sets are compared as sets of their sorted elements, a Sequence by its elements in order, a Bag by its count of each element, and a Map by its value for each key. TLC prints a function on `1..n` as a tuple and a long value over several lines, so the check reads both forms. `null` and `Undef` are the same value, and TLC's interval `-2..2` is the set of its integers.

- Deep nests, outside the count of `--count`. An Integer chain and a Boolean chain, each with one more operation per level up to depth 6 (`+ * mod div`, unary `-`, `and or xor implies not`), over the leaves `self.z`, `self.n div 0` and the control `2`, 18 expressions of each type.

### The invariants

A second model has one class with `n : Integer` (0 to 3), `z : Integer` (never set), two queries whose parameter `a` has the name of a context variable, and two objects. `check` of USE and the generated invariant operator are compared for each invariant in 21 states: no object, one object with each `n`, and two objects with each pair. USE sets `n` with `!c1.n := <v>`, and TLC reaches the same states through `new` and `inc`. The generated configuration must list each invariant.

The 24 invariants are in pairs, one that holds in every state and one that USE finds violated: no context variable, one, two, three, the same object for two variables, a variable named `self`, a bare attribute, a variable with the name of the attribute, of a query parameter and of an iterator, a long sum, and an undefined operand. The check fails when USE's verdicts do not match the pair, so a pair cannot turn vacuous.

### Cuts

- Depth 3 or more outside the deep nests, and a query with parameters. `ExprClaims` covers parameters and `RECURSIVE` operators, and the judge of the unit compares `div` and `mod` on 451 pairs with b from -5 to 5.
- Sequence operations other than `subSequence`, `union` and `sortedBy` (`first`, `last`, `append`, `any`), a bare `collect`, `let`, `allInstances`, and navigation. The plugin refuses or does not lower a bare `collect`.
- Operations that the plugin refuses with `UNKNOWN_OPERATION`: `asSet` of a Sequence, `asBag` of a Set and `flatten` of a Sequence of Sequences.
- A `sortedBy` inside a `sortedBy`. The generated module binds `k__` twice, and TLC stops at parsing. The plugin reports `TLC_OUTPUT_UNKNOWN ... unknown TLC message 3002`.
- `Real`, a bare `pow` and a `sortedBy` with a String key. The plugin refuses them. The `verify-tla-plugin` journey `expr-refused` drives `BARE_POW`.
- Guards and assignments, and invariants outside the family above. The claims of the unit check the same expression inside a settings step.
- An invariant at quiescent states, and an invariant of a class with a superclass or with objects of two classes.
- Strings with a comma, a quote or a non-ASCII letter.

## The broken variants

`make-broken-jar.sh <USE home> <plugin jar> <broken jar> [div-floor|mod-sign|bag-union|map-get-defined|powerset-unguarded|quant-undefined|inv-vars|inv-vars-undef|name-repeats]` patches the plugin's sources in a scratch folder and replaces the classes in a copy of the jar. The checkout stays unchanged. It prints a message when the line it breaks has moved. Update the script then.

```sh
.claude/skills/verify-tla-plugin-expr/make-broken-jar.sh <USE home> <plugin jar> <broken jar>
python3 -I .claude/skills/verify-tla-plugin-expr/expr_check.py <USE home> <broken jar> <tla2tools.jar> --jobs 4
```

- `div-floor` (the default) defines `UseDiv` as `a \div b`, which rounds toward negative infinity. Measured, the check exits 1 with `FAIL 2751 findings in 9502 expressions`. The first finding is `Expr0 q29 n=-3: USE -1, TLC -2  [(self.n div 2)]`.
- `mod-sign` defines `UseMod` as `a % |b|`, which is never negative. Measured, the check exits 1 with `FAIL 913 findings in 9502 expressions`. The first finding is `Expr0 q38 n=-3: USE -1, TLC 1  [((self.n).mod(2))]`.

- `bag-union` defines `BagUnion` as a set union. It takes the union of the two domains with a count of 1, so an element in both operands counts once. Measured, the check exits 1 with `FAIL 2770 findings in 12097 expressions`. The first finding is `Expr4 q500 n=-3: USE 6, TLC 2  [((Bag{1, 1, 2}->union(Bag{1, 1, 2}))->size())]`.

- `quant-undefined` drops the test that makes a quantifier over an undefined collection undefined, so the generated spec evaluates `\A x \in Undef`. It patches `Emitter.java`. Measured with `--only B`, the check exits 1 with `FAIL 1 findings in 5152 expressions`. TLC stops on the chunk that holds the eight `self.u` expressions with message 2111, and the finding is `TLC did not finish clean`. The plugin reports the same run as `TLC_OUTPUT_UNKNOWN` (#252).
- `inv-vars` (#305) does not read the context variables of an invariant. It patches `StateLowering.java`. Measured with `--only N`, `FAIL 1 findings in 60 expressions`: `InvN: the plugin wrote no spec: Error: tla: INTERNAL_ERROR plugin: the variable a has no declaration in scope`.
- `inv-vars-undef` (#305) is `inv-vars` with a variable with no binding written as `Undef`. It patches `StateLowering.java` and `Emitter.java`. Measured with `--only N`, `FAIL 1 findings in 60 expressions`: the spec reads `C_n[Undef]`, and `InvN: TLC did not finish clean`, `Attempted to apply function ... to argument Undef`.
- `name-repeats` (#299) names every LET binding `1v`. It patches `Emitter.java`. Measured with `--only N`, `FAIL 2 findings in 60 expressions`, on the Integer nests and on the invariants: `TLC did not finish clean`, `Operator 1v already defined or declared`.

The unbroken jar passes every run.

## Read a failure

- `q<i> n=<s>: USE <a>, TLC <b>  [<expression>]`: the generated operator gives another value than USE in state `n = <s>`. Open the operator `C_q<i>` in a kept spec (`--keep DIR`, folder `m<chunk>/out`) and read it against the expression. A set value is printed as its sorted elements, an undefined one as `U`.
- `the plugin wrote no spec: ...`: the plugin refused the model or failed. The message is the shell's `Error:` line. An expression of the grammar that the plugin refuses is a finding: a missing `StdOps` row or a wrong refusal.
- `USE printed <a> values for <b> queries`: USE rejected the model or an expression, or `inc` was refused. Read the shell output in the kept folder. A grammar entry that USE rejects is a bug in this check, not in the plugin.
- `Over<i>: USE says ..., the plugin says ...`: a query past a limit stops USE with the first message, and `tla -check` prints the second. Read the guard (`PowersetGuard`, `FunctionsGuard`) in the kept spec, and the mapping of TLC's message 2111 in `TlcRunner`.
- `TLC did not finish clean`: TLC failed on the generated spec (a parse error, an evaluation error such as a non-enumerable set, or a stack overflow). The tail of its output is in the finding.
- `TLC printed no value`: the operator is missing from a state's row, usually because TLC stopped early.

A reference value can be wrong too. USE's side is the real shell, so a USE bug also shows as a difference. `verify-ocl-translation` and `verify-use` check USE's own evaluator. Run them when USE and a hand-written TLA+ probe agree against the plugin.

## Not covered

- Any expression outside the grammar above, and values outside the model's states.
- The same expression in an invariant, a guard, an assignment or a temporal property. The claims of the unit cover those.
- Whether TLC itself is right, and whether USE's `div` and `mod` are right. The judge `prototypes/use-to-tla/units/plugin-U11/evidence/judges/n1_divmod.py` pins USE's values at `-7 div 2 = -3`, `-7 mod 2 = -1`, `7 div -2 = -3` and `7 mod -2 = 1`.

## Coverage record

| File | Covered part |
|---|---|
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/ExprLowering.java` | the lowering of an OCL expression: the `stdOp` rows, `if`, `let`, `select`, `reject`, `collect->asSet`, ranges, query calls |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java` | the lowering of the queries that an expression calls |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/Refusals.java` | the notes of called queries and the refusals of an expression |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java` | the text of an expression, of a query operator and of its undefined cases |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Prelude.java` | `UXor`, `UseDiv`, `UseMod`, `UsePow`, `UseSubSeq`, `SortByKeys`, `MapGet`, `BagOf`, `BagCount`, `BagSize`, `BagUnion`, `PowersetGuard`, `FunsOver` and `FunctionsGuard` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/tlc/TlcRunner.java` | TLC's message 2111 with an `Assert` line, read as `EvaluationError` |
| `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java` | `Expr` and its cases, `ArithOp`, `BoolKind`, `Query` |

Sync commit: `902730b8`. `613c6113` changed the covered code: the init operation stops with an `Assert` where USE refuses an assignment or a link, a parameter that the body assigns can be undefined, an equality reads the types that the model builds, and the reserved words come from SANY and TLC. The expressions of the grammar have one built type for each declared type, so the check passes with the same expressions, and no broken variant was rerun. Before it, the sync commit was `7a89f5bf`. #308 to #313 (`f3f8c371`, `f8f9c34a`) and `7a89f5bf` changed the covered code. The spec tests an iterator variable for `Undef`, reads a map value where USE reads it, and numbers a name that is taken. The check passes with the same expressions, so no broken variant was rerun. Before it, the sync commit was `bc25c217`. #305 and #299 (merged at `0df0a508`) changed the covered code. An invariant binds each of its context variables, a variable with no binding is a `PluginError`, a body keeps its declared variables, the target of `new` is a frame variable, a parameter of the init operation is refused, and an operand that the spec prints more than once is bound once in a `LET`. The check gained the invariant family and the deep nests, because no part of it judged an invariant. The check passes: 12,165 expressions, 85,434 values. `inv-vars`, `inv-vars-undef`, `name-repeats` and `quant-undefined` fail it, and all nine variants build. Before it, the sync commit was `64c3278a`. Round 2 of U18a (`5d8191be`) changed `StateLowering` and `Emitter`: the parameters of a settings step keep the declaration order, and a Boolean parameter with no setting ranges over `{FALSE, TRUE, Undef}` with a possibly undefined local. No model of this check has a settings step with a Boolean parameter or with two parameters, so the generated text of its models is the same and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-expr`, PASSED in 266.4 s, nine targets in parallel). No broken variant was rerun: the steps and the checked text are unchanged, so the last broken variant still covers them. Before it, the sync commit was `a2db247b`. U18a changed `Emitter` and `StateLowering`. The plugin writes a settings step with a parameter as a step operator, and a Boolean parameter with no `param_<name>` setting ranges over `{TRUE, FALSE}`. The models of this check have no settings step with a parameter, so the TLA+ of every case is the same text and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-expr`, PASSED in 176.3 s). No broken variant was rerun: the steps of the model are unchanged, so the last broken variant still covers them. Before it, the sync commit was `4c26f9cf`. U16 round 5 changed the covered files in two places. `Emitter` puts each step operator of a call record or process set in `GeneratedSpec.sources`, a map that no generated line reads, and `TlcRunner.readGraph` cuts each edge label of TLC's graph at its first parenthesis. The generated TLA+ text and the reading of TLC's messages are the same, so the expressions and the lowering of each did not change, and no property changed. The check passes on this commit (`bazel test --config=ci //plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-expr`, PASSED in 285 s). No broken variant was rerun: the steps and the checked text are unchanged, so the last broken variant still covers them. Before it, the sync commit was `1dadbe8d`. U16 round 3 changed `Emitter`, `Refusals` and `StateLowering`. `Emitter` adds the keys `<action>_next` to the map of action sources, which no generated line reads. `StateLowering` and `Refusals` record the element being lowered as the owner of each refusal, and the lowered model is the same. The generated TLA and the values the check compares did not change, so the model's steps did not change. The Bazel target of this skill passes on this commit in 145 s. Earlier sync: U16 (the slice) changed `Ir`, `Emitter`, `StateLowering`, `CheckPlanner`, `TlcRunner` and `Reporter`. The Bazel target of this skill passes on the new jar in 149 s: the value TLC computes for each expression is still USE's value. The slice adds one `tla: slice` line and a spec comment, and `<base>_next` operators that the expressions do not read. Nothing the skill describes changed. Before it, the sync commit was `91ebaa76`. This commit only drops comments from the covered files, so the check was not rerun on it. The sync commit before it was `57755125`. U15 (`57755125`) gave each outcome of `tla` its own exit status and a verdict file. The `Emitter` records the action names of `Next`, and `TlcRunner` reads TLC's output on another thread and waits with a bound, which no run of the check reaches. The spec text that the check judges did not change, and the check passed on the U15 jar: PASS 12105 expressions, 84678 values equal. Before it, the sync commit was `cef14962`, which changes only comments in the covered files, after `983ba30a`, at which the skill was rerun. U14 writes a quantifier over a collection that can be undefined as `IF set = Undef THEN Undef ELSE ...`, as `AnyOf` already did (#252), and the grammar gains the eight quantifiers over `self.u`. The check passes on the U14 jar with 12,105 expressions and 84,678 values, and the broken variant `quant-undefined` fails it. The other rows of the grammar mean what they meant. To see whether the covered code changed since the sync commit, run this command.

```sh
git diff <sync commit> -- plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/ExprLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/StateLowering.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/read/Refusals.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Prelude.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Ir.java plugins/TlaPlugin/src/main/java/org/tzi/use/tla/tlc/TlcRunner.java
```

When it shows a change, read the change and run the check. Extend the grammar if the change adds a row. Move the sync commit only after the check passes on the new commit, or after every finding is known.
