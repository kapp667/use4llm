!create c : Counter
!c.n := 0
!c.free := true
!create p1, p2 : Inc
!p1.c := c
!p2.c := c
!c.free := false
!c.n := 5
?c.n
