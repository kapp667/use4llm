---- MODULE Goto ----
EXTENDS Integers
(* --algorithm Goto
variables n = 0;
process Inc \in {"p1"}
variables k = 0;
begin
  Start: k := 0;
  Turn: while k < 1 do
    k := k + 1;
  end while;
  n := n + 5;
  Fin: if n < 10 then goto Start end if;
  Last: n := n + 100;
end process;
end algorithm; *)
====
