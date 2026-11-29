# Phase E, unit E1: fairness and temporal properties in the USE model

Notion 10 of `gaps.md`, fairness, and notion 11, temporal properties, are now written in the USE model. Each one is a `@tla` annotation on an operation. `tlaops` turns `fair` into a `WF_vars` or `SF_vars` conjunct of `Spec`, and each temporal property into one `PROPERTY` of the cfg. The grammar does not change. USE parses the annotations and ignores them, so its `check` gives the same answers. Labels follow `TLA-HYPOTHESIS.md`: measured, read, inferred.

`analysis/phase-e/run-e1.sh <out dir>` reruns every number below from scratch. It takes the same `USE_FORK`, `USE_RELEASE` and `TLA2TOOLS` as `run-d2.sh`, and it exits 1 when a verdict is missing. The probe is `analysis/phase-e/counter.use` under `counter.settings`. The judge is the hand-written `analysis/phase-e/Counter.tla`.

## The notation puts the operator in a value

```
@tla(fair="weak")              -- or "strong", on an operation that a step of the settings calls
inc()
begin self.n := self.n + 1 end
pre below: self.n < 2

@tla(property="eventually")    -- or "always", or "infinitelyOften"
isTwo() : Boolean = self.n = 2

@tla(leadsTo="isTwo")
isZero() : Boolean = self.n = 0
```

The lead's notation had keys without values, such as `@tla(always)`. USE's grammar requires `key="value"` in an annotation (read: `grammars/base/USEBase.gpart:488-492`). The temporal operator is therefore the value of a `property` key. `leadsTo` keeps the form that the lead gave.

| Annotation | Generated TLA+ |
|---|---|
| `fair="weak"` on `C::op` | `Spec == Init /\ [][Next]_vars /\ WF_vars(D)`, where `D` is the disjunct of `Next` for a step that calls `op`, `\E self, args : Step(self, args)` |
| `fair="strong"` | The same with `SF_vars` |
| `property="always"` on `C::q` | `\A o \in ObjsOf(C) : [](o \in st.objs => q(st, o) = TRUE)` |
| `property="eventually"` | `\A o \in ObjsOf(C) : [](o \in st.objs => <>(o \in st.objs /\ q(st, o) = TRUE))` |
| `property="infinitelyOften"` | `\A o \in ObjsOf(C) : [](o \in st.objs => []<>(o \in st.objs /\ q(st, o) = TRUE))` |
| `leadsTo="p"` on `C::q` | `\A o \in ObjsOf(C) : (o \in st.objs /\ q(st, o) = TRUE) ~> (o \in st.objs /\ p(st, o) = TRUE)` |

`ObjsOf(C)` is `{x \in AllObjs : ClassOf[x] \in S}`, with `S` the names of `C` and its subclasses. With fairness, the cfg says `SPECIFICATION Spec`. The pair `INIT Init` and `NEXT Next` would make TLC drop the fairness conjuncts. A model without `fair` keeps `INIT` and `NEXT`, so its cfg does not change.

`tlaops` refuses each of these annotations with a message, in a `property` or `fairness` row of `ops.tsv`, and leaves it out of the spec:

- an unknown key;
- a `fair` value other than `weak` or `strong`;
- `fair` on an operation that no translated step calls;
- an unknown `property` value;
- a query that has parameters, is not Boolean, has no OCL body, or is overridden in a subclass;
- a `leadsTo` target that does not exist;
- any property when the settings use `symmetry` or `bound`.

## TLC gives the same verdicts on both specs

All numbers in this table are measured by `run-e1.sh`.

| Check | Generated `UseOps.tla` | Hand-written `Counter.tla` |
|---|---|---|
| 1. `eventually isTwo`, no fairness | Violated. The 4-state trace ends in stuttering at `n = 1` | Violated, with a stuttering trace |
| 2. `eventually isTwo`, `fair="weak"` | No error, 4 distinct states | No error, 4 distinct states |
| 3. `isZero leadsTo isTwo`, no fairness | Violated | Violated |
| 3. `isZero leadsTo isTwo`, `fair="weak"` | No error | No error |
| `always inRange`, `fair="weak"` | No error | Not written |
| 4. Control, `eventually isThree`, `fair="weak"` | Violated, with a 5-state lasso | Violated |
| Refusals in `refused.use` | 7 annotations give 7 refused rows. No `PROPERTY`, `WF_` or `SF_` reaches the output | Not applicable |

The 4 distinct states are the same in both specs (inferred from the traces). The counter does not exist yet, and then `n` is 0, 1 and 2. The generated spec also holds `last`. Each state has one predecessor, so `last` adds no state.

Check 5 runs the fork's USE on `counter.use`. The commands create a counter, run `check`, call `inc` twice, evaluate `isTwo` and `isZero`, and run `check` again. Both checks print 0 failures and no error. The transcript is byte-identical to the one for the same model without its annotations, with times masked (measured).

Check 6 runs `run-d4b.sh`, which runs `run-d4a.sh`, `run-d3.sh` and `run-d2.sh`. It exits 0. Its output equals a run at 472836e line for line, with timestamps masked (measured, outside the script). In the script, the translator built from 472836e and the new one write byte-identical `UseOps.tla`, `UseOps.cfg` and `UseOpsAtomic.tla` for 12 pairs of model and settings without the new annotations. That is 26 files, and 0 differ (measured).

## Soundness limits

- **Objects that appear during the run.** The quantifier ranges over the pool, which is a constant superset of the objects that a run can create, so TLC can check it. An object is judged from its creation on. `always` holds while the object exists, and `eventually` and `leadsTo` count only states where it exists. An object that is never created satisfies every property vacuously. The reading is sound because no step destroys an object. `tlaops` refuses `destroy` in a body (read: `Ops.java`, `MObjectDestructionStatement`), so an object that exists keeps existing. If destruction is added, either pool names are never reused or the properties need a new reading.
- **Fairness granularity.** `WF_vars` applies to the whole step, which is the disjunction over every object and argument. It does not promise that each object gets its turn. The formula `\A self : WF_vars(Step(self))` would promise that. With one object the two agree (inferred). A probe with two objects would tell them apart.
- **Refinement.** The atomic spec of `refines atomic` has no fairness, so `Refines` checks safety only.
- **Symmetry and bound.** TLC's liveness checking is not sound under symmetry reduction or a state constraint, so `tlaops` refuses properties in both cases.
- **USE's checker.** USE judges no temporal property and no fairness. TLC is the only judge (inferred, as `gaps.md` says).
