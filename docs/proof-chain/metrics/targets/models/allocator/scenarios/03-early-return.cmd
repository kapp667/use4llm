-- The processes run it. Three newcomers join in the order c3, c2, c1. Then c1 returns
-- a resource before its request is complete, and it stays on the list for the rest.
open ../start.cmd
step c1 1 4
step c2 1 2
step c3 1 3
step allocator 22
? allocator.waitingList
step granting1 2
step granting3 3
step granting2 2
step returning3
step granting1 3
step c1 2 3
? Tuple{wanted = c1.wanted, held = c1.held, list = allocator.waitingList}
check
exit
