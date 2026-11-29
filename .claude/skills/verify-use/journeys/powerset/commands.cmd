?Set{}->powerset()
?Set{1,2}->powerset()
?Set{1,2,3}->powerset()->size()
?Set{1,2}->powerset()->includes(Set{1})
?Set{1,2}->powerset()->includes(Set{3})
?Set{1,2}->powerset()->exists(s | s->size() = 2)
?Set{1,2}->powerset()->forAll(s | s->includesAll(Set{1}))
?Set{1,2,3}->powerset()->select(s | s->size() = 2)
?Bag{1,2}->powerset()
?Sequence{1,2}->powerset()
?Bag{1,1,2}->asSet()->powerset()
?oclUndefined(Set(Integer))->powerset()
?Set{1..16}->powerset()->size()
?Set{1..17}->powerset()->size()
!new Item('i1')
!new Item('i2')
?Set{i1,i2}->powerset()
?Item.allInstances()->powerset()->exists(s | s->size() = 2 and s->forAll(x | x.powerset() = 7))
!i1.powerset := 3
?i1.powerset
?i1.powerset()
!i1.powerset := Set{1..17}->powerset()->size()
?i1.powerset
?'command file continues'
exit
