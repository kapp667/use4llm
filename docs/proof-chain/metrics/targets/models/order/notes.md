# What the order model does not state directly

## Not stated

- **`PlacedIsSettled`.** The USE grammar has no temporal operator.

## Stated indirectly

- **`LinesFrozen` and `ShippedStays`.** They are about every step, and USE has no constraint over a pair of states outside an operation. The model repeats both as postconditions of all eight operations. An operation that somebody adds later escapes them until it has the same postconditions.
- **`PlaceTakesStock`.** It is a postcondition of `place` only, because no other operation makes an order placed.
- **The initial stock and the initial balance.** `StockAccounted` and `MoneyAccounted` need them in every state, and an invariant cannot read the first state. `initialStock` and `initialBalance` keep them. No operation changes them, so they add no states.
- **Fairness of the group `Pay`, `Ship`, `Cancel`.** `Order::settle` is the fair process, with the three operations as its choices. It holds `cancel` only for a placed or paid order. The process of the customer holds the cancellation of a draft, which has no fairness.
- **The sequence of creation.** The end `orders` of the association `OrderBook` is ordered.
- **"At most one line for each product".** `OrderLine` is an association class between `Order` and `Product`, and USE permits one link for each pair.
- **`Shop`.** The class is not in the list of entities. It holds the ordered orders and the operations that belong to no order.
- **The limit of two orders.** It is the constant `MaxOrders`. The numbers of customers and products come from `start.cmd` only.
