!new Floor('f1')
!f1.number := 1
!new Floor('f2')
!f2.number := 2
!new Person('p1')
!new Person('p2')
!new Elevator('e1')
!e1.number := 1
!new Elevator('e2')
!e2.number := 2
!new Call('up1')
!new Call('down1')
!new Call('up2')
!new Call('down2')
!up1.direction := Direction::up
!down1.direction := Direction::down
!up2.direction := Direction::up
!down2.direction := Direction::down
!insert (up1, f1) into CallOfFloor
!insert (down1, f1) into CallOfFloor
!insert (up2, f2) into CallOfFloor
!insert (down2, f2) into CallOfFloor
!new Calling('calling1')
!new Calling('calling2')
!insert (calling1, p1) into CallingOfPerson
!insert (calling2, p2) into CallingOfPerson
!new Opening('opening1')
!insert (opening1, e1) into TaskOfElevator
!new Entering('entering1')
!insert (entering1, e1) into TaskOfElevator
!new Exiting('exiting1')
!insert (exiting1, e1) into TaskOfElevator
!new Stopping('stopping1')
!insert (stopping1, e1) into TaskOfElevator
!new Closing('closing1')
!insert (closing1, e1) into TaskOfElevator
!new Moving('moving1')
!insert (moving1, e1) into TaskOfElevator
!new Opening('opening2')
!insert (opening2, e2) into TaskOfElevator
!new Entering('entering2')
!insert (entering2, e2) into TaskOfElevator
!new Exiting('exiting2')
!insert (exiting2, e2) into TaskOfElevator
!new Stopping('stopping2')
!insert (stopping2, e2) into TaskOfElevator
!new Closing('closing2')
!insert (closing2, e2) into TaskOfElevator
!new Moving('moving2')
!insert (moving2, e2) into TaskOfElevator
