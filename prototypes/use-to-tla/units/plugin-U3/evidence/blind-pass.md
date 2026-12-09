# Blind TLA+ pass on production unit U3 (settings steps)

BLOCKING: 2. Repros: t1 to t5 next to this file (m.use, cmds, out/).

1. blocking, wrong-silently. core/Emitter.java:361. `insert` of an existing link: USE fails and rolls back the call; the spec adds nothing and runs the rest of the body. t2: TLC reports `Invariant Below2 is violated` at n = 2, a state USE cannot reach.
2. blocking, wrong-silently. core/Emitter.java:345 and :497. Attribute assignment through an undefined receiver: `[C_n EXCEPT ![Undef] = 5]` leaves C_n unchanged and the body runs on; USE fails the call. t3: TLC reports `Invariant Below1 is violated` at n = 1. Inferred: `insert` with an undefined end adds `<<self, Undef>>` the same way.
3. weak-check. StepClaims.java:111-140 with models/probe-soil-steps.use: no step writes `b`, so b-13 never takes the else branch. t4: invariants `C_b[o] = TRUE` and `C_n[o] # 2` hold.
4. weak-check, read only. ClaimModels.java:95-110: the b-12 to b-14 mutants edit the USE model, not the translator; b-3 and b-4 compare with numbers copied from the judge; b-5 does not check the assumption name.
5. wrong-with-error, not blocking. Emitter `Quant` assumes the bound variable is never undefined. t5: USE `check` says OK, TLC fails evaluating the invariant, and TlcRunner reports TLC_OUTPUT_UNKNOWN.

Consistent with USE (run): undefined `if`, `forAll`, `=` and `<>`; ConstProbe CONSTANTS, ASSUME, guard, UNCHANGED, CHECK_DEADLOCK FALSE; `Assert((cond) = TRUE, msg)`; probe-clock against judges/b/s6; probe-soil refusals.
Not reached: tla-reference playbooks, e3-init (b-33), multiplicity invariants, Names, Prelude, SessionReader, u3a judges, self-loop edges in TLC's dump (b-14).
