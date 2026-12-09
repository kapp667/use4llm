# U9c closing TLA+ check, round 1 (fork e85ddb4, plugins dd5aa64)

Summary of the `tla-reviewer` report. Cost $1.22. Footer: `BLOCKING: 1`. Its own run of
`run-u9c.sh` ended `U9c OK`.

1. wrong-silently, blocking. `TlaOpsCommand.java` copied `abs.steps` from the settings, so a
   non-process `@tla(step="call")` operation, or a `new` step, became an action of
   `UseOpsAtomic!Next`. On a toy whose process adds 1 in each of two steps and whose non-process
   `bump()` adds 1, TLC found no error while USE refused `step Inc1`
   (`Error: Step of Inc1 does not refine atomic: ...`). Without the annotation, TLC reported the
   property violated. Fixed in the unit: under `refines atomic`, every settings step that is not a
   process operation is refused with a message, and `run-u9c.sh` checks it.
2. wrong-with-error. A `map` written over two lines leaves text in the segment model, which then
   fails to compile. Issue kapp667/use4llm-plugins#207.
3. weak-check. No toy has a map that reads the state through `self`. The checker compared one by
   hand, `Counter::free = self.n < 1`, and USE and TLC agree. Issue #208.

Held: `AbsMapped` and `INSTANCE ... WITH st <- AbsMapped`; the atomic `Init` is the mapped initial
state; the atomic module has no pc and no fairness, so `Refines` is pure safety like USE's per-step
check; a false await disables the atomic action; the judges are independent and faithful, and the
`Kept` action constraint matches USE's rule; both broken variants break what they claim.
Not reached: `project.py` in depth, processes that create objects under the clause, maps on
inherited attributes.
