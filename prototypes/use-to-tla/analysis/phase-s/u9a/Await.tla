---- MODULE Await ----
EXTENDS Integers
(* --algorithm Await
variables n = 0, free = FALSE;
process Inc \in {"p1"}
begin
  A: n := 1;
  W: await free;
  n := 2;
end process;
end algorithm; *)
====
