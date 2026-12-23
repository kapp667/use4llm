-- An empty order, a product out of stock, a balance too low, a third order and a shipped order are refused.
open ../start.cmd
!shop.openOrder(alice)
!Order1.place()
c
!Order1.addLine(lamp, 1)
!Order1.addLine(lamp, 1)
c
!Order1.place()
!shop.openOrder(bob)
!Order2.addLine(lamp, 1)
!Order2.place()
c
!Order1.pay()
!Order1.ship()
!Order1.cancel()
c
!shop.openOrder(bob)
c
!shop.finished()
c
? Tuple{lamp = lamp.stock, alice = alice.balance}
check
exit
