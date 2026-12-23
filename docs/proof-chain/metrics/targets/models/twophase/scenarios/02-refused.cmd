-- The manager cannot commit before it has recorded everybody, and it cannot record a silent participant.
open ../start.cmd
!rm1.prepare()
!rm2.prepare()
!tm.rcvPrepared(rm1)
!tm.rcvPrepared(rm2)
!tm.commit()
c
!tm.rcvPrepared(rm3)
c
!rm1.rcvCommitMsg()
c
? tm.status
check
exit
