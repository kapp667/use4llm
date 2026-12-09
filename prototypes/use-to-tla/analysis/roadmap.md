# Roadmap: from today's USE to a USE that contains the TLA+ modeling subset

Goal: a TLA+ spec at the full modeling power of TLA+ and PlusCal compiles from a USE model and is never written by hand. This file is a plan. It changes no code.

## What changes

`tla-inventory/tla-inventory.tsv` has 91 constructs. 10 are out of scope, so 81 count. Each row has a `judge` (`use`, `tlc` or `both`) and a `use_evaluates` cell, so `coverage.py` prints three numbers instead of one score:

- TLA+ side: the construct is written in the model and `tla_today` is `generated`. An annotation counts as fully written when TLC alone judges the row.
- USE checker side: for `judge` `use` or `both`, USE's own checker evaluates the construct (`use_evaluates` is `yes`).
- Complete: every side the row needs holds.

Today 49 of 81 rows are complete. 49 hold the TLA+ side. 53 of the 67 rows that USE must evaluate are evaluated. 32 rows miss the TLA+ side and 14 miss the USE side.

The 32 rows missing the TLA+ side are exactly the 32 rows the units below close, so the plan reaches 81 of 81. The old ceiling of 75.0 came from scoring an annotation 0.5. It does not apply, because TLC alone judges `SYMMETRY`, `[]`, `<>`, `~>`, `WF and SF`, `PROPERTY`, `CONSTRAINT` and `fair process`, and an annotation is all USE has to carry for them.

Each unit below says which side it closes. A TLA+ side unit changes the translator or the probe, and a USE side unit changes the fork's grammar or evaluator.

Two kinds of unit:

- Translator units `S1` to `S6` change only `translator/`, because the USE side exists. They are prototype code. One agent builds each, and the lead reruns its script.
- USE units `U1` to `U9` change the fork's grammar `*.gpart` or evaluator, and usually the translator. They follow `use-mode`: spec writer on Opus, test writer on Sonnet with hidden checks, implementer on Haiku, then `verify-use` and a formal check with a broken variant. Each waits for the owner's review before merge.

## Landing order and dependency graph

| Unit | Mechanism | Depends on | Touches | Complete after |
|---|---|---|---|---|
| S1 | sequence operators | none | translator | 52 |
| S2 | tuples and records | none | translator | 55 |
| S3 | `UNION`, `^`, bags | none | translator | 58 |
| S4 | macro as inlined call | none | translator | 59 |
| S5 | cfg and action annotations | none | translator | 63 |
| S6 | real-time bound probe | none | probe only | 64 |
| U1 | `SUBSET` | none | evaluator, translator | 65 |
| U2 | `constants` and `assume` | none | `USEBase.gpart`, evaluator, translator | 67 |
| U3 | `assert`, `goto` | none | `SoilBase.gpart`, evaluator, translator | 70 |
| U4 | `either`, `with`, deterministic `any` | U3 | `SoilBase.gpart`, evaluator, translator | 73 |
| U5 | `Map` type and literal | none | `OCLBase.gpart`, metamodel, evaluator, translator | 75 |
| U6 | function set `Map(S, T)` quantifier | U5 | `OCLBase.gpart`, evaluator, translator | 76 |
| U7 | `enabled` | none | `OCLBase.gpart`, evaluator, translator | 77 |
| U8 | `await` | none (was U4, same grammar file only) | `SoilBase.gpart`, evaluator, translator | 78 |
| U9 | `process`, `procedure`, refinement map | U8 | `USEBase.gpart`, metamodel, evaluator, translator | 81 |

Independent units branch from trunk. `S1` to `S5` edit `Translator.java` or `Ops.java`, so they are independent in design and land one at a time. `U3`, `U4` and `U8` edit `SoilBase.gpart` and land in that order. `U5`, `U6` and `U7` edit `OCLBase.gpart` and land one at a time. `S6`, `U1` and `U2` share no file with another unit.

Order adopted by the owner on 2026-12-07, after U3b. It replaces the order rule below for the units left, risk first: (1) fix kapp667/use4llm-plugins#193, a translator bug that ends a spec in silence; (2) a minimal `await` slice with a PlusCal judge, to settle whether USE's evaluator can stop a body and resume it, the one open question of the widened hypothesis; (3) `U8` in full; (4) `U9`; (5) `U4`; (6) `U7`; (7) `U5`, then `U6`. `U8` no longer waits for `U4`: they share `SoilBase.gpart`, not semantics, and units land one at a time anyway.

Order rule: translator units first, because the USE side exists and each costs $1.1 to $3.6. Then USE units by modeling value per cost, with the evaluator-only changes first. `U5` comes before `U6` and the other function rows because function values head the inventory's value ranking. `U9` is last because it needs the stop-and-resume evaluator of `U8`.

Cost rule. A translator unit costs $1.1 to $3.6 [measured: D4a 1.6, D4b 3.6, E1 about 3, E2 3.3, E3 3.3, F2 1.2, G2 3.4]. D1, the `label` statement, was a USE change with three roles and cost several times one translator unit. Each USE range below is 4 to 8 times a translator unit [inferred].

