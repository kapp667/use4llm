?Set{1..16}->powerset()->size()
?Set{1..17}->powerset()->size()
!create i1 : Item
!set i1.powerset := Set{1..17}->powerset()->size()
?i1.powerset
check
