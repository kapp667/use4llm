-- All three prepare, the manager records them and commits, and all receive the outcome.
open ../start.cmd
check
!rm1.prepare()
!rm2.prepare()
!tm.rcvPrepared(rm1)
!tm.rcvPrepared(rm1)
!rm3.prepare()
!tm.rcvPrepared(rm2)
!tm.rcvPrepared(rm3)
check
!tm.commit()
!rm1.rcvCommitMsg()
check
!rm2.rcvCommitMsg()
!rm3.rcvCommitMsg()
!rm1.rcvCommitMsg()
? Sequence{rm1, rm2, rm3}->collect(status)
check
exit
