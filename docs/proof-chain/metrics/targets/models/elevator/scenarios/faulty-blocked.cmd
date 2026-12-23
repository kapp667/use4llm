-- Each elevator keeps one person inside on floor 2. Nobody can call, and nothing can move.
open ../building.cmd
!insert (p1, f1) into Location
!insert (p1, f2) into Destination
!insert (p2, f1) into Location
!insert (p2, f2) into Destination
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
!p2.callElevator()
!up1.dispatch()
!e2.openDoors()
!e2.enter()
!e2.closeDoors()
!e2.move()
!e2.openDoors()
!e2.closeDoors()
check
!e2.stop()
check
exit
