-- c2 cannot overtake c1, c1 cannot ask twice, and a schedule must hold all newcomers.
open ../start.cmd
!c1.request(Set{r1, r2})
!c2.request(Set{r1})
!allocator.schedule(Sequence{c1})
c
!allocator.schedule(Sequence{c1, c2})
!allocator.allocate(c2, Set{r1})
c
!c1.request(Set{r1})
c
? c2.held
check
exit
