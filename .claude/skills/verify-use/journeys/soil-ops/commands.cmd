!a := new Account
!a.balance := 10
!a.deposit(5)
?a.balance
!a.deposit(0)
?a.balance
c
?a.balance
!openter a withdraw(3)
info opstack
!a.balance := 12
!self.balance := 12
!opexit
info opstack
?a.balance
!openter a withdraw(30)
!self.balance := 0
!opexit
info opstack
?a.balance
!openter a withdraw(2)
!self.balance := 0
!opexit
info opstack
?a.balance
exit
