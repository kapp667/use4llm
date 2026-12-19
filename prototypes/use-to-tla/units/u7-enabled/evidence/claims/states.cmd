-- Order 1: p1 runs first. p2 blocks at Acq while p1 holds the lock.
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
step p1
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
step p2
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
step p1 1 3
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
step p1
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
step p2
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
step p2
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
check
step
write
reset
!create l : Lock
!l.free := true
!l.n := 0
!create p1, p2 : W
!p1.l := l
!p2.l := l
-- Order 2: p2 runs first.
step p2
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
step p2 1 3
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
step p2
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
step p1
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
check
