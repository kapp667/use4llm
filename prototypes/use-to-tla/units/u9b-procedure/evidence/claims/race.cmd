-- model: proc.use
!create l : Lock
!l.free := true
!l.n := 0
!create r1, r2 : Racer
!r1.l := l
!r2.l := l
step r1
step r2
step r1
step r2
step
step r1
step r2
?l.n
step
