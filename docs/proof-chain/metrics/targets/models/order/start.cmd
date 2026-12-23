constants MaxOrders = 2
!new Shop('shop')
!new Customer('alice')
!alice.initialBalance := 3
!alice.balance := 3
!new Customer('bob')
!bob.initialBalance := 2
!bob.balance := 2
!new Product('book')
!book.price := 1
!book.initialStock := 2
!book.stock := 2
!new Product('lamp')
!lamp.price := 2
!lamp.initialStock := 1
!lamp.stock := 1
!insert (shop, alice) into CustomerOfShop
!insert (shop, bob) into CustomerOfShop
!insert (shop, book) into Catalogue
!insert (shop, lamp) into Catalogue
