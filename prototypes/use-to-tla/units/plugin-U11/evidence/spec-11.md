# Spec of U11: scalar and set expressions

Goal: the TLA+ plugin is never wrong in silence. U11 lowers the `StdOps` rows of `core.use` and `probe-query.use`, query operations as `RECURSIVE` operators, and `div` and `mod` through `UseDiv` and `UseMod`. Gate line after U11: `claims live=62 pending=14 failed=0 surviving-mutants=0`.

## 1. Behavior today

`tla out` on the worktree head (files in `base/`):

| Model | Today | Exit (-q) |
| --- | --- | --- |
| `a/core.use` | 24 lines: `ExpSelect`, `ExpLet`, `ExpIf`, `ExpObjOp`, `append`, `xor`, `size`, `excludes`, `union`, `includesAll`, `asSet`, `concat`, `div`, unary `-` refused | 2 |
| `b/probe-query.use` | `UNKNOWN_EXPRESSION C::op_use_recursive: expression ExpObjOp`, same for `op_use_query` | 2 |
| `a/barepow.use` | `UNKNOWN_OPERATION C::barePow: operation >(Real, Real)`: does not name pow | 2 |
| `a/sortstring.use` | `UNKNOWN_EXPRESSION C::sortString: expression ExpSortedBy`: does not name the String key | 2 |
| `a/real.use` | `REAL_TYPE C::r: type Real of C::r is not supported.` then `UNKNOWN_OPERATION C::half` (works, keep) | 2 |

## 2. Behavior required

| # | Input, command | Expected | Judge | Broken variant (mutation) |
| --- | --- | --- | --- | --- |
| a-1 to a-8 | `a/core.use`, generated spec under TLC | NoError, 4 distinct states. A copy with the claim's first invariant negated (a-1 `overlapFirst`, a-2 `forAllSome`, a-3 `collectSet`, a-4 `arith`, a-5 `strings`, a-6 `anySeq`, a-7 `undefinedIdiom`, a-8 `recursion`) gives `InvariantViolated` of that invariant | USE `check`: 27 invariants, 0 failures at n = 0, 1, 2 (measured, `hidden/live-tried.txt`) | a-1 `OverlapTakesLast`, a-2 `EmptyExistsTrue`, a-3 `CollectDropsBody`, a-4 `RangeNeverEmpty`, a-5 `ConcatSwapped`, a-6 `AnySeqLast`, a-7 `UndefIsZero`, a-8 `UpdateResetsSeq` (SpecChange each, see claims-a) |
| a-21 | `a/real.use`, `tla out` | `Error: tla: REAL_TYPE C::r: type Real of C::r is not supported.`, no file, exit 2 | none | `DisableRealType` |
| a-22 | `a/barepow.use`, `tla out` | exactly `Error: tla: BARE_POW C::barePow: operation pow(Integer, Integer), whose result is a Real, is not supported.`, no file, exit 2 | none | `DisableBarePow` |
| a-23 | `a/sortstring.use`, `tla out` | exactly `Error: tla: SORT_STRING_KEY C::sortString: sortedBy over Sequence(String) with a String key is not supported.`, no file, exit 2 | none | `DisableSortStringKey` |
| b-1 | `b/probe-query.use`, `tla -check -tlc <jar> out` | `Error: tla: INVARIANT_VIOLATED bounded after 2 steps`, exit 2: SANY parses, no refusal, and `fact(3) = 6` breaks `bounded` as in USE | USE `check` after `op_use_recursive` | `InvariantDropped` (cfg without `INVARIANT bounded`: NoError) |
| b-2 | `b/probe-query.use`, spec with `Row == \A o \in C : PrintT(<<C_n[o], C_fact(o, 3), C_twice(o, 2), C_fact(o, C_n[o])>>)` as only invariant | 6 distinct states; rows `<<0, 6, 4, 1>>`, `<<1, 6, 4, 1>>`, `<<2, 6, 4, 2>>`, `<<4, 6, 4, 24>>`, `<<6, 6, 4, 720>>` | USE's evaluator, breadth-first over the four steps (`judges/b2_query.py`, `judges/b2-plugin.txt`) | `FactBaseZero` (base case 0: rows differ, TLC clean, `judges/b2-mutant.txt`) |
| n-1 | new `a/divmod.use` (query `dm(a, b) = Sequence{a div b, a.mod(b)}`), `Row` printing `<<a, b, C_dm(C_1, a, b)>>` for a in -20..20, b in -5..5 | 451 rows equal USE's; `b = 0` gives `<<Undef, Undef>>`; `-7 div 2 = -3`, `-7 mod 2 = -1`, `7 div -2 = -3`, `7 mod -2 = 1` (measured, `use-semantics.txt`) | USE's evaluator in process (`OCLCompiler` + `Evaluator`), and `judges/n1_divmod.py` through the shell | `DivFloors` (`UseDiv` as `\div`: 220 rows differ, TLC clean, `judges/n1-mutant.txt`) |
| keep | every U1 to U10 model without the new constructs | the same spec text: the prelude drops `UXor`, `UseDiv` and `UseMod` when the module does not call them | U1 to U10 claims, `DriftTest`, journeys | none |

