?Set{1,2}->powerset()
!create i1 : Item
!create i2 : Item
!set i1.powerset := 3
?i1.powerset
?i1.powerset()
?Set{i1,i2}->collect(x | x.powerset())
