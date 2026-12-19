# Spec of U12: collections and limits

Goal: the TLA+ plugin is never wrong in silence. It gives the right answer, or it refuses with an explicit message. U12 lowers the `StdOps` rows of sequences, tuples, bags, maps, powerset and function sets, with the guards `PowersetGuard`, `FunctionsGuard` and `MapGet`, and the parameters of a settings step. Gate line after U12: `claims live=72 pending=4 failed=0 surviving-mutants=0`.

## 1. Behavior today

`tla out` on the U11 head. Transcripts are in `today/`, and the two new models are in `models/`.

| Model | Today (first `Error: tla:` lines) | Exit (-q) |
| --- | --- | --- |
| `a/s1.use` | `UNKNOWN_OPERATION C::tail: operation subSequence(Sequence(Integer), Integer, Integer)`, `union(Sequence(Integer), Sequence(Integer))`, `sortedBy` | 2 |
| `a/s2.use` | `UNKNOWN_TYPE C::t: type Tuple(lo:Integer,hi:Integer)`, `ExpTupleLiteral`, `product(Set(Integer), Set(Integer))` | 2 |
| `a/s3.use` | `flatten(Set(...))`, `size(Bag(Integer))`, `count(Bag(Integer), Integer)`, `BARE_POW` under `floor` | 2 |
| `a/powerset.use`, `a/powerset-limit.use` | `UNKNOWN_OPERATION C::size3: operation powerset(Set(Integer))` | 2 |
| `a/map.use`, `a/funset.use` | `UNKNOWN_TYPE Sys::pc: type Map(Integer, String)`, `ExpMapLiteral`, `UNKNOWN_MODEL_ELEMENT Sys::step: parameters of Sys::step is not lowered yet`, `keys`, `get`, `functions` | 2 |
| `a/funundef.use`, `a/funbig.use` | `UNKNOWN_OPERATION C::funUndef: operation functions(Set(Integer), Set(String))` | 2 |
| `models/mapparam.use` (step `put(m : Map(Integer, Integer))`) | `Error: tla: MAP_PARAMETER C::put: settings step with Map parameter 'm' has no finite domain` (works today, keep) | 2 |
| `models/mapcomp.use` (`Map{p in Set{1, 2} \| p * 2}`) | USE's parser: `mapcomp.use:line 13:18 no viable alternative at input 'in'`. The plugin never runs | 1 |

## 2. Behavior required

`<jar>` is the pinned `tla2tools.jar`. "Spec" is the generated spec under TLC. A negated copy is the model with `inv X: e` replaced by `inv X: not (e)`. Every mutant run is bounded with `StepRun.bounded`, and a TLC failure or timeout fails the run: it never kills a mutant.

