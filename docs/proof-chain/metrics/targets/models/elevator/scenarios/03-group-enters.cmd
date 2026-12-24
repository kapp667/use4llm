-- Another initial state: both persons on floor 1, both elevators on floor 2. The processes run it.
-- Both elevators are at the same distance, so e1 comes. p2 calls while the doors are open, so no call
-- becomes active. Both enter in one step, and both leave in one step.
open ../building.cmd
!insert (p1, f1) into Location
!insert (p1, f1) into Destination
!insert (p2, f1) into Location
!insert (p2, f2) into Destination
!insert (e1, f2) into ElevatorPosition
!insert (e2, f2) into ElevatorPosition
check
step calling1
step p1 2
step calling1
step up1
? Tuple{at1 = e1.floor, at2 = e2.floor, active = up1.active}
step opening1
step calling2
? Tuple{active = up1.active, waits = p2.waiting}
step entering1
? e1.occupants
step closing1
step moving1
check
step opening1
step exiting1
? Tuple{inside = e1.occupants, there = f2.occupants}
check
exit
