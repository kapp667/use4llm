!create c : C
!c.n := 0
!c.r := 0
!c.grab(5)
?c.r
!c.n := 1
resume 1
?Tuple{n = c.n, r = c.r}
resume
