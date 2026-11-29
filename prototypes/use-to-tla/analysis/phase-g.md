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
| `fair="weak"` on `transfer` | nothing, see gap 1 |
| `@tla(at="quiescent") inv total` | `Inv_Bank_total == (Quiescent => ...)` |
| `inv atMostOne: self.holders <= 1` | `Inv_Bank_atMostOne`, checked in every state |
| `@tla(leadsTo="idle")` on `busy()` | `PROPERTY Prop_Bank_busy_leadsTo`, `busy ~> idle` for each bank |

## TLC gives the same verdicts on both specs

All numbers are measured by `run-g1.sh`.

| Check | Generated spec | Hand-written PlusCal |
|---|---|---|
| 1. Locked, with fairness: both invariants and `busy ~> idle` | No error, 226 distinct states, with the fairness of gap 1 patched in | No error, 155 distinct states |
| 2. Racy: the conserved total | `Inv_Bank_total` violated, 8-state trace | `Total` violated, 7-state trace |
| 3. Locked, without fairness | `Prop_Bank_busy_leadsTo` violated, trace ends in stuttering | `BusyLeadsToIdle` violated, trace ends in stuttering |
| 4. The fork's USE, `check` with no bank and with one bank | `locked.use`: 4 invariant checks OK. `racy.use`: 2 OK | Not applicable |

The racy trace is the lost debit. Both callers enter with `amount = -1` and read `a = 1`. Each debit writes `a = 2`, and each credit takes 1 from `b`. Once both are done, `a = 2` and `b = -1`, so the total is 1. The hand trace takes the same steps, without the `new Bank` step. `replay.py` replays the generated trace in the fork's USE on `racy.segments.use`. The 10 states compared are equal, and USE runs the 7 steps with no error. It agrees on 5 of 7 verdicts, and gap 2 explains the other 2.

## The state counts differ by `last` and by the state before the bank exists

`phase-g/project.py` reads the `-dump` of both state graphs. It maps each state to an abstract state: `a`, `b`, `holders`, and the multiset of callers, each idle or `(pc, amount, t)`. The callers form a multiset because the generated spec can create either record first.

- The 155 PlusCal states map to 15 abstract states. The generated states map to the same 15 and one more, the state before `new Bank` runs.
- The generated spec has 156 distinct values of `st`, which is 155 plus the state with no bank. In each of the 15 shared abstract states, the number of distinct `st` equals the number of PlusCal states. Those numbers are 9, 10 or 17. They come from the stale `amount` and `t` that an idle caller keeps, on both sides.
- The other 70 generated states differ only in `last`. `last` records the step, its arguments and the state before it, so one `st` reached by two different steps counts twice.

The fairness differs in form. The patched spec has one `WF_vars(Next)`. PlusCal's `fair process` gives `\A self \in {1, 2} : WF_vars(caller(self))`. Both make `busy ~> idle` hold here, because a caller that holds the lock is the only one that can move (inferred). The per-caller form is stronger, as `phase-e.md` says under "Fairness granularity".

## Translator gaps

1. `fair` on a labelled operation is dropped without a message. `ops.tsv` has no `fairness` row, `UseOps.tla` has no `WF_`, and the cfg keeps `INIT` and `NEXT`. `run-g1.sh` shows that the files are byte-identical with and without the annotation: 6 of 6 files for the two models. Repro: `locked.use`, then `tlaops model <dir>`. `Ops` reads `fair` from the operation that each step calls, and refuses a `fair` that no step uses, but it walks the segment model. There the steps call the segments of `BankTransferCall`, and `Split` has dropped the annotations of `transfer` (read: `Ops.java:178-183` and `300-313`, and the E2 limits in `phase-e.md`). Neither path sees the annotation. The workaround in `run-g1.sh` adds `/\ WF_vars(Next)` to `Spec` and swaps `INIT` and `NEXT` for `SPECIFICATION Spec`. Every step of `Next` but `new Bank` is a segment of `transfer`, so the patch is weak fairness on `transfer`. The patched spec is no longer generated from USE alone, so check 1 holds only up to this gap.
2. `replay.py compare` judges an `@tla(at="quiescent")` invariant in every state. USE has no notion of a quiescent state, so its `check` reports `Bank::total` violated in the two mid-call states where the total is 3. TLC's `Quiescent` guard says the invariant holds there. Repro: the racy trace, replay steps 4 and 5. `run-g1.sh` checks that these two are the only verdicts that differ.
3. `step="call"` on a labelled operation is refused with `use calls Bank::transfer N`. The message names the settings directive, not the annotation `calls="N"`. Repro: add `step="call"` to `transfer` in `locked.use`.

## Limits

- One bank, two callers and amounts of 1 and -1. The lock is a counter, so `atMostOne` checks that the guard and the increment run in one step. It cannot catch a caller that skips the lock.
- Check 4 judges USE's own invariants only. USE judges no fairness and no temporal property.
