!create p : Pool
!p.x := 0
!p.free := Set{1}
!p.held := Set{}
!create w1, w2 : Worker
!w1.p := p
!w2.p := p
