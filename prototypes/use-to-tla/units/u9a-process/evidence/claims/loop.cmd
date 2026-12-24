!create c : Counter
!c.n := 0
!create p1, p2 : Inc
!p1.c := c
!p2.c := c
!create s : Strong
step p1
step p1
?c.n
step p2
step p2
step p1
?c.n
step p1
step p1
step p2
step p2
?c.n
step s
step s
step
info model
