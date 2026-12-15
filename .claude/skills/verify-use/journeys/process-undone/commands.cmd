!create p : C
!p.n := 0
!p.d := 0
!p.m := 0
step p
step p
step p
step
step p
step
?Tuple{n = p.n, m = p.m}
!p.d := 1
step p
c
step
?Tuple{n = p.n, m = p.m}
reset
!create p : C
!p.n := -10
!p.d := 1
!p.m := 0
step p
step p
step p
step p
step
!p.d := 0
step p
step
?Tuple{n = p.n, m = p.m}
!p.d := 1
step p
step p
c
step
?Tuple{n = p.n, m = p.m}
exit
