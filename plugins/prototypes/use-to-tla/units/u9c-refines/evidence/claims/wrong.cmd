!create c : Counter
!c.n := 0
!c.free := true
!create p1, p2 : Inc
!p1.c := c
!p2.c := c
step p1
?Tuple{n = c.n, free = c.free}
step
write
