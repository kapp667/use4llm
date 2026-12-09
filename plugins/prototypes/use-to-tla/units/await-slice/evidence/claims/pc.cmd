read setup.cmd
-- claim block: c1.take() stops at its await
!c1.take()
resume
?Tuple{n = b.n, got1 = c1.got, ticket1 = c1.ticket}
-- claim still blocked
resume 1
?Tuple{n = b.n, got1 = c1.got, ticket1 = c1.ticket}
-- claim two blocked at once
!c2.take()
resume
-- claim undo refused while blocked
undo
-- claim resume after another call
!p.put()
resume 2
?Tuple{n = b.n, got1 = c1.got, got2 = c2.got, ticket2 = c2.ticket}
resume 1
!p.put()
resume 1
resume
?Tuple{n = b.n, got1 = c1.got, got2 = c2.got, ticket1 = c1.ticket}
undo
-- claim errors of resume
resume 1
resume 7
resume x
