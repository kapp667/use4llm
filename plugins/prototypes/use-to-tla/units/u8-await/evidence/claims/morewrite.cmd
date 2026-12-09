read setup.cmd
-- two awaits in one body, and goto back to a labelled await
!c1.twice()
!p.put()
resume 1
?Tuple{n = b.n, got1 = c1.got}
!p.put()
resume 1
?Tuple{n = b.n, got1 = c1.got}
!c2.loop()
!p.put()
resume 2
!p.put()
resume 2
?Tuple{n = b.n, got2 = c2.got}
-- runtime errors
!c1.undef()
?b.u
!c1.outer()
!begin c1.twice() end
resume
?Tuple{n = b.n, got1 = c1.got}
-- failure after resume: segment undone, call discarded
!c1.bad()
!p.put()
resume 3
?Tuple{n = b.n, got1 = c1.got}
resume
-- await outside an operation body
!await b.n > 0
!begin await b.n > 0 end
-- postcondition after resume: @pre is the state at the first entry
!b.n := 0
!c1.badPost()
!p.put()
resume 4
c
?Tuple{n = b.n, got1 = c1.got}
resume
write morewritten.soil
?Tuple{n = b.n, got1 = c1.got, got2 = c2.got}
resume
exit
