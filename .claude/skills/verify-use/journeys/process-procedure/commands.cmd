!create l : Lock
!l.free := true
!l.n := 0
!create p1, p2 : Inc
!p1.l := l
!p2.l := l
!create b : Bad
!b.l := l
step
step p1
step p1
step p2
step p2
step
?Tuple{n = l.n, free = l.free}
step p2
step p1
step p1
step p1
step p1
step p1
step p2
step p2
step p2
step p2
step p2
step p2
step p2
?Tuple{n = l.n, free = l.free}
step b
step
?Tuple{n = l.n, free = l.free}
exit
