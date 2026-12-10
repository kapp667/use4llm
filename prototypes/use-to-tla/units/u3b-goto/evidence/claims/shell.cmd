!create c : C
!c.n := 0
!goto L
!begin label L: c.n := c.n + 1; goto L end
?c.n
