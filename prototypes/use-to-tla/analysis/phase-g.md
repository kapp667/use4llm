# Phase G, unit G1: one concurrent model, written once in USE

Units D1 to E2 each showed one notion on a small probe. G1 puts them together in one model with no settings file: a transfer between two accounts, guarded by a lock and run by two callers. TLC judges the spec that `tlaops model` writes against PlusCal specs written by hand from the same design. Labels follow `TLA-HYPOTHESIS.md`: measured, read, inferred.

`analysis/phase-g/run-g1.sh <out dir>` reruns every number below from scratch. It takes the same `USE_FORK`, `USE_RELEASE` and `TLA2TOOLS` as `run-d2.sh`, builds the fork's USE home and the translator, and exits 1 when a verdict is missing. It exits 0 (measured).

## The model

`phase-g/locked.use` has one `Bank` with `a = 1`, `b = 1` and a lock count `holders = 0`. `transfer(amount)` moves `amount` from `a` to `b`, with `amount` in `{-1, 1}`, so the callers can keep going forever. The preconditions `free: self.holders = 0` and `funds` guard the entry. The entry segment takes the lock and reads `a` into a local `t`. The segment `debit` writes `t - amount` to `a`. The segment `credit` adds `amount` to `b`. The segment `release` frees the lock. `phase-g/racy.use` is the same transfer without the lock, so two callers can read the same `a` and lose a debit. `phase-g/Transfer.tla` and `phase-g/TransferRacy.tla` are the hand-written PlusCal specs, with one `fair process caller \in {1, 2}`.

| Annotation in `locked.use` | What `tlaops` writes |
|---|---|
| `invariants="every-state"` on the model | each invariant is an `INVARIANT` of the cfg |
| `objects="1", step="new"` on `Bank` | pool `{O_Bank1}` and the step `new Bank` |
| `calls="2 reuse"` on `transfer` | two call records `O_BankTransferCall1` and `2`, and the steps `new BankTransferCall call transfer_entry`, then `call` of `transfer_entry`, `transfer_debit`, `transfer_credit` and `transfer_release` |
| `param_amount="-1 1"` on `transfer` | `a_amount \in {(-1), (1)}` in the entry steps |
| `fair="weak"` on `transfer` | `\A self \in Pool_BankTransferCall : WF_vars(...)` in `Spec`, over the steps of record `self`, and `SPECIFICATION Spec` in the cfg (gap 1, fixed) |
| `@tla(at="quiescent") inv total` | `Inv_Bank_total == (Quiescent => ...)` |
| `inv atMostOne: self.holders <= 1` | `Inv_Bank_atMostOne`, checked in every state |
| `@tla(leadsTo="idle")` on `busy()` | `PROPERTY Prop_Bank_busy_leadsTo`, `busy ~> idle` for each bank |

## TLC gives the same verdicts on both specs

All numbers are measured by `run-g1.sh`.

| Check | Generated spec | Hand-written PlusCal |
|---|---|---|
| 1. Locked, with fairness: both invariants and `busy ~> idle` | No error, 226 distinct states, the generated spec alone | No error, 155 distinct states |
| 2. Racy: the conserved total | `Inv_Bank_total` violated, 8-state trace | `Total` violated, 7-state trace |
| 3. Locked, without fairness | `Prop_Bank_busy_leadsTo` violated, trace ends in stuttering | `BusyLeadsToIdle` violated, trace ends in stuttering |
| 4. The fork's USE, `check` with no bank and with one bank | `locked.use`: 4 invariant checks OK. `racy.use`: 2 OK | Not applicable |

The racy trace is the lost debit. Both callers enter with `amount = -1` and read `a = 1`. Each debit writes `a = 2`, and each credit takes 1 from `b`. Once both are done, `a = 2` and `b = -1`, so the total is 1. The hand trace takes the same steps, without the `new Bank` step. `replay.py` replays the generated trace in the fork's USE on `racy.segments.use`. The 10 states compared are equal, and USE runs the 7 steps with no error. It agrees on 2 of 2 verdicts. The states where a call is open are not judged, as TLC's `Quiescent` guard does not judge them (gap 2, fixed).