A TLC failure or timeout never kills a mutant: `StepRun.checked` and `EnabledProbe.run` fail with TLC's output.

## 3. Data shape and where the change goes

All in the USE adapter (`read`) and core (`core`), through `Ir` (`api`); no port signature changes.

- `Ir.Expr` gains `IfThen`, `Let`, `Unary(UnaryOp)`, `Binary(BinaryOp)`, `Range`, `Filter(reject, seq)`, `SetMap`, `FirstMatch`, `QueryCall(OpRef, receiver, args)`, `AllOf(ClassRef)`. `ArithOp` gains `DIV`, `MOD`; `BoolKind` gains `XOR`. `Ir.Query` gains `params`.
- `ExprLowering.lower` and `stdOp` (missing rows were the root cause of every base refusal): `ExpIf`, `ExpLet`, `ExpAllInstances`, `ExpSelect`, `ExpReject`, `ExpObjOp` (a query only), `any` over a Sequence, a one-range literal, `asSet(collect(Set))` as `SetMap` (a bare `collect` stays refused: the bag encoding is U12), and the rows `div`, `mod`, unary `-`, `xor`, `size`, `isEmpty`, `notEmpty`, `first`, `last`, `union`, `intersection`, `includesAll`, `excludes`, `count`, `append`, `concat`. `pow` anywhere is `BARE_POW`; `sortedBy` with a String key is `SORT_STRING_KEY`.
- Queries as operators: `ExprLowering` notes each called query in `Refusals.noteQuery`; `StateLowering.queries` lowers them until none is new. `Emitter.queries` writes `RECURSIVE C_q(_, ...)` and `C_q(self, p__x, v__var...) == body` before `Init`. The state variables a body reads are found by writing it with each variable as the marker `v__var`, to a fixed point; a call passes `cur(st, var)`, so a call inside an action reads the values the action has computed so far. Temporal-property queries use the same operator, compared `= TRUE`.
- `Prelude`: `UXor`, `UseDiv`, `UseMod` (shape.md, "Integer division"). The undefined rule (`Emitter.undef`, `guarded`) covers every new node; `div`, `mod`, `first`, `last`, `any` and query calls count as possibly undefined.

## 4. Smallest change and tried diff

`fix-11.diff` (src/main, 769 lines) and `fix-11-tests.diff` (789 lines): `ExprClaims` and 15 mutation classes, `AllClaims` case 11, `closed-units.txt` U11, the U11 rows of `coverage.tsv` with their mutations and elements, `ClaimHarnessTest` H12, `CoverageTest` H2 and H11, `StepsRefusalTest` R30 (`iterate`) and R31 (`abs`), `SelfModelUseTest` (class `Refusal` no longer refused), `a/divmod.use`, the baseline entries, and four re-recorded `verify-tla-plugin` journeys.

Runs on the tried diff: `it_ClaimHarnessTest` passed (`claims live=62 pending=14 failed=0 surviving-mutants=0`). `bazel test //plugins/TlaPlugin/... //use-assembly:release_entries_test`: 44 of 45 passed; `it_TlaPluginSkillsIT` failed on journeys `check-stops-before-tlc`, `choice-lowered`, `property-violated` and `self-model-refused`, whose expected files and transcripts changed with this unit (new digests, query operator signatures, fewer self-model refusals). Their expectations were re-recorded from `drive.sh` and must be reviewed and the suite rerun. `gate.sh` was not run separately.

## 5. Decisions

- Self-model spec (plan Change line): not in this slice. The plugin refuses `tla-plugin.use` with explicit lines: `Set(String)` attributes (`UNKNOWN_TYPE`), a step with parameters (`Run::start`), and navigation (`ExpNavigation`). Each is a construct outside the `StdOps` rows, so TLC on the self-model and its conformance cases need their own unit. Rejected: lowering all three here, which roughly doubles U11.
- Queries take their state as parameters. Rejected: reading unprimed state (wrong after an assignment in the same action) and a new refusal code (needs a self-model change).
- `collect` lowers only under `asSet`. Rejected: a bag encoding now (U12 decides it, #239 item 14).
- Prelude operators appear only when called, so earlier specs keep their text and digests.

## 6. Formal skill to create: `verify-tla-plugin-expr`

Grammar: expressions of depth at most 2 over `Integer` (`+ - * div mod`, unary `-`, comparisons), `Boolean` (`and or xor implies not`, `if`), `String` (`concat`, `size`, `=`) and `Set(Integer)` (literals, ranges, `union intersection - includes excludes includesAll size isEmpty select reject collect->asSet exists forAll`), constants in -3..3. Model: one class with `n : Integer` in -3..3 stepped by `inc` and `dec`; each expression is an invariant `e = e` replaced by a query `q() = e` printed per state. Pass: USE's value equals TLC's in every state. Broken variant: `UseDiv` as `\div`.

## 7. Found, not fixed

- USE gives `Set{null}` for `Set{1..oclUndefined(Integer)}` (measured); the spec copies it as `{Undef}`.
- `Ir.java` and `Emitter.java` carry two Javadoc blocks on one element (Error Prone `NotJavadoc` warning, at the base).
