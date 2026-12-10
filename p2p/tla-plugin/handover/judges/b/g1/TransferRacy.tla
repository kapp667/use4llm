---- MODULE TransferRacy ----
\* Phase G, unit G1: the transfer of Transfer.tla without the lock, written by hand in PlusCal.
EXTENDS Integers

(* --algorithm TransferRacy
variables a = 1, b = 1;

fair process caller \in {1, 2}
variables amount = 0, t = 0;
begin
Entry:
  while TRUE do
    with x \in {-1, 1} do
      await a >= x /\ b >= -x;
      amount := x;
      t := a;
    end with;
Debit:
    a := t - amount;
Credit:
    b := b + amount;
  end while;
end process;
end algorithm; *)
\* BEGIN TRANSLATION
\* END TRANSLATION

Total == (\A i \in {1, 2} : pc[i] = "Entry") => a + b = 2
====
