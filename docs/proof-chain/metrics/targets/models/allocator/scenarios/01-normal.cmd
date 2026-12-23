-- Two clients want r1. The one that is earlier on the list gets it first, and both return what they got.
open ../start.cmd
check
!c1.request(Set{r1, r2})
!c2.request(Set{r1})
!allocator.schedule(Sequence{c1, c2})
? allocator.waitingList
!allocator.allocate(c1, Set{r1})
check
!allocator.allocate(c1, Set{r2})
? Tuple{wanted = c1.wanted, held = c1.held, list = allocator.waitingList}
!c1.return(Set{r1, r2})
!allocator.allocate(c2, Set{r1})
? Tuple{held1 = c1.held, held2 = c2.held, list = allocator.waitingList}
!c2.return(Set{r1})
check
exit
