-- c1 is still reading slot 0 while the producer takes it for event 4.
open ../start.cmd
step p
step p
step c1
step c2
step c2
step c3
step c3
step p
step p
step p
step p
step p
step p
check
step p
? Tuple{p = p.cursor, c = Sequence{c1, c2, c3}->collect(cursor), slots = Sequence{s0, s1, s2, s3}->collect(value), w = Sequence{s0, s1, s2, s3}->collectNested(writers), r = Sequence{s0, s1, s2, s3}->collectNested(readers)}
check
step c1
check
exit
