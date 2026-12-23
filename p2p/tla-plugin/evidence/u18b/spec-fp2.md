# Undefined values and preconditions in the TLA+ plugin

Goal: the plugin is never wrong in silence. After this change, a value counts as defined only where USE's evaluator never gives undefined, and no precondition is ignored. The change covers #308, #309, #310, #311, #312 and #313. All measurements are on `70dd2deb` ("before") and on `70dd2deb` plus `fix-fp2.diff` ("after").

## 1. Behavior today

`hidden/live.sh USE_HOME TLC_JAR SCRATCH` runs one small model per form through USE's `check` and through `tla -check`. It holds each model and its commands. `hidden/live-head.out` is its output before the change and `hidden/live-fix.out` its output after. Before the change, `tla -check` reports `pass` on these models, which USE does not accept:

- `308-iterator`, `308-receiver`, `311-field`, `311-enabled`, `311-enabled-implies`
- `309-init`, `309-query`, `309-query-let`, `309-query-undefined`, `309-query-including`
- Five forms that no issue names: `class-map`, `class-put`, `class-excludes`, `class-forall`, `class-collect`

It reports a violation that USE never reaches on `309-procedure`, `310-reuse`, `312-label`, `class-count` and `class-with`. It ends as `TLC_OUTPUT_UNKNOWN` on `313-clash` and `313-div`.

## 2. Behavior required

### 2.1 One decision over every expression

One function answers two questions for each `Ir.Expr`: can the value be undefined, and can an element of the collection be undefined. It is a `switch` over the sealed type with no `default`, and nested switches over `UnaryOp`, `BinaryOp` and `SetKind` have none either. A new form does not compile until it has a row here. "Yes" is the answer wherever USE can give undefined, or where the row does not prove otherwise.

| Form | Value can be undefined | Element can be undefined | USE's result that shows it |
| --- | --- | --- | --- |
| `IntLit`, `BoolLit`, `StrLit` | no | no | a literal |
| `UndefLit` | yes | yes | `null` |
| `SetLit`, `SeqLit` | no | when an element can | `Set{self.u}->size()` is 1 |
| `Range` | no | when a bound can | `Set{self.u..2}` holds one undefined element |
| `VarRead` | when what it is bound to can | yes | an iterator over `Set{self.b}` is undefined |
| `AttrRead` | yes | yes | an unset attribute; also undefined for an undefined receiver |
| `ConstRef` | when the constant's value is | as the constant's value | the value set by `constants` |
| `Arith` `+ - *` | when an operand can | no | `self.u + 1` is undefined |
| `Arith` `div`, `mod` | yes | no | `1 div 0` is undefined |
| `Compare` `=`, `<>` | no | no | `self.u = 1` is false |
| `Compare` `< <= > >=` | when an operand can | no | `self.u < 1` is undefined |
| `BoolOp` | when an operand can | no | `null and true` is undefined, `null and false` is false |
| `IsUndef` | no | no | true or false |
| `SetOp IN`, `Binary EXCLUDES` | no | no | on an undefined collection, `includes` and `excludes` are both false |
| `Binary COUNT`, `BAG_COUNT` | no | no | on an undefined collection, `count` is 0 |
| `SetOp MINUS` | when an operand can | as the left set | strict |
| `SetOp INCLUDING`, `Binary APPEND` | when the collection can | when an element or the argument can | `Set{1}->including(null)` has an undefined element |
| `Binary UNION`, `INTERSECTION`, `CONCAT`, `BAG_UNION` | when an operand can | when an element of either can | strict |
| `Binary INCLUDES_ALL`, `POW`, `PRODUCT` | when an operand can | no | strict |
| `Binary FUNCTIONS`, `MAP_GET` | yes | yes | `get` of a missing key is undefined |
| `Quant` | when the range can | no | `forAll` and `exists` count an undefined body as false, and are undefined on an undefined range |
| `AnyOf`, `FirstMatch` | yes | yes | no match is undefined |
| `IfThen` | when the condition or a branch can | when an element of a branch can | an undefined condition gives undefined |
| `Let` | yes | yes | not proved |
| `Unary FIRST`, `LAST` | yes | yes | undefined on an empty sequence |
| `Unary CARD`, `LEN`, `SET_EMPTY`, `SET_NOT_EMPTY`, `SEQ_EMPTY`, `SEQ_NOT_EMPTY`, `BAG_SIZE`, `POWERSET` | when the operand can | no | strict |
| `Unary BAG_OF`, `SET_TO_BAG`, `SEQ_TO_SET` | when the operand can | as the operand | same elements |
| `Unary MAP_KEYS`, `FLATTEN_*` | when the operand can | yes | not proved |
| `Filter`, `SortBy` | when the source can | as the source | same elements |
| `SetMap` | when the source can | when the body can | the body's values |
| `SubSeq` | yes | as the source | undefined out of bounds |
| `QueryCall` | yes | yes | undefined on an undefined receiver |
| `AllOf` | no | no | existing objects |
| `RecordLit` | no | no | `Tuple{p = null}` is defined |
| `FieldRead` | yes | yes | `Tuple{p = self.b}.p` is undefined |
| `MapLit` | when a key or a value can | no | `Map{1 \|-> self.u}` is undefined |
| `MapPut` | when the map, the key or the value can | no | `m.put(1, self.u)` is undefined |