| # | Input, command | Expected | Judge | Broken variant (mutation) |
| --- | --- | --- | --- | --- |
| a-9 | `a/s1.use`, spec | NoError, 2 distinct states. The negated `beyondEnd` gives `InvariantViolated beyondEnd` | USE `check`: 15 invariants, 0 failures. `SeqJudge.tla`: every ASSUME holds | `SubSeqPastEnd`: model edit `subSequence(2, 4)` to `subSequence(2, 3)` (a guard one past the end makes `beyondEnd` defined) |
| a-10 | `a/s2.use`, spec | NoError, 4 distinct states: no object, then `t` = `[lo \|-> 1, hi \|-> 5]`, `lo` 2 and `lo` 3. The negated `productHas` is violated | USE `check`: 17 invariants, 0 failures at lo = 1, 2, 3. `RecordJudge.tla`: 3 distinct states | `ProductSwapped`: `Tuple{first=2, second=3}` to `Tuple{first=3, second=2}` |
| a-11 | `a/s3.use`, spec | NoError, 4 distinct states. The negated `bagUnion` is violated | USE `check`: 27 invariants, 0 failures at n = 0, 1, 2. `FlattenPowBagJudge.tla`: `Inv` holds over 3 states | `BagUnionAsSet`: `Bag{1}->union(Bag{1})` to `Set{1}->union(Set{1})` (count 1) |
| a-12 | `a/powerset.use`, spec | NoError, 2 distinct states, `limit` included (`Set{1..16}->powerset()->size() = 65536`). The negated `sizeEmpty` is violated | USE `check`: 16 invariants, 0 failures. `PowersetJudge.tla`: ASSUMEs hold | `PowersetDropsEmpty`: spec edit `ELSE SUBSET S` to `ELSE {x__ \in SUBSET S : x__ # {}}` |
| a-13 | `a/powerset-limit.use`, `tla -check -tlc <jar> out` | exactly `Error: tla: EVALUATION_ERROR powerset() of a set with 17 elements would have 2^17 elements; the limit is 16 elements.`, exit 2; `out/` keeps the spec and cfg, as after any TLC verdict | USE: `? Set{1..17}->powerset()->size()` prints `Could not evaluate.` and the same text; `check -v` prints `N/A` for `big` | `PowersetUnguarded`: guard test `Cardinality(S) > 16` to `FALSE` (TLC computes 2^17 subsets and gives NoError) |
| a-15 | `a/map.use`, spec | NoError, 12 distinct states. The spec's variables are `Sys`, fixed at `{Sys_1}`, and `Sys_pc`, so `pc` takes 12 values. The negated `literal` is violated | `MapAttr.tla` with `MapAttr.cfg`: 12 distinct states. USE `check`: 5 invariants, 0 failures | `PutDropsOldKeys`: model edit `self.pc->put(k, v)` to `Map{k \|-> v}` (keyOne fails) |
| a-16 | `a/map.use`, spec | as a-15. The negated `missing` is violated | USE: `s.pc->get(3).isUndefined()` is `true`. `GetMissing.tla`: a bare `f[x]` outside `DOMAIN f` stops TLC | `GetMissingDefined`: `MapGet` gives `"a"` on a missing key |
| a-18 | `a/funset.use`, spec | `InvariantViolated firstA` after 1 step. The cfg without `INVARIANT firstA` gives NoError with 4 distinct states | USE `check` after `s.step(1, 'b')`: `firstA` FAILED. `FunSet.tla` with `FunSet.cfg`: 4 initial states, no error | `FunSetMissesOne`: `[S -> T]` minus one map (`member` fails or 3 states) |
| a-19 | `a/funundef.use`, spec | NoError, 2 distinct states. The negated `funUndef` is violated | USE `check`: 1 invariant, 0 failures | `FunUndefKept`: the guard drops its `Undef \in S \/ Undef \in T` test |
| a-20 | `a/funbig.use`, `tla -check -tlc <jar> out` | exactly `Error: tla: EVALUATION_ERROR functions() from a set with 2 elements to a set with 257 elements would have 257^2 elements; the limit is 65536 elements.`, exit 2, `out/` keeps both files | USE: `? Set{1, 2}->functions(Set{1..257})->size()` prints the same text | `FunctionsUnguarded`: the `FunsOver` test becomes `FALSE` (TLC enumerates 66049 maps, NoError) |
| #220 | `models/mapparam.use`, `tla out` | exactly `Error: tla: MAP_PARAMETER C::put: settings step with Map parameter 'm' has no finite domain`, exit 2 (works today, keep) | none | none |
| 2.21 | `models/mapcomp.use`, `tla out` | USE's parser stops at `mapcomp.use:line 13:18 no viable alternative at input 'in'`, and no `tla:` line is printed | USE's parser | none |
| keep | every U1 to U11 model | the same spec text and digest: each new prelude operator is written only when the module calls it | U1 to U11 claims, `DriftTest`, journeys | none |

Limits at the empty input, the limit and the limit plus one (class 4.6), measured on the tried diff with TLC and USE:

| Expression | USE | Generated spec |
| --- | --- | --- |
| `Set{}->powerset()->size()` | 1 | 1 |
| `Set{1..16}->powerset()->size()` | 65536 | 65536 |
| `Set{1..17}->powerset()` | the powerset limit message | `EVALUATION_ERROR` with the same message |
| `Set{1..16}->functions(Set{1, 2})->size()` | 65536 | 65536 |
| `Set{1..17}->functions(Set{1, 2})` | `... from a set with 17 elements to a set with 2 elements would have 2^17 elements; the limit is 65536 elements.` | `EVALUATION_ERROR` with the same message |
| `Set{1}->functions(Set{1..65536})->size()` | 65536 | 65536 |
| `Set{1}->functions(Set{1..65537})` | the limit message with `65537^1` | `EVALUATION_ERROR` with the same message |

