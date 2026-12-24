---- MODULE reference ----
\* Independent reference for ../../../models/order/requirements.md.
EXTENDS Integers, FiniteSets

Customers == {"alice", "bob"}
Products  == {"book", "lamp"}
Orders    == 1..2
Quantities == 1..2
InitialStock   == [book |-> 2, lamp |-> 1]
Price          == [book |-> 1, lamp |-> 2]
InitialBalance == [alice |-> 3, bob |-> 2]

VARIABLES status, owner, qty, stock, balance
vars == <<status, owner, qty, stock, balance>>

RECURSIVE Sum(_, _)
Sum(f, S) == IF S = {} THEN 0
             ELSE LET e == CHOOSE e \in S : TRUE IN f[e] + Sum(f, S \ {e})

Lines(o) == {p \in Products : qty[o][p] > 0}       \* qty 0 means no line
Total(o) == Sum([p \in Products |-> qty[o][p] * Price[p]], Products)
Exists(o) == status[o] # "none"

Init ==
  /\ status = [o \in Orders |-> "none"]
  /\ owner = [o \in Orders |-> "nobody"]
  /\ qty = [o \in Orders |-> [p \in Products |-> 0]]
  /\ stock = InitialStock
  /\ balance = InitialBalance

OpenOrder(c, o) ==
  /\ ~Exists(o) /\ \A n \in Orders : n < o => Exists(n)
  /\ status' = [status EXCEPT ![o] = "draft"]
  /\ owner' = [owner EXCEPT ![o] = c]
  /\ UNCHANGED <<qty, stock, balance>>

AddLine(o, p, n) ==
  /\ status[o] = "draft" /\ qty[o][p] = 0
  /\ qty' = [qty EXCEPT ![o][p] = n]
  /\ UNCHANGED <<status, owner, stock, balance>>

RemoveLine(o, p) ==
  /\ status[o] = "draft" /\ qty[o][p] > 0
  /\ qty' = [qty EXCEPT ![o][p] = 0]
  /\ UNCHANGED <<status, owner, stock, balance>>

Place(o) ==
  /\ status[o] = "draft" /\ Lines(o) # {}
  /\ \A p \in Lines(o) : stock[p] >= qty[o][p]
  /\ status' = [status EXCEPT ![o] = "placed"]
  /\ stock' = [p \in Products |-> stock[p] - qty[o][p]]
  /\ UNCHANGED <<owner, qty, balance>>

Pay(o) ==
  /\ status[o] = "placed" /\ balance[owner[o]] >= Total(o)
  /\ status' = [status EXCEPT ![o] = "paid"]
  /\ balance' = [balance EXCEPT ![owner[o]] = @ - Total(o)]
  /\ UNCHANGED <<owner, qty, stock>>

Ship(o) ==
  /\ status[o] = "paid"
  /\ status' = [status EXCEPT ![o] = "shipped"]
  /\ UNCHANGED <<owner, qty, stock, balance>>

Cancel(o) ==
  /\ status[o] \in {"draft", "placed", "paid"}
  /\ status' = [status EXCEPT ![o] = "cancelled"]
  /\ stock' = IF status[o] = "placed" \/ status[o] = "paid"
              THEN [p \in Products |-> stock[p] + qty[o][p]] ELSE stock
  /\ balance' = IF status[o] = "paid"
                THEN [balance EXCEPT ![owner[o]] = @ + Total(o)] ELSE balance
  /\ UNCHANGED <<owner, qty>>

Finished ==
  /\ \A o \in Orders : status[o] \in {"shipped", "cancelled"}
  /\ UNCHANGED vars

Next ==
  \/ \E c \in Customers, o \in Orders : OpenOrder(c, o)
  \/ \E o \in Orders, p \in Products, n \in Quantities : AddLine(o, p, n)
  \/ \E o \in Orders, p \in Products : RemoveLine(o, p)
  \/ \E o \in Orders : Place(o)
  \/ \E o \in Orders : Pay(o)
  \/ \E o \in Orders : Ship(o)
  \/ \E o \in Orders : Cancel(o)
  \/ Finished

Settle(o) == status[o] \in {"placed", "paid"} /\ (Pay(o) \/ Ship(o) \/ Cancel(o))
Unfair == Init /\ [][Next]_vars
Spec == Unfair /\ \A o \in Orders : WF_vars(Settle(o))

TypeOK ==
  /\ status \in [Orders -> {"none", "draft", "placed", "paid", "shipped", "cancelled"}]
  /\ owner \in [Orders -> Customers \cup {"nobody"}]
  /\ \A o \in Orders : Exists(o) <=> owner[o] \in Customers
  /\ qty \in [Orders -> [Products -> 0..2]]
StockNotNegative == \A p \in Products : stock[p] >= 0
StockAccounted ==
  \A p \in Products :
    stock[p] + Sum([o \in Orders |-> IF status[o] \in {"placed", "paid", "shipped"}
                                     THEN qty[o][p] ELSE 0], Orders) = InitialStock[p]
MoneyAccounted ==
  \A c \in Customers :
    /\ balance[c] >= 0
    /\ balance[c] + Sum([o \in Orders |-> IF owner[o] = c /\ status[o] \in {"paid", "shipped"}
                                          THEN Total(o) ELSE 0], Orders) = InitialBalance[c]
PlacedHasLine ==
  \A o \in Orders : status[o] \in {"placed", "paid", "shipped"} => Lines(o) # {}
PlaceTakesStock ==
  [][\A o \in Orders : (status[o] = "draft" /\ status'[o] = "placed") =>
        \A p \in Products : stock'[p] = stock[p] - qty[o][p]]_vars
LinesFrozen ==
  [][\A o \in Orders : status[o] \notin {"none", "draft"} => qty'[o] = qty[o]]_vars
ShippedStays ==
  [][\A o \in Orders : status[o] = "shipped" => status'[o] = "shipped"]_vars
PlacedIsSettled ==
  \A o \in Orders : (status[o] = "placed") ~> (status[o] \in {"shipped", "cancelled"})
====
