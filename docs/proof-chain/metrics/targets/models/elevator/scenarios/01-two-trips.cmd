-- p1 rides up in e1 while p2 rides down in e2.
open ../start.cmd
check
!p1.callElevator()
!p2.callElevator()
check
!up1.dispatch()
!down2.dispatch()
!e1.openDoors()
? Call.allInstances()->select(active)
!e1.enter()
!e2.openDoors()
!e2.enter()
!e1.closeDoors()
!e2.closeDoors()
? Tuple{b1 = e1.buttons, b2 = e2.buttons}
!e1.move()
!e2.move()
check
!e1.openDoors()
!e1.exit()
!e1.closeDoors()
!e1.stop()
!e2.openDoors()
!e2.exit()
!e2.closeDoors()
!e2.stop()
? Sequence{p1, p2}->collect(p | Tuple{at = p.floor(), waits = p.waiting})
? Sequence{e1, e2}->collect(direction)
check
exit
