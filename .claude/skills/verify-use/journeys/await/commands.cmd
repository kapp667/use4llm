!create b : Buffer
!b.n := 0
!create p : Producer
!p.buf := b
!create c : Consumer
!c.buf := b
!c.got := 0
!c.ticket := 0
!c.take()
?Tuple{n = b.n, got = c.got, ticket = c.ticket}
resume
resume 1
?Tuple{n = b.n, got = c.got, ticket = c.ticket}
undo
?Tuple{n = b.n, got = c.got, ticket = c.ticket}
!p.put()
?Tuple{n = b.n, got = c.got, ticket = c.ticket}
resume 1
?Tuple{n = b.n, got = c.got, ticket = c.ticket}
resume
resume 1
!await b.n > 0
!begin await b.n > 0 end
?Tuple{n = b.n, got = c.got, ticket = c.ticket}
exit
