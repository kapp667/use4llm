-- The failing variant: the five reachable states of fail.use and, in each, the step list, the
-- oclIsEnabled() values and the verdict of every invariant. Rel fails (other is undefined), so W1 at Rel is disabled.
!create l : Lock
!l.setup()
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
check
step W1
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
check
step W1 1 3
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
check
reset
!create l : Lock
!l.setup()
step W2
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
check
step W2 1 3
step
?Tuple{p1 = W1.oclIsEnabled(), p2 = W2.oclIsEnabled(), n = l.n, free = l.free}
check
exit