Every unit uses the transformed USE as reference. A hand-written TLA+ or PlusCal probe is the independent judge. Every probe named below is in `tla-inventory/probes/` and must flip in `probe.sh`. Every unit also has a broken variant: a mutant of the new rule that the check must reject.

## Translator units

### S1 Sequence operators
- [x] Depends on: none. Cost $1.5 to $3.
- [x] Files: `translator/Translator.java` only.
- [x] Change: emit `Tail`, `\o`, `SubSeq` and `SortSeq` for `s->subSequence(2, s->size())`, `s->union(t)` on a Sequence and `s->sortedBy(x | x)`.
- [x] Result: the three rows print no refusal. SANY and TLC parse the spec.
- [x] Verify: probes `expr:op_tail_subSequence`, `expr:op_sortedBy` flip to generated. Judge: a hand-written spec that evaluates `SubSeq`, `\o` and `SortSeq` on the same sequences. TLC value equals the USE value in an invariant. Broken variant: an off-by-one `SubSeq` bound fails the judge.
- [x] Rows: `Len, Append, Head, Tail, \o`, `SubSeq and SelectSeq`, `SortSeq`. Closes the TLA+ side of 3 rows, USE already evaluates them. Complete 49 to 52.
- [x] Evidence. `phase-s/run-s1.sh` exits 0. USE holds the 15 invariants of `phase-s/s1/s1.use`. The generated spec has no refusal, and SANY and TLC accept it. `phase-s/s1/Judge.tla` holds 15 assumptions and fails on a wrong value. The mutant `-Dtla.mutant=subseq` violates `Inv_C_middle`. `probe.sh` exits 0 with 91 rows agreeing, and complete goes from 49 to 52 of 81. `run-e3.sh` and `run-g1.sh` exit 0 with 56 byte-identical files and none different. Tail covers `subSequence(2, s->size())`. sortedBy covers a Sequence with Integer keys. String keys and other ranges refuse with a message.

### S2 Tuples and records
- [x] Depends on: none. Cost $2 to $4.
- [x] Files: `translator/Translator.java` only. `Translator.java:128` refuses the Tuple type today.
- [x] Change: map `Tuple(a : Integer, b : String)` to a TLA+ record, a tuple literal to `[a |-> 1, b |-> "x"]`, `.a` to `r.a`, `Set(Tuple(...))` to `[a : S, b : T]`, and `product` to `\X`.
- [x] Result: a tuple-valued attribute translates.
- [x] Verify: probes `expr:op_tuple_field`, `expr:op_tuple_set`, `expr:op_product` flip. Judge: a hand-written spec with a record-valued variable. TLC values equal USE values in every reachable state. Broken variant: swapped field names fail the judge.
- [x] Rows: `records`, `record set`, `Cartesian product`. Closes the TLA+ side of 3 rows, USE already evaluates them. Complete 52 to 55.
- [x] Evidence. `phase-s/run-s2.sh` exits 0. USE holds the 17 invariants of `phase-s/s2/s2.use` in each of the 3 reachable states of a tuple-valued attribute stepped by `inc`. The generated spec has no refusal, and SANY and TLC accept it. TLC finds 4 distinct states, one more than `phase-s/s2/Judge.tla`, which has no creation step. The judge holds 7 assumptions and the invariant. A wrong record value and a wrong product size each fail the judge. The mutant is a patched copy of the source in the out dir that reverses the field names of a tuple literal. It violates `Inv_C_fieldHi`. `probe.sh` exits 0 with 91 rows agreeing, `coverage.py` and `probe_check.py` exit 0, and complete goes from 52 to 55 of 81. `run-e3.sh` and `run-g1.sh` exit 0, with 56 byte-identical files and none different. `product` writes the record set `[first : A, second : B]` and not `\X`, because USE's `Set(Tuple(first, second))` holds records and `\X` holds sequences. The judge relates the two. A tuple type with an unsupported part still refuses.

### S3 UNION, power and bags
- [x] Depends on: none. Cost $2 to $4.
- [x] Files: `translator/Translator.java` only. `^` may need a USE typing change, see Scope.
- [x] Change: emit `UNION` for `flatten`, `a^b` on Integer operands, a `Bag` literal, bag `union`, and `SubBag` and `(-)` where USE has an operation.
- [x] Result: `flatten` over a set of sets and `2^3` translate.
- [x] Verify: probes `expr:op_flatten`, `expr:op_arith_pow`, `expr:op_bag_union` flip. Judge: a hand-written spec that uses `UNION`, `^` and `Bags`. Broken variant: `UNION` replaced by `\union` fails.
- [x] Rows: `UNION (flatten)`, `natural arithmetic`, `Bags`. Closes the TLA+ side of 3 rows, USE already evaluates them. Complete 55 to 58.
- [x] Evidence. `phase-s/run-s3.sh` exits 0. USE holds the 27 invariants of `phase-s/s3/s3.use` in each of the 3 reachable states. The generated spec has no refusal, and SANY and TLC accept it. TLC finds 4 distinct states, one more than `phase-s/s3/Judge.tla`, which has no creation step. The judge uses `UNION`, `^` and the Bags module. A wrong power and a wrong bag count each fail it. Two mutants, built from patched copies of the source in the out dir, fail the generated spec. `flatten` as a plain union violates `Inv_C_flatEmpty`. The power as a product violates `Inv_C_powFloor`. `probe.sh` exits 0 with 91 rows agreeing, `coverage.py` and `probe_check.py` exit 0, and complete goes from 56 to 59 of 81. S6 had already moved it from 55 to 56.
- [x] Scope as built. `flatten` on a Set of Sets, Sequences or Bags is `UNION`, and it skips an undefined element. A Bag literal, ranges included, is a `BagPlus` sum of one-element bags. Bag `union` already translated. USE has no `^` operator, and `pow` is typed Real, so a bare `pow` stays refused. `floor` and `round` of the `pow` of two Integers translate as the Integer power, with no change to USE. `0^0` is 1 as in USE, because TLC rejects it. A negative exponent stops TLC with an `Assert`, so it is not silent. USE has no `SubBag` or `(-)` operation, so the translator emits none. `flatten` on a Bag or a Sequence of collections still refuses.

