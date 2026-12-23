-- A placed order that is cancelled still gives its stock back. A paid order that is cancelled does not.
open ../start.cmd
!shop.openOrder(alice)
!Order1.addLine(book, 2)
!Order1.place()
!Order1.cancel()
check
!shop.openOrder(bob)
!Order2.addLine(book, 1)
!Order2.place()
!Order2.pay()
!Order2.cancel()
? Tuple{book = book.stock, bob = bob.balance}
check
exit
