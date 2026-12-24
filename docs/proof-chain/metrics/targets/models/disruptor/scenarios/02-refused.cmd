-- Every call whose condition does not hold is refused, as a call and as a process step.
open ../start.cmd
check
!p.publish()
c
!c1.beginRead()
c
step c1
!c1.endRead()
c
!p.beginWrite()
!p.beginWrite()
c
!p.publish()
!c1.beginRead()
!c1.beginRead()
c
!c1.endRead()
-- c2 and c3 lag: four events fill the ring, the fifth must wait for them.
!p.beginWrite()
!p.publish()
!p.beginWrite()
!p.publish()
!p.beginWrite()
!p.publish()
!p.beginWrite()
c
step p
? Tuple{p = p.cursor, c = Sequence{c1, c2, c3}->collect(cursor), slots = Sequence{s0, s1, s2, s3}->collect(value), w = Sequence{s0, s1, s2, s3}->collectNested(writers), r = Sequence{s0, s1, s2, s3}->collectNested(readers)}
? Sequence{p.oclIsEnabled(), c1.oclIsEnabled(), c2.oclIsEnabled(), c3.oclIsEnabled()}
check
exit
