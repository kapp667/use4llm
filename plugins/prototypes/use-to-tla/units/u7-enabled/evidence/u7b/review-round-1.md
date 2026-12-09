# U7 review round 1 (blind tla-reviewer), as returned

1. BLOCKING, wrong in silence. A step that fails without an await (an assignment through an undefined object) is `Fail` in the spec, so `ENABLED` is FALSE and TLC accepts; USE's `isEnabled` throws, so every invariant using `oclIsEnabled()` is N/A, which the translator elsewhere turns into a violation. Proof: lock.use variant with `W.other : Lock`, `Rel: self.other.free := true`, `inv NoStuck`; USE check gives N/A, TLC "No error has been found" (5 states); with all three invariants TLC reports EnP1 violated where USE gives N/A. Scripts: review-1/fail.sh, ns.sh.
2. Unproved, read only. `isEnabled` throws on the first failing choice: "either fails | runs" errors, "either runs | fails" gives TRUE; the spec gives TRUE for both. Same cause as 1.
Checked sound: claims 1-5 (run-u7.sh U7 OK, 9/9 states, mutants 8 and 4 rows, body refusal), pcal.trans of the judge byte-identical, projection lossless, `_value` only on `st`.
Not reached: procedure label steps inside ENABLED (inferred yes), subclass refusal, after-calls and after modes.
