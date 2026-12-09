-- Not a process: a type error, before any evaluation.
?l.oclIsEnabled()
-- Undefined in, undefined out, as for oclIsNew.
?let u : W = oclUndefined(W) in u.oclIsEnabled()
-- A query operation evaluates it in the current state.
?l.ask(p1)
-- A shell statement evaluates it with no call open.
!l.seen := p2.oclIsEnabled()
?l.seen
-- Inside an operation call: refused.
!l.probe(p1)
?l.seen
-- Inside a process step, in an await: refused, and the step is undone.
!create s : Spy
!s.w := p1
step s
step
?Tuple{p1 = p1.oclIsEnabled(), s = s.oclIsEnabled()}
