-- Two schedules of lock.use that reach the 9 states. After each step, the step list gives
-- each process's label and the query gives oclIsEnabled() of p1 (W1) and p2 (W2).
!create l : Lock
!l.setup()
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
step W1
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
step W2
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
step W1 1 3
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
step W1
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
step W2
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
reset
!create l : Lock
!l.setup()
step W2
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
step W2 1 3
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
step W2
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
step W1
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
exit
