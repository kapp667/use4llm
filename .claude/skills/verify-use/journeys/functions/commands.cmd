? Set{1, 2}->functions(Set{'a', 'b'})
? Set{1, 2}->functions(Set{'a', 'b'})->size()
? Set{1, 2}->functions(Set{'a', 'b'})->exists(f | f->get(1) <> f->get(2))
? Set{1, 2}->functions(Set{'a', 'b'})->forAll(f | f->keys() = Set{1, 2})
? Set{1, 2}->functions(Set{'a', 'b'})->exists(f : Map(Integer, String) | f = Map{1 |-> 'a', 2 |-> 'b'})
? Set{1, 2}->functions(Set{'a', 'b'})->exists(f | f = Map{1 |-> 'a'})
? Set{1, 2}->functions(Set{'a', 'b'})->forAll(f | f->get(1) = 'a')
? Set{1}->excluding(1)->functions(Set{'a'})
? Set{1, 2}->functions(Set{'a'}->excluding('a'))
? Set{1}->excluding(1)->functions(Set{'a'}->excluding('a'))
? Set{1, 2}->functions(Set{1..256})->size()
? Set{1, 2}->functions(Set{1..257})->size()
? Set{1, null}->functions(Set{'a'})
? Set{1}->functions(Set{'a', null})
? Set{1}->functions(3)
? Bag{1}->functions(Set{'a'})
? Set{1}->functions(Sequence{'a'})
? Set{1, 2}->powerset()->size()
? Map{1 |-> 'a'}->get(1)
!create s : Sys
!s.pc := Map{1 |-> 'a', 2 |-> 'b'}
? Set{1, 2}->functions(Set{'a', 'b'})->includes(s.pc)
!s.pc := Map{1 |-> 'a'}
? Set{1, 2}->functions(Set{'a', 'b'})->includes(s.pc)
?'command file continues'
exit
