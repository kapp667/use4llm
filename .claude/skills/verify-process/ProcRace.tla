---- MODULE ProcRace ----
EXTENDS Integers, Sequences
(* --algorithm ProcRace
variables n = 0;
procedure add(k)
variables t = 0;
begin
  Read: t := n;
  Write: n := t + k;
         return;
end procedure;
process Inc \in {"p1", "p2"}
begin
  Start: call add(1);
end process;
end algorithm; *)
====