The generated text follows the table:

- Every operator that reads the value of an operand guards it when the table says yes. This covers the receiver of an attribute read and of a query call, which had no guard.
- `includes`, `excludes` and `count` give false, false and 0 on an undefined collection, not `Undef`.
- The variable of an iterator, of `any`, of `sortedBy` and of `with` is possibly undefined when an element of its range can be.
- `collect` with a collection as its body is flattened once before `asSet()`, as USE does.

### 2.2 Formulas with `oclIsEnabled()`

A formula has two readings, "is true" and "is false". The second is not the negation of the first, because a part can be undefined. `not f` is true when `f` is false. `a implies b` is true when `a` is false or `b` is true. `and`, `or`, `not` and `implies` push each reading down to their parts. An `Ir.Holds` part compares its value with `TRUE` or `FALSE`. `oclIsEnabled()`, `forAll` and `exists` have two values, so there "is false" is the negation.

### 2.3 Every place that runs an operation

USE evaluates a precondition at the call. False and undefined have the same result: the call is refused.

| Place | Before | After |
| --- | --- | --- |
| Environment step (`step="call"`), with or without parameters | evaluated, not enabled when not true | unchanged |
| Call record (`calls="N"`) | evaluated when a record starts | unchanged |
| Process operation | refused, `UNKNOWN_MODEL_ELEMENT` | unchanged |
| Init operation | ignored | evaluated on the new object; the run stops with `EVALUATION_ERROR` |
| Query called in an invariant, a step, an await, a precondition, a refinement map or another query | ignored | evaluated at each call; the run stops with `EVALUATION_ERROR` |
| Query named by `always`, `eventually`, `leadsTo` | ignored | same operator, same result |
| Procedure called from a process step | ignored | evaluated over the receiver and the arguments; the step is not enabled when it is not true, as USE undoes the step |
| Operation without a label called from a step | refused, `UNKNOWN_STATEMENT` | unchanged |

USE evaluates each `let` value, each argument and each element, and a refused query makes the invariant `N/A`. TLC evaluates only what it needs. So a `let` value, a query argument, the argument of `includes`, `excludes`, `count`, `including` and `append`, and a quantifier body that can stop the run are always evaluated in the generated text. The size limits of `powerset()` and `functions()` stop USE too, so they follow the same rule.

A quantifier evaluates every element here, and USE stops at the first that decides. The plugin can therefore stop on a precondition that USE does not reach. That is an explicit error, never a pass.

### 2.4 Claims

Each claim is a test that runs USE's `check` and `tla -check` on the same model through the real shell. The judge is USE's `check`. Models and commands are in `hidden/live.sh` under the name in the second column. Every line below comes from a run of the tried change. The verdict file gives `exit_status` 0 for `pass`, 4 for `refused`, 11 for `deadlock`, 12 for `invariant_violated` and 14 for `evaluation_error`.

New class `UndefinedValueTest`, target `//plugins/TlaPlugin:it_UndefinedValueTest`:

| Claim | Case | USE | Required console line |
| --- | --- | --- | --- |
| V1 | `308-iterator` | FAILED | `Error: tla: INVARIANT_VIOLATED Lt after 0 steps` |
| V2 | `308-receiver` | FAILED | same |
| V3 | `311-field` | FAILED | same |
| V4 | `311-enabled` | FAILED | same |
| V5 | `311-enabled-implies` | FAILED | same |
| V6 | `class-map` | FAILED | same |
| V7 | `class-put` | FAILED | same |
| V8 | `class-excludes` | FAILED | same |
| V9 | `class-forall` | FAILED | same |
| V10 | `class-collect` | FAILED | same |
| V11 | `class-count` | OK | no `Error:` line, `"outcome":"pass"` |
| V12 | `class-with` | OK | no `Error:` line, `"outcome":"pass"` |
| V13 | `313-div` | OK | no `Error:` line, `"outcome":"pass"` |
| V14 | `313-clash` | OK | no `Error:` line, `"outcome":"pass"` |

New class `PreconditionTest`, target `//plugins/TlaPlugin:it_PreconditionTest`:

| Claim | Case | USE | Required console line |
| --- | --- | --- | --- |
| P1 | `309-init` | refuses the call | `Error: tla: EVALUATION_ERROR C::setup: assertion 'precondition never' failed` |
| P2 | `309-query` | N/A | `Error: tla: EVALUATION_ERROR C::f: precondition never failed` |
| P3 | `309-query-undefined` | N/A | same as P2 |
| P4 | `309-query-let` | N/A | same as P2 |
| P5 | `309-query-true` (works today) | OK | no `Error:` line, `"outcome":"pass"` |
| P6 | `309-procedure` | OK, the process stays at `A` | `Error: tla: DEADLOCK after 0 steps` |
| P7 | `309-query-including` | N/A | same as P2 |
| P8 | `309-procedure-true` (works today) | FAILED | `Error: tla: INVARIANT_VIOLATED Lt after 2 steps` |
| P9 | `310-reuse` | OK | no `Error:` line, `"outcome":"pass"` |
| P10 | `312-label` | undoes the step | `slice removed=P::run(depends P::go),P::go(UNKNOWN_STATEMENT)`, then `Error: tla: ONLY_INITIAL_STATES M: ...` |

The console shows the code of a removed operation, not its message. The message of P10 takes its reason from USE's `MProcessStep.checkProcedureBody`, so every other labelling rule that USE applies to a procedure is refused with its own text. `ProcedureRefusalsTest` reads messages at the port; add there one case that asserts the code on `P::go` and USE's reason in the message.

`DEADLOCK` in P6 is right: USE refuses that step for ever, so the process never ends.

The formal judge is `fuzz2.py`. For each seed it generates a model, and it compares every invariant and the object state with USE before and after one call. It exits 1 on a difference.

The gate line of `ClaimHarnessTest` does not change: `claims live=72 pending=4 failed=0 surviving-mutants=0`.

### 2.5 Broken variants

Each variant is one edit of the changed code. The named claims must fail on it.

| Class | Variant | Fails |
| --- | --- | --- |
| Undefined value | the row of `FieldRead` answers no | V3 |
| Undefined element | an iterator variable is always defined | V1 |
| Lenient operators | `excludes` gives `Undef` on an undefined set | V8 |
| Formula | "is false" of a `Holds` part is the negation of "is true" | V4, V5 |
| Query precondition | the operator has no `Assert` | P2, P3 |
| Forced evaluation | a `let` value is not forced | P4 |
| Init precondition | the asserts are not put before the body | P1 |
| Procedure precondition | the call has no precondition guard | P6 |
| Reused record | the first step does not reset the variables | P9 |
| Label rule | the result of `checkProcedureBody` is ignored | P10 |

## 3. Where the change goes

| Root cause at `70dd2deb` | File and line |
| --- | --- |
| A list of `if`s that ends with `return false`, so a missing form is "defined"; the `div` branch follows the general `Arith` branch | `core/Emitter.java:1092`, `undef` |
| Iterator variables bound with "never undefined" | `core/Emitter.java`, `bound`, `AnyOf`, `Quant`, `With` |
| The query receiver is passed with no guard | `core/Emitter.java:1258` |
| `~` and `=>` on two-valued parts | `core/Emitter.java:1063`, `formula` |
| The preconditions are never read | `read/StateLowering.java:98` (init), `:206` (query), `:478` (procedure) |
| The first step keeps the frame variables of the call before | `core/Emitter.java:271`, `callRecords` |
| `c__` and `_a` give the attribute variable of class `c` | `core/Emitter.java:535` |
| `collect` lowered with no flattening | `read/ExprLowering.java:309` |

