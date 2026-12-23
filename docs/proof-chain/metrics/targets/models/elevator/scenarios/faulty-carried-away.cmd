-- The doors close before p1 leaves on floor 2. Then p2 calls the elevator down, and p1 rides away from the destination.
open ../building.cmd
!insert (p1, f1) into Location
!insert (p1, f2) into Destination
!insert (p2, f2) into Location
!insert (p2, f1) into Destination
!insert (e1, f1) into ElevatorPosition
!insert (e2, f1) into ElevatorPosition
!p1.callElevator()
!up1.dispatch()
!e1.openDoors()
!e1.enter()
!e1.closeDoors()
!e1.move()
!e1.openDoors()
!e1.closeDoors()
!e1.stop()
check
!p2.callElevator()
!down2.dispatch()
!e1.openDoors()
!e1.enter()
!e1.closeDoors()
!e1.move()
check
exit
