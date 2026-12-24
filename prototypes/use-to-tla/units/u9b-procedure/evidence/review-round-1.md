# U9b closing TLA+ check, round 1 (fork f8e9f7c, plugins 3cdf991)

Summary of the `tla-reviewer` report. Cost $1.53. Footer: `BLOCKING: 1`.

1. wrong-silently, blocking. `Split.java`, the call segment stored the receiver in the frame
   without checking it. With an undefined receiver, the generated spec entered the procedure
   (2 states, one with pc `A` and a non-empty stack), while USE undoes the step
   (`Error: The value of expression 'self.l' is undefined. The step of Inc1 is undone.`).
   TLC reported no error. Fixed in the unit by 93a8d74: the frame write goes through an object
   that is undefined when the receiver is, so the step fails (1 state, at `S`), and step 8 of
   `run-u9b.sh` checks it; that step failed on 3cdf991.
2. weak-check. No toy with an undefined receiver (closed by the fix), and no PlusCal judge for a
   call inside a procedure, a return to a loop label or a `goto` after a call; the checker
   compared these by hand with USE and they match. Issue kapp667/use4llm-plugins#204.
3. not observable. A return does not restore the frame as PlusCal does, and the pop uses
   `excluding(first())`; both are exact while recursion is refused. Issue #204.

Held: the judges `Proc` and `ProcRace` are faithful PlusCal; the schedule bound is sound; the
three broken variants break the claims; refusals held for a label shared with a callee, a
labelled operation called through an unlabelled one (#202 tracks its message), a label named
`done`, a callee precondition, a call that dispatch can send to a labelled override, and calls
that break rules 18 or 19.