### S4 Macro as an inlined call
- [x] Depends on: none. Cost $1.1 to $2.
- [x] Files: `translator/Ops.java` only. `Ops.java:1059` refuses the call statement today.
- [x] Change: inline an unlabelled callee at the call site, for `self.helper(1);` where `helper` has no `label`.
- [x] Result: the call translates as the callee's assignments inside the caller's step.
- [x] Verify: probe `soil:op_call_unlabelled` flips. Judge: a PlusCal probe with a `macro` and the same call. TLC state counts are equal. Broken variant: an inlined argument order swap fails.
- [x] Row: `PlusCal macro`. Closes the TLA+ side, USE already evaluates it. Complete 52 to 53 on this branch (58 to 59 once S2 and S3 have landed).
- [x] Evidence. `phase-s/run-s4.sh` exits 0. USE holds the invariant of `phase-s/s4/s4.use` after the call, with n = 1, m = 2, k = 3. The generated spec has no refusal, and SANY and TLC accept it. It reaches 3 states through a view on the objects and (n, m, k), and `phase-s/s4/Judge.tla` (a PlusCal algorithm with a `macro`, translated by `pcal.trans`) reaches the same 3. The judge fails on a wrong value (`k := 4`). The mutant (a patched copy of `Ops.java` that passes the arguments in reverse order) violates `Inv_C_afterRun`. The translator refuses a callee with a label, a result, a postcondition, an override or a recursion, with a message; the new probe `soil:op_call_recursive` keeps the row `PlusCal procedure/call/return` refused. `probe.sh` exits 0 with 91 rows agreeing, `coverage.py` and `probe_check.py` exit 0, and complete goes from 52 to 53 of 81. `run-e3.sh` exits 0 with 56 byte-identical files and `run-g1.sh` exits 0.

