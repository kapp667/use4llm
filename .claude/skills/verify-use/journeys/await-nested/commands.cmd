!create b : Buf
!b.n := 0
!b.log := 0
!b.guarded(true)
?Tuple{n = b.n, log = b.log}
resume
!b.put()
resume 1
?Tuple{n = b.n, log = b.log}
!b.consume()
!b.put()
resume 2
?Tuple{n = b.n, log = b.log}
resume 2
!b.put()
!b.put()
resume 2
?Tuple{n = b.n, log = b.log}
resume
write
exit
