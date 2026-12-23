-- Six events go through the ring of four slots, and each consumer reads every one of them.
open ../start.cmd
check
step p
? Tuple{p = p.cursor, c = Sequence{c1, c2, c3}->collect(cursor), slots = Sequence{s0, s1, s2, s3}->collect(value), w = Sequence{s0, s1, s2, s3}->collectNested(writers), r = Sequence{s0, s1, s2, s3}->collectNested(readers)}
step p
step c1
? Tuple{p = p.cursor, c = Sequence{c1, c2, c3}->collect(cursor), slots = Sequence{s0, s1, s2, s3}->collect(value), w = Sequence{s0, s1, s2, s3}->collectNested(writers), r = Sequence{s0, s1, s2, s3}->collectNested(readers)}
check
step c1
step c2
step c2
step c3
step c3
step p
step p
step c3
step c3
step c1
step c1
step c2
step c2
step p
step p
step c3
step c3
step c1
step c1
step c2
step c2
step p
step p
step c3
step c3
step c1
step c1
step c2
step c2
step p
step p
step c3
step c3
step c1
step c1
step c2
step c2
step p
step p
step c3
step c3
step c1
step c1
step c2
step c2
? Tuple{p = p.cursor, c = Sequence{c1, c2, c3}->collect(cursor), slots = Sequence{s0, s1, s2, s3}->collect(value), w = Sequence{s0, s1, s2, s3}->collectNested(writers), r = Sequence{s0, s1, s2, s3}->collectNested(readers)}
? Sequence{c1, c2, c3}->collect(c | Tuple{t = c, v = c.readValues})
check
exit
