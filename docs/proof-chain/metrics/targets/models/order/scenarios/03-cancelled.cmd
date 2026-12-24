-- The processes run it. Bob places an order that he cannot pay. It is cancelled, and so is an order of
-- Alice that is already paid. All stock and money come back, and the orders keep their lines.
open ../start.cmd
step bob 1
step bob 2 1 1 2
step bob 2 1 2 1
step bob 4 1
step alice 1
? Tuple{total = Order1.total(), book = book.stock, lamp = lamp.stock}
step Order1 1
check
step Order1 3
step alice 2 1 1 2
step alice 4 1
step Order2 1
? alice.balance
check
step Order2 3
? Tuple{book = book.stock, lamp = lamp.stock, alice = alice.balance, bob = bob.balance}
? Order2.orderLine->collect(quantity)
step shop
check
exit
