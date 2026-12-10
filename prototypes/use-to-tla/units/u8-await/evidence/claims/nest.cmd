!create b : Buf
!b.n := 0
!b.log := 0
-- 1. await in a then branch: the effect before it stays, the call blocks
!b.guarded(true)
?Tuple{n = b.n, log = b.log}
resume
!b.put()
resume 1
?Tuple{n = b.n, log = b.log}
-- 2. the branch not taken: no await, no block
!b.guarded(false)
?Tuple{n = b.n, log = b.log}
-- 3. a while loop that awaits on each turn
!b.consume()
!b.put()
resume 2
?Tuple{n = b.n, log = b.log}
resume
!b.put()
!b.put()
resume 2
?Tuple{n = b.n, log = b.log}
-- 4. a labelled await in a nested block with declarations
!b.n := 0
!b.blockwait()
!b.put()
resume 3
?Tuple{n = b.n, log = b.log}
-- 5. a call that blocks inside another call
!b.n := 0
!b.outer()
?Tuple{n = b.n, log = b.log}
resume
-- 6. write gives the whole run, resumes included
!b.guarded(true)
write written.soil
?Tuple{n = b.n, log = b.log}
resume
exit
