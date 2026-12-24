!r := new Register
!p := new Register
!r.n := 0
!p.n := 0
!r.incBy(3)
!p.incByPlain(3)
?r.n
?r.n = p.n
!r.incBy(1)
!p.incByPlain(1)
?r.n
?r.n = p.n
!label w: r.n := 7
?r.n
!label a: label b: r.n := 1
?r.n
!label x:
?r.n
info model
exit
