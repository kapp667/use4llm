# Closing TLA+ check, unit U9a, round 1 (tla-reviewer, commit adf7c18)

Verdict: REDO, 2 blocking findings. `run-u9a.sh` passed at this head.

1. wrong-silently, blocks. `Split.processes()` skips the init operation by name and looks only
   for `new` written directly in a body, so a step that calls init creates processes after Init
   with no refusal. Probe: race.use plus `@tla(step="call") more() begin self.setup() end`; the spec
   translates with 0 refused and Inc3, Inc4 stay at "Read" (13 states, no error), while USE steps
   Inc3 to done.
2. wrong against PlusCal, blocks. An unlabelled await in the middle of a process step
   (`label A: n := 1; await free; n := 2`, free false): the spec and USE keep n = 1 at pc Await1;
   the PlusCal judge blocks the whole step (1 state, n = 0), pluscal.md rule 2. Nothing refused it.
3. wrong-with-error, does not block. With checkDeadlock="true", TLC reports a deadlock when every
   process is done: no Terminating disjunct (pluscal.md rule 27).
4. weak-check, does not block. No toy covers goto or a statement after a labelled while.

Sound: judges independent and plain PlusCal, bounds cover the longest schedules, projection,
WF and SF per process over the label actions, the three mutants, subclass creation refused.
Not reached: destroying a process object, a process operation with parameters, a process step
calling a labelled non-process operation, the `last` variable under liveness.

Lead decision on finding 2 (D2): refuse an await that does not open its step, with a message to
put a label before it. Redo 1 brief: `brief-translator-u9a-redo1.md`.
