---- MODULE Proc ----
EXTENDS Integers, Sequences
(* --algorithm Proc
variables free = TRUE, n = 0;
procedure acquire()
begin
  Acq: await free;
       free := FALSE;
       return;
end procedure;
procedure add(k)
variables t = 0;
begin
  Read: t := n;
  Write: n := t + k;
         return;
end procedure;
procedure release()
begin
  Rel: free := TRUE;
       return;
end procedure;
process Inc \in {"p1", "p2"}
begin
  Start: call acquire();
  Crit: call add(1);
  Leave: call release();
end process;
end algorithm; *)
====
