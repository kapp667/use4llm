!create c : C
!c.n := 0
!c.pick()
!with v in Set{1} do c.n := v end
step c 2
?c.n
step c 1
?c.n
step c
?c.n
!declare either : Integer, with : Integer begin either := 1; with := 2; c.n := either + with end
?c.n