`Ir.Query` and `Ir.Procedure` gain `pres`, and keep a constructor without it. `References` reads both, so the slice removes an operation whose precondition reads a removed element. No port signature, refusal code or self-model element changes.

## 4. Smallest change

1. Replace `undef` with the table of section 2.1, and use it for every bound variable.
2. Guard the operands that the table says can be undefined, with the value that USE gives.
3. Give formulas their second reading.
4. Read the three kinds of precondition. The init operation gets them as asserts at the start of its body. A query operator starts with `Assert`. A procedure call gets one more guard.
5. In `TlcRunner`, read the `Assert` message under TLC code 1000 as under 2111. TLC uses 1000 for an `Assert` that fails in the initial state, which gave `TLC_OUTPUT_UNKNOWN`.
6. Reset the declared variables in the first step of a call record.
7. Name a context variable `0c__a`. No USE name starts with a digit.

No issue is left out: each of #310, #312 and #313 costs fewer than ten lines.

## 5. Results on the tried change

- `hidden/live.sh`: exit 0, `PASS live`, 24 cases. On `70dd2deb`: exit 1, `22 of 24 cases differ`. The two that agree are the cases that work today.
- `fuzz2.py`, three batches with new seeds, no silent mismatch, no false alarm and no state difference:

| Seeds | Invariants, depth, statements | Verdicts compared | Not OK in USE | TLC stopped | of these, OK in USE |
| --- | --- | --- | --- | --- | --- |
| 1000 to 1034 | 60, 3, 3 | 3,138 | 2,305 | 29 | 6 |
| 2000 to 2030 | 60, 4, 3 | 2,474 | 1,890 | 33 | 10 |
| 3000 to 3034 | 60, 3, 2 | 3,566 | 2,611 | 20 | 5 |

- On `70dd2deb`, 20 models of the first grammar gave 71 differences in 1,472 verdicts. While the change was tried, the tool found two forms that are now part of it: `collect` with a collection as its body, and a refused query in the argument of `including`.
- `bazel test --config=ci` on `:unit`, `:gate_test` and `:it`: 57 of 59 targets pass. `it_EnabledClaimsTest` reached its time limit under load and passes alone in 19.1 s. `it_UnboundVariableTest` fails, as the next section says.
- The ten broken variants of section 2.5 were built and run. Each fails the live cases of its claims.
- The six target models give the same `tla` output before and after. All six stop earlier today, on constants with no value or on an empty slice, so they do not exercise this change.

### Existing tests whose expected output changes

`UnboundVariableTest`, two lines. `V1` expects `Lt == \A c__a \in C : ` and `V2` expects `\A c__a, c__b \in C : `. The names become `0c__a` and `0c__b`. Every other target passes with no change.

### What passes today and is refused after

- A model whose init operation or query has a precondition that is not true where it is called. USE refuses the call, so the pass was wrong.
- A model with a query whose precondition is false for some element of a quantifier, after the element where USE stops. USE accepts it and the plugin now stops with `EVALUATION_ERROR`. The alternative is a pass that depends on the order in which TLC reads a set.
- A process that calls a procedure whose body breaks a labelling rule of USE. USE never runs the call. The procedure and its process leave the slice with `UNKNOWN_STATEMENT`.
- A process whose procedure call has a precondition that never holds. The run ends with `DEADLOCK`, because the process stays at its label in USE too.


## 6. Found, not fixed

- USE: a query call refused by its precondition stays on USE's call stack. Every later `oclIsEnabled()` in the session is then `N/A`. `fuzz2.py` keeps the two apart.
- `sortedBy` with an undefined key and `flatten()` over a set with an undefined element end as `TLC_OUTPUT_UNKNOWN` where USE gives a value.
- `any` with several matches stops the plugin with its own message where USE picks one. This is the documented behavior.
- The bound names `it__x`, `w__x`, `l__x`, `p__x` and `v__x` can clash with an attribute `_x` of a class `it`, `w`, `l`, `p` or `v`. SANY refuses the module, so no verdict is wrong.
- A removed operation shows only its code in the slice line, not the message.
- A slice entry for an init statement counts the preconditions of the init operation as statements.