The harness checks a-9 to a-20 in process (`CollectionClaims`). `CollectionClaimsTest` also checks the shell lines of a-13, a-20, #220 and 2.21.

## 3. Data shape and where the change goes

Everything stays in the USE adapter (`read`), the core (`core`), the TLC adapter (`tlc`) and `Ir` (`api`). No port signature changes.

- `Ir.TypeTag` gains `MapT(TypeTag key, TypeTag value)` and `TupleT(List<Field<TypeTag>> parts)`. `Ir.Field<T>(String name, T value)` names a tuple part.
- `Ir.CallStep` gains `Map<String, Expr> params`: each parameter's finite domain as a `SetLit`. The domain comes from the step's `param_x` setting, or else from the model's `domain_T` for the parameter's basic type. A parameter with neither is refused with `UNKNOWN_MODEL_ELEMENT ... a parameter of a settings step with no domain`. A Map parameter never reaches this point: `SettingsParser` refuses it with `MAP_PARAMETER` (2.21, #220).
- `Ir.Expr` gains `SubSeq(s, lo, hi)`, `SortBy(v, s, key)`, `RecordLit(parts)`, `FieldRead(t, name)`, `MapLit(keys, values)` and `MapPut(m, k, v)`. `UnaryOp` gains `BAG_OF`, `SET_TO_BAG`, `SEQ_TO_SET`, `BAG_SIZE`, `MAP_KEYS`, `POWERSET`, `FLATTEN_SETS`, `FLATTEN_SEQS` and `FLATTEN_BAGS`. `BinaryOp` gains `BAG_UNION`, `BAG_COUNT`, `PRODUCT`, `FUNCTIONS`, `POW` and `MAP_GET`. These follow U11's choice of operator enums over one record per row.
- `ExprLowering` (root cause of every refusal in section 1: no row). `lower` gains `ExpTupleLiteral`, `ExpTupleSelectOp`, `ExpBagLiteral`, `ExpMapLiteral`, `ExpSortedBy` over a Sequence with an Integer key, and `Bag{}`. `stdOp` gains the rows `subSequence`, `union` (Sequence with Sequence, Bag with Bag or Set), `count` and `size` on a Bag, `flatten`, `floor(pow(Int, Int))` and `round(pow(Int, Int))`, `powerset`, `functions`, `product` (a Sequence operand as its Set of elements), and `get`, `keys` and `put` on a Map. `flatten` of a Set whose elements are not collections is the Set itself.
- `StateLowering.type` maps `MapType` and `TupleType`. `StateLowering.operation` lowers a settings step's parameters, which it refused before.
- `Emitter`: `callStep` writes `\E p__x \in D : ` per parameter, sorted, and binds `x` to `p__x`. With no parameter, its text is unchanged. `exU11` writes the new nodes. `undef` counts `SubSeq`, `MAP_GET` and `FUNCTIONS` as possibly undefined. `strictRight` adds `BAG_UNION`, `PRODUCT`, `FUNCTIONS` and `POW`. `dropUnused` drops each new prelude operator that the module does not call, dependents first, so every earlier spec keeps its text and digest.
- Encodings:
  - A tuple is a record `[lo |-> e, hi |-> e]`, and `t.lo` is `t.lo`. `product` is `{[first |-> p__, second |-> q__] : p__ \in A, q__ \in B}`.
  - A bag is a function from element to count, with only positive counts in its domain, so `=` on bags is TLA+ `=`. `BagOf(seq)` builds it from the Sequence of the literal's elements, a range as `Sequence{lo..hi}`. `BagCount`, `BagSize` and `BagUnion` are prelude operators. A Set operand of `union` becomes `[e__ \in S |-> 1]`. The spec does not extend the `Bags` module, so the `EXTENDS` line and `Naming`'s reserved names stay as they are (shape change 7 is not needed).
  - A map is a function. `Map{k1 |-> v1, ..., kn |-> vn}` is `(kn :> vn) @@ ... @@ (k1 :> v1)`, so a repeated key keeps its last value, as `ExpMapLiteral` evaluates it. `put(k, v)` is `(k :> v) @@ m`. `keys()` is `DOMAIN m`. `get(k)` is `MapGet(m, k)`, which gives `Undef` on a missing key.
  - `sortedBy` is `SortByKeys(s, [k__ \in DOMAIN s |-> key])`. It sorts the pairs `<<key, index>>` lexicographically, a strict total order, so the result is stable whatever `SortSeq` does with ties.
  - `subSequence(lo, hi)` is `UseSubSeq`: `SubSeq` when `1 <= lo <= hi <= Len(s)`, and `Undef` otherwise. That matches `tailOfOne`, `beyondEnd`, `fromZero` and `reversed`.
  - `floor(pow(a, b))` and `round(pow(a, b))` are `UsePow(a, b)`: `1` when `b = 0` (TLC's `0^0` fails), `a ^ b` when `b > 0`, and an `Assert` that names pow when `b < 0`, whose Real result has no Integer value.
- Guards and limits (`Prelude`, inventory 1.21 and 1.22, 2.22):
  - `PowersetGuard(S)` gives `SUBSET S`, or an `Assert` with USE's message when `Cardinality(S) > 16`. The message is built with `ToString`, so it names the actual size, as USE's does.
  - `FunctionsGuard(S, T)` gives `Undef` when `S` or `T` holds `Undef`. Otherwise it gives `[S -> T]`, or an `Assert` with USE's message when `FunsOver(|S|, |T|)` holds. `FunsOver(s, t)` is `s > 0 /\ t > 1 /\ (s > 16 \/ t > <<65536, 256, 40, 16, 9, 6, 4, 4, 3, 3, 2, 2, 2, 2, 2, 2>>[s])`. The tuple is the largest `t` with `t^s <= 65536` for each `s`, so the guard computes no power and never overflows (#223, trap 3.9). The check order is USE's: undefined elements first, then the count.
- `TlcRunner` (core of #223): TLC reports an `Assert` inside an invariant as message 2111 (`Evaluating invariant big failed.`), followed by TLC's Assert line and the string. Before U12 it gave `TLC_OUTPUT_UNKNOWN ... unknown TLC message 2111`. Now 2111 with an Assert line gives `EvaluationError(message)`, which `Reporter` prints as `tla: EVALUATION_ERROR <message>`. A 2111 without an Assert line stays `TLC_OUTPUT_UNKNOWN`. The codes `POWERSET_LIMIT` and `FUNCTIONS_LIMIT` stay unused, because the limit is found by TLC, not by the plugin.
- Component boundaries of `shape.md`: `MapT`, `TupleT`, `Field` and the new `Expr` variants cross from the USE adapter to the core through `LoweredModel`. The guards' text crosses from the core to the TLC adapter through the spec, and comes back as `EvaluationError` through `TlcVerdict`.

## 4. Smallest change and tried diff

`fix-12.diff` (src/main) and `fix-12-tests.diff` (tests, models, generated BUILD, baseline):

- Main: `Ir`, `ExprLowering`, `StateLowering`, `Emitter`, `Prelude` and `TlcRunner`, as section 3 says.
- Tests: `CollectionClaims` (the harness scenarios), `CollectionChanges` and 10 mutation classes, `CollectionClaimsTest`, `AllClaims` case 12, `closed-units.txt` U12, the U12 rows of `coverage.tsv` with their mutations, `ClaimHarnessTest` H12 (`live=72 pending=4`), `CoverageTest` H2, the resource models `mapparam.use` and `mapcomp.use`, the size `medium` of `CollectionClaimsTest` in `build/model.toml` with the regenerated `BUILD.bazel`, and the new `Ir` classes in `build/baseline/entries/TlaPlugin.jar.txt`.

Runs on the tried diff:

- `bazel build //use-assembly:use_home`: exit 0. Every model of section 2 gives the expected output (`tried/`). USE's own verdicts are in `tried/use-check.txt`, and the limits in `tried/limits.txt` and `tried/limits-use.txt`.
- `bazel test //plugins/TlaPlugin/... //use-assembly:release_entries_test`: 48 of 48 pass, with `it_ClaimHarnessTest` at `claims live=72 pending=4 failed=0 surviving-mutants=0` and `gate_test` (`gate.sh`) included. Two `verify-tla-plugin` journeys, `check-stops-before-tlc` and `self-model-refused`, were re-recorded: their `Run::start` line now reads `a parameter of a settings step with no domain: loaded of Run::start is not lowered yet`.
- `CoverageTest` H7 now checks that closing U13 fails while `b-25` has no mutation, because U13's rows are the only pending ones left.
- The live check (`map.use`, `tla -check`) passes on the tried diff and fails on the base. The `verify-tla-plugin-expr` grammar of section 6 is not in the tried diff.

## 5. Decisions

- Bags as functions from element to count, with prelude operators. Rejected: `EXTENDS Bags`, which changes every module's `EXTENDS` line and digest and adds the names of `Bags` to `Naming`'s reserved names (shape change 7).
- Limit messages are USE's own text, so the shell output of both tools names the same limit (#223). Rejected: a plugin refusal code, which the plugin cannot raise because the operand's size is known only in TLC.
- `FunctionsGuard` uses a table of largest bases. Rejected: repeated multiplication with `RECURSIVE`, which `dropUnused` cannot drop line by line, and `^`, which overflows at `2^32`.
- Settings step parameters get their domain from `param_x`, or else from `domain_T`, the same domains as call records. This is needed because the plan's live model, `map.use`, steps `step(k, v)`. The self-model's step with parameters stays in U13a.
- `collect` keeps its U11 lowering under `asSet` only. A bare `collect` is still refused: no U12 claim needs it.
- Map comprehension (2.21): USE's grammar has no such form (`OCLBase.gpart`, `mapLiteral`), so USE's parser refuses it, and nothing reaches the plugin. The claim checks the parser's message. 2.22: the two limits above.

## 6. Formal skill to maintain: `verify-tla-plugin-expr`

Grammar additions: Sequence (`subSequence`, `union`, `sortedBy` with an Integer key) and tuples (`Tuple{a, b}`, `.a`, `=`, `product`) over values in -3..3. Bags (`Bag{...}` with a range part, `count`, `size`, `union` with a Bag and with a Set, `=`, `flatten` of a Set of Bags). Maps (`Map{k |-> v}`, `put`, `get` with a present and a missing key, `keys`, `=`). `powerset` and `functions` on Sets of up to 3 elements, and `flatten` of Sets and Sequences. Each limit runs at the empty input, the limit and the limit plus one: `Set{1..16}` and `Set{1..17}` for `powerset`, and `Set{1..16}->functions(Set{1, 2})` and `Set{1..17}->functions(Set{1, 2})` with `Set{1}->functions(Set{1..65536})` and `Set{1..65537}` for `functions`. Pass: USE's value equals TLC's, or both stop with the same limit message. Models: the skill's own one-class model, with the new expressions as queries, and the handover models `s1`, `s2`, `s3`, `powerset`, `map` and `funset`. Broken variant: `BagUnion` written as set union must fail.

## 7. Found, not fixed

- A quantifier over a possibly undefined collection writes `\A x \in (IF m = Undef THEN Undef ELSE ...)`, which stops TLC with an error, not `Undef` (read in the generated `values` invariant of `map.use`; from U11's `Quant` lowering).
- The refusal of a settings step parameter with no domain reads `... no domain: loaded of Run::start is not lowered yet`, because the code's template appends `is not lowered yet`. A shorter text would read better.
- `RefusalCode.POWERSET_LIMIT` and `FUNCTIONS_LIMIT` are never raised.
- `Ir.java` and `Emitter.java` carry two Javadoc blocks on one element, and `Emitter.guarded` compares two `Ir.Expr` by reference (Error Prone `NotJavadoc` and `ReferenceEquality` warnings, at the base).
