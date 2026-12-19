!create l : Lock
!l.free := true
!l.n := 0
!create p1, p2 : W
!p1.l := l
!p2.l := l
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled()}
step p1
step p2
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
step
step p1 1 3
step p1
?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}
?l.ask(p2)
?l.oclIsEnabled()
step
write
!create f : F
?f.oclIsEnabled()
step f
?Tuple{f = f.oclIsEnabled(), p2 = p2.oclIsEnabled()}
step
exit
