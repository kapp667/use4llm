?N
?1 + 1
!create b : Account
check
constants N = 3, Names = Set{'a', 'b'}, Debug = false
?N + 1
?Names
!create a : Account
!a.balance := 0
!a.deposit(2)
?a.balance
!a.deposit(2)
?a.balance
?a.limit()
?a.shadow(7)
?let N = 9 in N
check
!a.balance := 10
check
constants N = 4, Names = Set{}, Debug = true
!N := 8
?N
!a.deposit(5)
