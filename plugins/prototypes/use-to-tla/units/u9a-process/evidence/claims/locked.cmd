!create c : Counter
!c.n := 0
!c.free := true
!create p1, p2 : Inc
!p1.c := c
!p2.c := c
step p1
step p2
step p2
step p1
step p1
step
step p2
step p1
step p2
step p2
step p2
step p2
?c.n
step