## The state counts differ by `last` and by the state before the bank exists

`phase-g/project.py` reads the `-dump` of both state graphs. It maps each state to an abstract state: `a`, `b`, `holders`, and the multiset of callers, each idle or `(pc, amount, t)`. The callers form a multiset because the generated spec can create either record first.

- The 155 PlusCal states map to 15 abstract states. The generated states map to the same 15 and one more, the state before `new Bank` runs.
- The generated spec has 156 distinct values of `st`, which is 155 plus the state with no bank. In each of the 15 shared abstract states, the number of distinct `st` equals the number of PlusCal states. Those numbers are 9, 10 or 17. They come from the stale `amount` and `t` that an idle caller keeps, on both sides.
- The other 70 generated states differ only in `last`. `last` records the step, its arguments and the state before it, so one `st` reached by two different steps counts twice.

## Fairness is per call record

`fair="weak"` on a labelled operation gives `\A self \in Pool_BankTransferCall : WF_vars(A(self))` in `Spec`, where `A(self)` is the disjunction of every translated step on record `self`: its creation with the entry segment, the entry segment of a reused record, and each later segment. `fair="strong"` gives `SF_vars` in the same form. This is what PlusCal's `fair process caller \in {1, 2}` gives, `\A self \in {1, 2} : WF_vars(caller(self))`, so a USE model and its PlusCal reading mean the same behaviours. A call record is the process. The entry steps belong to `A(self)` because PlusCal's `Entry` label belongs to `caller(self)`.

A fairness over the whole step, `WF_vars(Next)` or `SF_vars(Next)`, is weaker. It forces some step to be taken, not a step of each caller, so one caller can run forever while another starves. The probe in `run-g1.sh` (step 5) shows it on the locked model with `fair="strong"`. `Probe.tla` extends the generated module with `EachCallerRuns`: once the bank exists, each record runs its debit segment infinitely often. TLC finds no error on the generated `Spec` (226 distinct states). It finds `EachCallerRuns` violated under `SF_vars(Next)` over the same module, with a 15-state trace whose loop runs only `O_BankTransferCall1`. It also finds it violated under `fair="weak"`, because a done record's entry is enabled only while the lock is free, so weak fairness never forces it.

With weak fairness, no probe in this model family tells the two forms apart. In the locked model, a caller's step is enabled without a break only while it holds the lock, and then no other caller can move, so `WF_vars(Next)` forces the same step (inferred). In the racy model, a caller stuck before its debit while the other loops would tell them apart, but lost updates let `a` and `b` grow without a bound, so TLC cannot check liveness on its state space.

## Translator gaps

1. Fixed: `fair` on a labelled operation was dropped without a message. `Ops` read `fair` from the operation each step calls, which is a segment of the call class, and `Split` drops the annotations of the original operation. `tlaops` now passes `Ops` the original operation of each call class, and `Ops` writes per-record fairness from its `fair`, or a `fairness` row refused with the reason (`fair is weak or strong`, or no translated step). `run-g1.sh` checks the `fairness` row, the `\A self` conjunct and `SPECIFICATION Spec` in the three fair models, and no `WF_` or `SF_` in the two models without `fair`. It no longer patches the spec.
2. Fixed: `replay.py compare` judged an `@tla(at="quiescent")` invariant in every state, so USE's `check` reported `Bank::total` violated in two mid-call states where TLC's guard holds. `compare` now reads the invariants guarded by `Quiescent` from the module and judges them only in a state where every call record's `pc` is undefined or `done`.
3. Fixed: the refusal of `step="call"` on a labelled operation named only the settings directive. It now names both forms, `calls="N"` in the annotation and `calls Bank::transfer N` in the settings.

## Limits

- One bank, two callers and amounts of 1 and -1. The lock is a counter, so `atMostOne` checks that the guard and the increment run in one step. It cannot catch a caller that skips the lock.
- Check 4 judges USE's own invariants only. USE judges no fairness and no temporal property.
