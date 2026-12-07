---- MODULE Locked ----
EXTENDS Integers
(* --algorithm Locked
variables n = 0, free = TRUE;
process Inc \in {"p1", "p2"}
variables t = 0;
begin
  Acq: await free; free := FALSE;
  Read: t := n;
  Write: n := t + 1;
  Rel: free := TRUE;
end process;
end algorithm; *)
====
