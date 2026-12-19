---- MODULE Race ----
EXTENDS Integers
(* --algorithm Race
variables n = 0;
process Inc \in {"p1", "p2"}
variables t = 0;
begin
  Read: t := n;
  Write: n := t + 1;
end process;
end algorithm; *)
====
