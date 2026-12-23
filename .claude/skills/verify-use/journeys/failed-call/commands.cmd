!create a : C
!a.n := 1
!create b : C
!b.n := 2
?b.safe(0)
info opstack
?a.mix(b)
info opstack
?a.keep(b)
info opstack
?a.oclIsEnabled()
!a.noResult()
info opstack
?a.n
!a.outer(b)
info opstack
c
info opstack
?Sequence{a.n, b.n}
!openter a legacy()
!self.n := self.noResult()
info opstack
?a.n
!opexit
!a.lateNoResult()
!a.n := 5
resume 1
info opstack
resume
?a.n
step b
step b
info opstack
step
?b.n
!a.waits()
exit
