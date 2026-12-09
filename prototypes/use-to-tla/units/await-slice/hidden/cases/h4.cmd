!create c : C
!c.n := 0
!c.log := 0
!c.step()
undo
resume 2
!c.n := 2
resume 1
?c.log
resume
?c.log
