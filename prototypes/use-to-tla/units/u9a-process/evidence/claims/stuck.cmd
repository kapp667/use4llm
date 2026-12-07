!create l : Lock
!l.free := true
!create p1, p2 : Inc
!p1.l := l
!p2.l := l
step p1
step p2
step p2
step
