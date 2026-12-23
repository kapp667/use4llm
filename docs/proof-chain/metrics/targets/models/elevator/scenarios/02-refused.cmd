-- The doors stay open for a group that waits, and an elevator does not leave with open doors or pass its own button.
open ../start.cmd
check
!e1.openDoors()
c
!p1.callElevator()
!p1.callElevator()
c
!up1.dispatch()
!e1.openDoors()
!e1.closeDoors()
c
!e1.enter()
!e1.move()
c
!e1.closeDoors()
!e1.move()
!e1.move()
c
!e1.openDoors()
!e1.closeDoors()
c
check
exit
