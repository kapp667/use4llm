read setup.cmd
?Tuple{n = b.n, got1 = c1.got, got2 = c2.got}
!c1.take()
?Tuple{n = b.n, got1 = c1.got, got2 = c2.got}
!c2.take()
?Tuple{n = b.n, got1 = c1.got, got2 = c2.got}
!p.put()
?Tuple{n = b.n, got1 = c1.got, got2 = c2.got}
resume 2
?Tuple{n = b.n, got1 = c1.got, got2 = c2.got}
resume 1
!p.put()
?Tuple{n = b.n, got1 = c1.got, got2 = c2.got}
resume 1
?Tuple{n = b.n, got1 = c1.got, got2 = c2.got}
resume
write
exit
