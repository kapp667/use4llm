!create c : C
!c.skip()
?c.n
!c.n := 7
!c.count()
?c.n
!c.nested()
?c.n
!c.intoBranch()
?c.n
!c.intoWhile()
?c.n
!c.skipVar()
?c.n
!c.goto := c.goto(41)
?c.goto
!goto := 3
?goto
!goto L
!begin label L: c.n := c.n + 1; goto L end
?c.n
exit
