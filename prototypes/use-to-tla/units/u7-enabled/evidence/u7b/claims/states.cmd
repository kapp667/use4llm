!create l : Lock
!l.setup()
?Tuple{w1 = W1.oclIsEnabled(), w2 = W2.oclIsEnabled(), n = l.n, free = l.free}
step W1
?Tuple{w1 = W1.oclIsEnabled(), w2 = W2.oclIsEnabled(), n = l.n, free = l.free}
step W1 1 3
?Tuple{w1 = W1.oclIsEnabled(), w2 = W2.oclIsEnabled(), n = l.n, free = l.free}
reset
!create l : Lock
!l.setup()
step W2
?Tuple{w1 = W1.oclIsEnabled(), w2 = W2.oclIsEnabled(), n = l.n, free = l.free}
step W2 1 3
?Tuple{w1 = W1.oclIsEnabled(), w2 = W2.oclIsEnabled(), n = l.n, free = l.free}
exit
