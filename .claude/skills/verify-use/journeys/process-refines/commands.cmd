!create c : Counter
!c.n := 0
!c.free := true
!create q1, q2 : Locked
!q1.c := c
!q2.c := c
!create g : Gate
!g.free := true
!create g1 : Guard
!g1.g := g
step
step q1
step q2
step q1
step q1
step q1
step q2
step q1
step q2
step q2
step q2
?Tuple{n = c.n, free = c.free}
step g1
?g.free
step
step g1
write
exit
