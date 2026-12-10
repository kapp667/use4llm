!create l : Lock
!l.free := true
!l.n := 0
!create p1, p2 : Inc
!p1.l := l
!p2.l := l
