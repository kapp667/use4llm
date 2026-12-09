!create c : Counter
!c.n := 0
!create p1, p2 : Inc
!p1.c := c
!p2.c := c
step p1
step p2
step p1
?Tuple{n = c.n, last = c.last}
step p2
?Tuple{n = c.n, last = c.last}
step
step p2
step p2
?Tuple{n = c.n, last = c.last}
write
