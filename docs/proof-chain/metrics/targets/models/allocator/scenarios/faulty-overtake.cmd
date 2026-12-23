-- c2 takes r1 although c1 is earlier on the list and wants it.
open ../start.cmd
!c1.request(Set{r1, r2})
!c2.request(Set{r1, r2})
!allocator.schedule(Sequence{c1, c2})
check
!allocator.allocate(c2, Set{r1})
check
exit
