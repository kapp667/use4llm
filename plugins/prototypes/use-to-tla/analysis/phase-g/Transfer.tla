---- MODULE Transfer ----
\* Phase G, unit G1: the locked transfer, written by hand in PlusCal from the informal design.
\* Two callers keep transferring 1 or -1 from a to b; each takes the lock at entry.
EXTENDS Integers

(* --algorithm Transfer
variables a = 1, b = 1, holders = 0;

fair process caller \in {1, 2}
variables amount = 0, t = 0;
begin
Entry:
  while TRUE do
    with x \in {-1, 1} do
      await holders = 0 /\ a >= x /\ b >= -x;
      amount := x;
      holders := holders + 1;
      t := a;
    end with;
Debit:
    a := t - amount;
Credit:
    b := b + amount;
Release:
    holders := holders - 1;
  end while;
end process;
end algorithm; *)
\* BEGIN TRANSLATION
\* END TRANSLATION

UnfairSpec == Init /\ [][Next]_vars
Total == (\A i \in {1, 2} : pc[i] = "Entry") => a + b = 2
AtMostOne == holders <= 1
BusyLeadsToIdle == holders > 0 ~> holders = 0
====
