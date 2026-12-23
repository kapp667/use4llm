-- Alice buys a lamp and a book, Bob buys a book. Both orders are paid and shipped.
open ../start.cmd
check
!shop.openOrder(alice)
!Order1.addLine(lamp, 1)
!Order1.addLine(book, 2)
!Order1.removeLine(book)
!Order1.addLine(book, 1)
!Order1.place()
!shop.openOrder(bob)
!Order2.addLine(book, 1)
!Order2.place()
check
!Order1.pay()
!Order2.pay()
!Order1.ship()
!Order2.ship()
!shop.finished()
? Tuple{book = book.stock, lamp = lamp.stock, alice = alice.balance, bob = bob.balance}
? shop.orders->collect(o | Tuple{c = o.customer, s = o.status})
check
exit
