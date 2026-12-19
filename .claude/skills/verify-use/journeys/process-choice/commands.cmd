!create p : Pool
!p.x := 0
!p.free := Set{1}
!p.held := Set{}
!create w1, w2 : Worker
!w1.p := p
!w2.p := p
!create b : Box
!b.s := Set{5, 7, 9}
step
step w1
step w1 2
?Tuple{x = p.x, held = p.held}
step
step w1 2 1
?Tuple{x = p.x, held = p.held}
step w2 2 1
?Tuple{x = p.x, held = p.held}
step
?b.s
step b
step b 1
?b.got
step
exit