### S5 Configuration and action annotations
- [x] Depends on: none. Cost $1.5 to $3. Done: base f4b2532.
- [x] Files: `translator/Settings.java`, `translator/Ops.java`. Done: `Settings.java` and `Ops.java` under `translator/plugin/src/org/tzi/use/plugin/tla/`, `phase-s/run-s5.sh`, `phase-s/s5/`, probes `cfg.use` and `angle.use`.
- [x] Change: accept `@tla(actionConstraint=...)`, `@tla(checkDeadlock="true")`, `@tla(view=...)` and `@tla(angle="true")`. Write `ACTION_CONSTRAINT`, `CHECK_DEADLOCK`, `VIEW` and `<<A>>_v`. Done: `actionConstraint` and `view` take raw TLA+ with `\"` and `\\` unescaped. `checkDeadlock` and `angle` take "true". The angle form is `[]<><<(steps)>>_st`, over the state record, because `last` changes at every step. A view or constraint next to a liveness property is refused, and so is angle with symmetry or a bound, or on a labelled operation. Since review 1 (#195), a view next to an invariant, a multiplicity or a postcondition check is refused too, with a message that names the checks: TLC does not check an invariant on a state whose view it has already seen.
- [x] Result: `tlaops` stops answering "unknown key" for the four keys. Done: no "unknown key" for the four keys. With the keys off the output is byte-identical: `run-e3.sh` compares 56 files with 0 different, and `run-g1.sh` exits 0.
- [x] Verify: probes `noform:ann_action_constraint`, `ann_check_deadlock`, `ann_view`, `angle_action` flip. Judge: a hand-written spec per key. TLC state counts and verdicts are equal. A model with a dead end gives the deadlock report. Broken variant: `CHECK_DEADLOCK` fixed at `FALSE` misses the dead end. Done: probes `cfg:action_constraint`, `cfg:check_deadlock`, `cfg:view` and `angle:tick` replace the four noform probes. `run-s5.sh` exits 0. View gives 3 states (judge 3). The constraint gives 6 (judge 6). The dead end shows only with the key. Tick is violated, flip holds, noop is violated. The mutants `CHECK_DEADLOCK` fixed at FALSE and subscript `_vars` in place of `_st` are caught. Since review 1 (#197), step 3 also compares the states on (n, k) of the generated spec and the judge under a view on n and k, 9 states each, and a judge whose tick adds 7 fails it while its count under the view on n stays 3. Step 6b runs the repro of #195: a view on n next to `inv kSmall: self.k < 2` is refused with a message, and TLC reports "Invariant Inv_C_kSmall is violated".
- [x] Rows: `ACTION_CONSTRAINT`, `CHECK_DEADLOCK`, `VIEW`, `<<A>>_v`. TLC judges all four, so an annotation closes the TLA+ side and no USE side is needed. Complete 59 to 63. Done: `probe.sh` exits 0, `probe_check.py` agrees on 91 rows, `coverage.py` exits 0. Complete is 61 on this branch, because S6 is not merged. S5 adds 4 to 57.

### S6 Real-time bound probe
- [x] Depends on: none. Cost $1 to $1.5.
- [x] Files: a new probe under `tla-inventory/probes/` and the TSV row. No translator change. Done: `probes/clock.use`, `phase-s/run-s6.sh`, `phase-s/s6/Judge.tla`.
- [x] Change: an attribute `now : Integer`, an operation `tick` and the invariant `now <= 3`, which stand for `RTnow` and `RTBound`.
- [x] Result: the row's `tla_today` becomes `generated`. Probe `clock:tick` translates 1 operation with 0 refusals, SANY and TLC accept the spec.
- [x] Verify: the TLC verdict on the probe equals the USE verdict. Broken variant: a bound of 2 gives a violation in both. `run-s6.sh` exits 0. Bound 3 holds in USE, in the generated spec and in the judge. Bound 2 fails in all three.
- [x] Row: `real-time bounds`. TLC judges it, so only the TLA+ side. Complete 63 to 64.

## USE units (review-gated)

Each USE unit has four boxes besides its own:

- [ ] Spec, failing tests and hidden checks committed, and shown failing on trunk for the intended reason.
- [ ] `verify-use` transcript: the real shell loads the model and runs a command file, with the pass predicate named per unit.
- [ ] Formal check: TLC on the generated spec against the hand-written judge, plus the broken variant that must fail.
- [ ] Owner review before merge.

### U1 SUBSET
- [x] Depends on: none. Cost $4 to $8 [inferred].
- [x] Files: one standard operation in `StandardOperationsSet.java` (fork merge a8b1021), one translator case in `Translator.java`.
- [x] Change: `s->powerset()` evaluates and translates to `SUBSET s`.
- [x] Result: `Set{1,2}->powerset()` prints `Set{Set{},Set{1},Set{2},Set{1,2}}` in the shell. Evidence: `run-u1.sh` step 1.
- [x] Verify: probe `noform:powerset` is replaced by `probes/powerset.use` (`powerset:count`) and flips to generated. Judge: `phase-s/u1/Judge.tla` holds 16 assumptions, among them `\E s \in SUBSET S` and `Cardinality(SUBSET S) = 2^Cardinality(S)`, and fails on a wrong value. Broken variant `SUBSET s \ {{}}`, patched in a copy of the source in the out dir, violates `Inv_C_hasEmpty`.
- [x] Row: `SUBSET`. Closes both sides. Complete goes from 66 to 67 of 81 (`tla-inventory/coverage.py`).
- [x] Evidence. `phase-s/run-u1.sh` exits 0, and `ci/tla-ci.sh` runs it as step `u1`. USE holds the 16 invariants of `phase-s/u1/u1.use`. The generated spec has no refusal, and SANY and TLC accept it. The limit: USE refuses a receiver of more than 16 elements. The translator writes `IF Cardinality(s) > 16 THEN Assert(FALSE, msg) ELSE SUBSET s`, so TLC stops with an Assert and gives no verdict on a receiver USE refuses (`phase-s/u1/limit.use`, 17 elements). A receiver of exactly 16 elements gives 65536 in USE and TLC.

### U2 Constants and assume
- [x] Depends on: none. Cost $8 to $15 [inferred].
- [x] Files: `USEBase.gpart`, metamodel, evaluator, translator.
- [x] Change: `constants N : Integer assume N > 0` after `model M`, with the values given at load time.
- [x] Result: the spec has `CONSTANT N` and `ASSUME N > 0`, and the cfg sets `N`.
- [x] Verify: probes `noform:constants`, `noform:assume`, `query:new C` flip. The `verify-use` predicate is that loading with `N = 0` is refused with the assume text. Judge: a model constant in an invariant, where TLC with N=2 and N=3 agrees with USE run with the same N. A false assumption stops SANY and TLC. Broken variant: dropping `ASSUME` accepts `N = 0` and fails.
- [x] Rows: `CONSTANT declaration` and `ASSUME on constants`. Closes both sides. Complete 65 to 67.
- [x] U2 evidence: `phase-s/run-u2.sh` exits 0 on the USE fork at commit ff6687d. `tlaops` writes `CONSTANTS N, K` and one `ASSUME Name == expr = TRUE` per assume. The cfg gets `CONSTANT N = 3` and `CONSTANT K = {1, 2}`. The values come from the `constants` command of the same shell session. `tlaops` reads them from the loaded system, so USE and TLC read the same values and the spec stays generated. With no values `tlaops` refuses with a message and writes nothing. Judge `phase-s/u2/Judge.tla` is hand-written TLA+ with CONSTANT and ASSUME. With N=3 every assume holds. USE `check` is OK after each tick, and TLC finds no error in the generated spec and in the judge. With N=4 USE fails the invariant at n=3, TLC violates it at n=3 in both specs, and the spec text is the same for both values. N=0, and K=Set{1,5} with N=2, break `Positive` and `InRange`. USE refuses `constants` naming the assume. TLC reports the assumption false at its ASSUME line before it explores a state, in the generated spec and in the judge. A mutant that drops the ASSUME, patched in a copy of the source, makes TLC miss the false assumption, so it fails the judge. Probes `constants:N` and `constants:Positive` replace `noform:constants` and `noform:assume`. `probe.sh` runs `probes/<p>.pre` before `tlaops`. Complete 67 to 69.

### U3 Assert and goto
- [x] Depends on: none. Cost $8 to $15 [inferred].
- [x] Files: `SoilBase.gpart`, evaluator, translator.
- [x] Change: `assert self.count >= 0;` and `goto Retry;` after `label Retry:`.
- [x] Result: a false assert stops the USE run and TLC reports `Assert`. A goto loop runs.
- [x] Verify: probes `noform:assert`, `noform:goto` flip. The `verify-use` predicate is that the run stops at the assert with its message. Judge: a PlusCal probe with `assert` and `goto`. TLC reports the trace USE stops on, and the goto-loop states are equal. Broken variant: an assert that never fails misses the trace.
- [x] Rows: `TLC Print and Assert`, `PlusCal assert`, `PlusCal goto`. Closes both sides. Complete 67 to 70.
- [x] U3a, the translator half of `assert`. Evidence: `phase-s/run-u3a.sh` exits 0. The USE fork (commit 1933996) has the statement. `Ops.stmt` wrote nothing for it before: it refused with `statement MAssertStatement`. It now writes `IF cond = TRUE THEN c ELSE IF Assert(FALSE, msg) THEN Fail ELSE Fail`, so TLC stops where USE stops the run, and an undefined condition stops it too. A labelled operation reaches the same code through `Split`. The probe `probes/assert.use` replaces `noform:assert` and flips both rows to generated, with `use_evaluates` yes. Judge `phase-s/u3a/Judge.tla` is a PlusCal `assert`. With limit 4 USE, the generated spec and the judge find no error. With limit 3 USE stops on the third tick with n = 2, and TLC stops on the same call, in 4 states for the generated spec and 3 for the judge. A mutant that drops the assert, patched in a copy of the source, makes TLC find no error. `goto` stays open, so the boxes above stay unticked.
- [x] U3b, `goto`. Evidence: the fork's `TLA+` has the SOIL statement `goto L` (merge d1a667a: tests dfd0853, code d88ff90, verification skills d65160a with the new `verify-goto` check over 7352 cases and two broken variants). In the translator, `Split` reads `goto L` as a node and writes it as a jump of the segment's `pc` to `L`; a goto into a `for` or a nested declare block, to an unknown label, or to the label that starts the body is refused with a message. `phase-s/run-u3b.sh` exits 0: the probe `probes/goto.use` replaces `noform:goto`; with bound 4, USE, the generated spec and the PlusCal judge `phase-s/u3b/Judge.tla` reach n in {0, 1, 2, 3} and TLC finds no error; with bound 3 both specs violate the invariant on traces that project to the same n sequence 0 1 2 3; a translator that writes the goto as a no-op reaches {0, 1, 9} and fails the comparison. `ci/tla-ci.sh` prints ALL TLA CHECKS PASS. Complete: 70 of 81.

### U4 Either, with and deterministic any
- [x] Depends on: U3, which edits the same grammar file. Cost $12 to $22 [inferred].
- [x] Files: `SoilBase.gpart`, evaluator, metamodel, translator with a relational `Ops.stmt` (`gaps.md` notion 6).
- [x] Change: `either self.x := 1 or self.x := 2 end`, `with v in self.free do self.held := v end`, and `any` on an unordered collection takes a fixed element. The translator writes `\/`, `\E` and `CHOOSE`.
- [x] Result: each branch gives its own successor state, and `CHOOSE` over a set translates.
- [x] Verify: probes `noform:either_or`, `noform:with_in`, `expr:op_choose_any_set` flip. The `verify-use` predicate is that each branch run gives one state of the successor set. Judge: PlusCal `either` and `with`, with equal TLC successor states. For `CHOOSE`, a property true for every element, since TLC picks its own. Broken variant: a missing branch fails the successor-set check.
- [x] Rows: `either/or`, `with`, `CHOOSE x \in S`. Closes both sides for the first two and only the TLA+ side for `CHOOSE x \in S`, which USE evaluates today. Complete 70 to 73.
- [x] U4a, rows `either/or` and `with`, both sides. USE writes `either S1 | S2 end` and `with v in S do T end` in a process step, and `step p n m` names each choice. The translator writes the step's body as the set of its results. `either` is the union of its branches, and `with` is the union of its body over `v \in S`. The step is `\E r \in Run` with `r # Fail`. The probes `noform:either_or` and `noform:with_in` are replaced by `choice:run_A`. `run-u4a.sh` shows that USE over every choice, the generated spec and the PlusCal judge `u4a/Choice.tla` reach the same 7 states with `Free = {1, 2}` and the same 3 with `Free = {1}`. A dropped branch gives 6 states and a `with` reduced to its first element gives 5. Both fail the comparison. Complete 74 to 76 of 81.
- [x] U4b, row `CHOOSE x \in S`, TLA+ side only, with no change to USE. The translator writes `S->any(x | p)` on a Set or a Bag as a `CHOOSE` over the matches when exactly one element matches, and as `Undef` when none does. USE's `any` takes the first match in hash-set order, and TLC's `CHOOSE` may pick another, so with several matches TLC stops with an explicit error instead of a verdict. On `u4b/pickdep.use`, USE accepts an invariant that depends on the pick, and TLC stops with that error. `run-u4b.sh` shows that USE over every schedule, the generated spec and the judge `u4b/Pick.tla` reach the same 8 states of `u4b/pick.use`, whose `any` has one match or none, that the 7 invariants hold in every state for USE's `check` and for TLC, and that an empty match gives `Undef` on both sides. The picks coincide on the toy and differ on `Set{17, 33, 100}` and `Set{1000, -7, 64, 5}` (USE 33 and 64, TLC 17 and 5). The probe `expr:op_choose_any_set` translates. A translator without the empty-match guard makes TLC stop on the empty match. A translator without the `Cardinality` guard reports the `pickdep` invariant violated, a silent wrong verdict. Complete 76 to 77 of 81.

### U5 Map type and literal
- [x] Depends on: none. Cost $15 to $30 [inferred], the largest unit.
- [x] Files: `OCLBase.gpart`, a Map value class and type, evaluator, typing, translator. About 8 files.
- [ ] Change: `pc : Map(Proc, Integer) init = Map{p in Proc.allInstances() | 0}`, `Map{1 |-> 'a', 2 |-> 'b'}`, `pc->get(p)`, `pc->keys()`, `pc->put(p, 2)`, and a merge for `@@`.
- [x] Result: a Map-valued attribute translates to a TLA+ function. `get` is `f[p]`, `keys` is `DOMAIN f` and `put` is `(p :> v) @@ f`, not `EXCEPT`. TLC's `EXCEPT` on a key outside `DOMAIN f` leaves `f` unchanged with no error.
- [x] Verify: probes `noform:map_literal`, `noform:map_type` flip. The `verify-use` predicate is that `Map{1 |-> 'a'}->put(2, 'b')` prints both pairs. Judge: a hand-written spec with `:>` and `@@`, where TLC values equal USE values in every reachable state. Broken variant: a `put` that drops the old key fails.
- [x] Rows: `function construction`, `function literals :> and @@`. Closes both sides. Complete 73 to 75.
- [x] U5, rows `function construction` and `function literals :> and @@`, both sides. USE writes `Map(K, V)`, `Map{k |-> v, ...}`, `get`, `keys` and `put`. The comprehension `Map{p in S | e}` and a merge of two maps from the Change line are not built: USE refuses both (spec U5, triage D4). The translator writes a literal as its pairs `k :> v` joined by `@@`, with the last value of a key first, and `get` as `IF k \in DOMAIN m THEN m[k] ELSE Undef`. The probes `noform:map_literal` and `noform:map_type` are replaced by `map:map_literal` and `map:map_type`. `run-u5.sh` shows that USE over every sequence of two steps, the generated spec and the judge `u5/MapAttr.tla` reach the same 12 values of `pc` in 12 distinct states, and that `get` on a missing key is undefined in USE and `Undef` in TLC. A `put` written as `EXCEPT` alone reaches 3 values, and a `put` that drops the old keys reaches 6. Both fail the comparison.

### U6 Function set quantifier
- [x] Depends on: U5. Cost $8 to $15 [inferred].
- [x] Files: `OCLBase.gpart`, evaluator, translator.
- [x] Change: `exists f : Map(S, T) | ...` ranges over every Map from `S` to `T`.
- [x] Result: the quantifier translates to `\E f \in [S -> T]`.
- [x] Verify: probe `noform:function_set_exists` flips. The `verify-use` predicate is the verdict on a 2-element domain. Judge: the `\E f \in [S -> T]` spec, where TLC equals USE. Broken variant: a missing function in the enumeration fails.
- [x] Row: `function set`. Closes both sides. Complete 75 to 76.
- [x] Evidence. The U6 spec adopts the form `s->functions(t)`, the set of all total Maps from `s` to `t`, in place of `exists f : Map(S, T)`, which stays a USE syntax error. USE's side is `Op_set_functions` in the fork's `TLA+` at 570e41c, with no grammar change. The translator writes `s->functions(t)` as `[s -> t]`, and `Undef` when `s` or `t` holds an undefined element, as in USE. `->exists`, `->forAll` and `->includes` over it become `\E`, `\A` and `\in`. `phase-s/run-u6.sh` exits 0. On `u6/funset.use`, USE over every sequence of two steps, the generated spec and the judge `u6/FunSet.tla` reach the same 4 values of `pc` in 4 distinct states, with the same verdict of the invariant `firstA` in each. `total` and `member` hold in TLC and in USE's `check`, and `firstA` fails in both. Two broken variants change a verdict: `[s -> t]` less one map, and the partial maps. The probe `funset:function_set_exists` replaces `noform:function_set_exists`. Complete: 80 of 81.

### U7 Enabled
- [x] Depends on: none. Cost $8 to $15 [inferred].
- [x] Files: `OCLBase.gpart`, evaluator, translator. About 3 files.
- [x] Change: `enabled self.lock.acquire()` evaluates the precondition of the operation in the current state.
- [x] Result: the spec has `ENABLED Acquire`.
- [ ] Verify: probe `noform:enabled` flips. The `verify-use` predicate is `true` in one state and `false` in another. Judge: `ENABLED` of the step in TLC equals `enabled` in USE in every reachable state. Broken variant: ignoring the precondition fails.
- [ ] Row: `ENABLED`. TLC judges it, so only the TLA+ side. Complete 76 to 77.
- [x] Evidence. The U7 spec adopts the form `p.oclIsEnabled()` in place of `enabled op()`. A process operation has no precondition, and a keyword `enabled` would break models that use the name. USE's side is in the fork's `TLA+` at b2e2bc0. In an invariant, the translator writes `p.oclIsEnabled()` as `ENABLED` of the disjunction of the label steps of the process class, with `p` in place of `self`, and `Undef` when `p` is undefined. It refuses `oclIsEnabled()` outside an invariant, on a class with subclasses, and on a process with a refused step, each with a message. `phase-s/run-u7.sh` exits 0. On `u7/lock.use`, USE's `oclIsEnabled()`, the generated spec's `ENABLED` and the PlusCal judge `u7/Lock.tla` give the same values in the same 9 states. `SomeoneCanMove` fails in USE's `check` and in TLC. Two broken variants change the table: `TRUE` in place of `ENABLED`, and `ENABLED` of the first label step only. Not done: the probe `noform:enabled` and its inventory row, so the Verify and Row boxes stay open.

### U8 Await
The minimal `await` slice is in the fork at d9df17f. USE runs `await c` as a top-level statement of an operation body, with or without a label. A call whose `c` is false blocks and leaves the call stack, and the shell command `resume N` continues it when `c` holds. `Split` starts a segment at each top-level `await` and writes `c` as a precondition of that segment's step. `phase-s/run-await.sh` shows that USE, the generated spec and a hand-written PlusCal judge reach the same 12 states of a producer and two consumers. Without the producer, TLC reports a deadlock in both specs and USE keeps both consumers blocked. A translator that drops the guard lets a consumer take from an empty buffer and fails the comparison. Row `PlusCal await/when` is generated, and USE evaluates it. Complete: 71 of 81.

- [x] Depends on: none. U8 extends the slice. Cost $12 to $22 [inferred], likely less now that the slice has the stop-and-resume evaluator.
- [x] Files: `SoilBase.gpart`, evaluator, `Shell.java`, translator.
- [x] Change: what the slice lacks. An `await` inside an `if`, a `while` or a nested block. A call that blocks inside another call, which the slice refuses with an error. `resume` in the session history, so that `write` replays it. In the translator, a segment for an `await` that is not a top-level statement.
- [x] Result: an operation blocked anywhere in its body resumes when the condition holds.
- [x] Verify: a new probe with an `await` inside a labelled `while` translates with 0 refusals. The `verify-use` predicate is that a nested call blocks, then continues after the condition changes. Judge: a PlusCal probe with `await` in a loop, with equal TLC states. Broken variant: an `await` that does nothing fails.
- [x] Row: `PlusCal await/when` is already complete since the slice. U8 widens where `await` may stand and adds no row. Complete stays 71 of 81.
- [x] Evidence. USE's side is in the fork's `TLA+` at 03dbaef, with the three roles. An `await` stands anywhere in one body but a `for`, where it is a compile error. A false await stops the call there, and `resume N` runs on from just after it, so an enclosing `while` re-tests its condition. `write` records each `resume N` that ran. A call that blocks inside another call stays an error that undoes the command. The U8 spec decided so, and the `verify-use` predicate of a nested call that blocks does not apply. `Split` writes every await as a segment of its own, for the call that blocks there. Since review 1 (#196), a call runs through an await that holds, as USE does: a step runs the code after an unlabelled await `AwaitK` when its condition holds and stops at `AwaitK` only when it is false, and the code after an if that holds an await runs in the same step. An unlabelled while that holds an await is refused with a message, because its loop would run inside one step. A label on the while makes each turn a step. It refuses an await inside a nested block with a message. `phase-s/run-u8.sh` exits 0. The loop toy has a consumer that loops on an await in a `while` body labelled `Turn`, and a producer. USE over 35 orders of the actions in one run, the generated spec and the PlusCal judge `phase-s/u8/Loop.tla` reach the same 13 states of (n, got, puts, started). The if toy has an await in the then branch of an if. USE, the generated spec and `phase-s/u8/If.tla` reach the same 6 states of (n, log, puts). Since review 1, every state of each TLC graph counts, with no filter on the call's position, and the busy toy of #196 holds its invariant in USE's check, in the generated spec and in `phase-s/u8/Busy.tla`. The loop toy without its label is refused. Three broken variants fail. A step boundary kept before an await that holds violates busy's invariant. A run-through that ignores the condition, and an await segment that guards nothing, take from an empty buffer.

### U9 Process, procedure and refinement map
- [ ] Depends on: U8. Cost $15 to $30 [inferred].
- [ ] Files: `USEBase.gpart`, metamodel, evaluator, translator. About 7 files.
- [ ] Change: `@tla(fair="weak") process Caller[2] var lock : Lock begin label A: await lock.free; lock.free := false end end`, a labelled operation called with `call` and `return`, and `refines Atomic map Atomic::Account::balance = self.ledger->sum()`.
- [ ] Result: the spec has a `process`, a call stack per caller and `INSTANCE Atomic WITH`, none written from settings lines.
- [ ] Verify: probes `ann3:birth_write` and `soil:op_call_unlabelled` with a labelled callee flip. The `verify-use` predicate is that two callers interleave as in the probe. Judge: the PlusCal probe of `run-g1.sh`, with equal TLC states, and TLC checks `PROPERTY Refines`. Broken variant: a wrong mapping fails the refinement check.
- [x] U9a, rows `PlusCal process` and `PlusCal fair process`: the translator writes a multiprocess spec from the native declaration, with no settings line. `analysis/phase-s/run-u9a.sh` shows that USE, the generated spec and the judges `u9a/Race.tla`, `u9a/Locked.tla`, `u9a/Loop.tla`, `u9a/Await.tla` and `u9a/Goto.tla` reach the same states, that `<>(all done)` holds with `fair process` and fails without it, and that TLC reports no deadlock once every process is done. A step that can create a process, through any chain of calls, and an await that a statement of its step precedes are refused with a message. Five broken variants fail.
- [x] U9b, row `PlusCal procedure/call/return`: inside a process step, a call to an operation that holds a label translates as a PlusCal procedure. The process class holds the frame of each procedure and a stack of [pc, procedure] records. Each label of the procedure is one action on self. `analysis/phase-s/run-u9b.sh` shows that USE, the generated spec and the judges `u9b/Proc.tla` and `u9b/ProcRace.tla` reach the same states, 39 and 19 with the frame of `add`. ProcRace reaches n = 1 with both processes done, and Proc never does. Recursion, a result type, a body that does not start with a label, a call that breaks rule 18 or 19 on any branch, and a call that ends a procedure's body are refused with a message. Three broken variants fail.
- [x] U9c, row `INSTANCE ... WITH`: from the model's `refines atomic` and its `map C::a = e` lines, with no settings line, the translator writes `UseOpsAtomic.tla`, where each process body is one action, and adds `Atomic == INSTANCE UseOpsAtomic WITH st <- AbsMapped`, `Refines == Atomic!Spec` and `PROPERTY Refines` to the U9a spec. `analysis/phase-s/run-u9c.sh` shows that TLC on the generated pair gives the verdicts of the hand-written judges `u9c/LockedRight.tla`, `u9c/LockedWrong.tla` and `u9c/RaceRefines.tla`. The lock with the map has no error and 17 states. The lock without the map and the race with `last := self` are violated, with traces of 2 and 5 states. USE refuses the last step of each trace with its error. Over every schedule up to the judge's depth, USE reaches the states, keeps the steps and refuses the steps that the judge does under the action constraint `[Abs!Next]_absvars`. The clause together with `@tla(refines)` and a procedure under the clause are refused with a message. Two broken variants fail.
- [ ] Rows: `PlusCal process`, `INSTANCE ... WITH` and `procedure/call/return`. Closes both sides for the first two and only the TLA+ side for `procedure/call/return`, which USE evaluates today. Complete 78 to 81.

## Review-gated set and total cost

The review-gated set is `U1` to `U9`. `S1` to `S6` need no owner review.

| Group | Cost |
|---|---|
| `S1` to `S6` | $9.1 to $17.5 |
| `U1` to `U9` | $90 to $172 [inferred] |
| Total | about $100 to $190 |

## Out of scope and why

- Ten rows stay out. Unbounded quantifiers, reals, `IsFiniteSet`, `\cdot`, `\EE` and `\AA`, and `-+->` are rows TLC does not check or cannot compute. `LAMBDA`, higher-order operator parameters, `LOCAL` and PlusCal `print` change no behavior that TLC checks.
- The inventory already set aside proof-only, lexical and tool-only names.
- The ceiling is 81 of 81 complete rows. The old 0.5 score for an annotation capped it at 75.0, and `coverage.py` prints that score last, marked superseded.

## Scope

- The inventory has 40 in-scope rows that are not `generated`. The unit brief said 39. This plan uses 40.
- `U4` bundles three rows by shared mechanism. If its cost passes $22, split `any` from `either` and `with`.
- `S3` may find that USE types `^` as Real. If so, the `^` row moves to a USE unit of its own and `S3` adds 2.0.
- Nothing here is proven. Each range marked [inferred] comes from D1 and the translator records. The first USE unit that lands replaces its range with a measured one.
