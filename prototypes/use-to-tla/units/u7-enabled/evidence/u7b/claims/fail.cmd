!create l : Lock
!l.setup()
step W1
step W1 1 3
?W1.oclIsEnabled()
?Tuple{w1 = W1.oclIsEnabled(), w2 = W2.oclIsEnabled()}
check
!l.n := 4
?W1.oclIsEnabled()
step
?l.n
undo
?l.n
step W1
step
write
exit
