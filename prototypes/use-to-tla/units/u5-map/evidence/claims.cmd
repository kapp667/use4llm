? Map{1 |-> 'a'}
? Map{2 |-> 'b', 1 |-> 'a'}
? Map{1 |-> 'a'}->put(2, 'b')
? Map{1 |-> 'a'}->put(1, 'z')
? Map{1 |-> 'a'}->get(1)
? Map{1 |-> 'a'}->get(3)
? Map{1 |-> 'a', 2 |-> 'b'}->keys()
? Map{1 |-> 'a', 2 |-> 'b'} = Map{2 |-> 'b', 1 |-> 'a'}
? Map{1 |-> 'a'} = Map{1 |-> 'b'}
? Map{1 |-> 'a', 1 |-> 'b'}
? Map{1 |-> null}
? Map{1 |-> 'a'}->get('x')
? Map{1 |-> 'a'}->put(1, 2)
? Map{}
? Map{p in Set{1} | 0}
? Set{1, 2}
? Tuple{a = 1}
!create s : Sys
? s.pc
!s.pc := Map{1 |-> 'a'}
!s.step(2, 'b')
!s.step(1, 'z')
? s.pc
? s.pc->get(2)
!s.pc := Map{'x' |-> 'a'}
? s.pc
