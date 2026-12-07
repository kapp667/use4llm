!create c, d : Counter
!c.n := 0
!d.n := 0
!d.free := true
!create p1, p2 : Inc
!p1.c := c
!p2.c := c
!create q1, q2 : Locked
!q1.c := d
!q2.c := d
step
step p1
step p2
?c.n
step p1
step p2
?c.n
step p1
?c.n
!p1.run()
step c
step q1
step q2
?Tuple{n = d.n, free = d.free}
step q2
step q1
step q1
step
step q1
step q2
step q2
step q2
step q2
?Tuple{n = d.n, free = d.free}
step
write
exit
