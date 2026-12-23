# Orders of a shop

Customers of a shop open orders, fill them with products, and place, pay, and cancel them. The shop ships paid orders. The shop must never lose stock or money.

## Entities, relations, and sizes

- **Customer**, 2 objects that exist from the start. A customer has a balance. Alice starts with 3 and Bob with 2.
- **Product**, 2 objects that exist from the start. A product has a price and a stock. The book costs 1 and has a stock of 2. The lamp costs 2 and has a stock of 1.
- **Order**, created while the system runs, at most 2 in total. An order belongs to one customer. Its status is draft, placed, paid, shipped, or cancelled. An order is never destroyed.
- **Order line**, created and destroyed while the system runs. A line belongs to one order, refers to one product, and has a quantity, 1 or 2. An order has at most one line for each product.

The total of an order is the sum of quantity times price over its lines.

## What an observer sees

- Which orders exist, and the sequence of their creation. The first order and the second order are different, so that "the first is Alice's and the second is Bob's" and the reverse are two states.
- For each order, its customer, its status, and its lines with their product and quantity. The sequence in which lines were added is not visible.
- The stock of each product and the balance of each customer.

## Initial state

There is one initial state. No order exists. Stocks and balances have the values above.

## Operations

| Operation | Parameters | Permitted when | Effect |
| --- | --- | --- | --- |
| `OpenOrder` | a customer | Fewer than 2 orders exist. | A new draft order of this customer, with no line. |
| `AddLine` | an order, a product, and a quantity of 1 or 2 | The order is a draft and has no line for the product. The stock does not matter. | A new line with this product and quantity. |
| `RemoveLine` | an order and a product | The order is a draft and has a line for the product. | The line is destroyed. |
| `Place` | an order | The order is a draft and has at least one line. For each line, the stock of the product is at least the quantity. | The order is placed. The stock of each product goes down by the quantity of its line. |
| `Pay` | an order | The order is placed. The balance of its customer is at least the total. | The order is paid. The balance goes down by the total. |
| `Ship` | an order | The order is paid. | The order is shipped. |
| `Cancel` | an order | The order is a draft, placed, or paid. | The order is cancelled. It keeps its lines. If it was placed or paid, the stock of each product goes up by the quantity of its line. If it was paid, the balance of the customer goes up by the total. A draft gives nothing back. |
| `Finished` | none | Both orders exist, and each one is shipped or cancelled. | Nothing changes. This step marks the normal end, so that the end is not a blocked state. |

## Concurrency and fairness

The operations on the two orders interleave in every order.

A fairness assumption concerns only calls that change the state. Weak fairness of an operation says: if the operation stays permitted forever from some moment on, it happens again and again. Strong fairness says: if the operation is permitted again and again, even with interruptions, it happens again and again.

- Weak fairness, for each order, of the operation group `Pay`, `Ship`, or `Cancel` at a moment when that order is placed or paid. The group counts as one operation: any of the three satisfies the assumption.

## Steps, states, and counts

- One call of one operation is one atomic step. All its effects happen at once. Two steps never happen at the same time.
- An operation is permitted when all its conditions hold. A permitted call that changes nothing is still a step.
- A state is the list of facts under "What an observer sees". Two states with the same facts are one state. A model must keep no other information, such as a counter of steps or a log.
- The count of an operation is a sum over all reachable states. Each state adds the number of permitted choices of the operation's parameters, times the number of results when the effect leaves a choice open.
- A state is blocked when no operation is permitted in it. The property `NoDeadlock` says that no reachable state is blocked.

## Properties to check

In every state:

- `NoDeadlock`. No reachable state is blocked.
- `TypeOK`. Every existing order has a customer and one of the listed statuses, and quantities are 1 or 2.
- `StockNotNegative`. No stock is below 0.
- `StockAccounted`. For each product, the stock plus the quantities of that product in all placed, paid, and shipped orders equals the initial stock.
- `MoneyAccounted`. For each customer, the balance is at least 0, and the balance plus the totals of the paid and shipped orders of that customer equals the initial balance.
- `PlacedHasLine`. Every placed, paid, or shipped order has at least one line.

For every step, with the values before and after it:

- `PlaceTakesStock`. When an order goes from draft to placed, the stock of each product after the step is the stock before it minus the quantity of that product in the order.
- `LinesFrozen`. If an order exists and is not a draft before the step, its lines are the same after it.
- `ShippedStays`. An order that is shipped before the step is shipped after it.

Over time, with the fairness above:

- `PlacedIsSettled`. Whenever an order is placed, it is later shipped or cancelled.

Without the fairness assumption, `PlacedIsSettled` is violated.

## Faulty version

`Cancel` of a paid order gives the money back but does not give the stock back. `Cancel` of a placed order still does. `StockAccounted` is violated. All other properties still hold.
