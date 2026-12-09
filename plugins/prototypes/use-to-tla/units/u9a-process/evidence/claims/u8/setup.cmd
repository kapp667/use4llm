!create b : Buffer
!b.n := 0
!create p : Producer
!p.buf := b
!create c1 : Consumer
!c1.buf := b
!c1.got := 0
!c1.ticket := 0
!create c2 : Consumer
!c2.buf := b
!c2.got := 0
!c2.ticket := 0
