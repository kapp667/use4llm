-- model: procbad.use
!create l : Lock
!l.free := false
!l.n := 0
!create p1, p2, p3, p4, p5, p6, p7 : P
!p7.l := l
!p7.which := 7
!p1.l := l
!p2.l := l
!p3.l := l
!p4.l := l
!p5.l := l
!p6.l := l
!p1.which := 1
!p2.which := 2
!p3.which := 3
!p4.which := 4
!p5.which := 5
!p6.which := 6
step p1
step p2
step p3
step p3
step p4
step p6
step
?l.n
step p5
?l.n
!l.add()
?l.n
step p7
step p7
step
step p7
?l.n
step
