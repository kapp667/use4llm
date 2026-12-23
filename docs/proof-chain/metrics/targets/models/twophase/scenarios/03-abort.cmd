-- The processes run it. rm1 aborts after its announcement, rm2 by its own choice, rm3 straight from working.
-- The outcome can be received again.
open ../start.cmd
step rm1 1
step tm 1 1
step rm2 2
check
step tm 3
step rm1 4
step rm3 4
step rm3 4
step rm2 1
? Sequence{rm1, rm2, rm3}->collect(rm | Tuple{s = rm.status, a = rm.announcedPrepared})
? tm.recorded
check
exit
