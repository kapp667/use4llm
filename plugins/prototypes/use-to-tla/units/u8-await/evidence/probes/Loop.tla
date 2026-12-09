---- MODULE Loop ----
EXTENDS Integers
(* --algorithm Loop
variables n = 0, got = 0, puts = 0;
process C = "c"
begin
  C1: while TRUE do
  Aw:   await n > 0;
        n := n - 1;
        got := got + 1;
      end while;
end process;
process P = "p"
begin
  P1: while puts < 3 do n := n + 1; puts := puts + 1; end while;
end process;
end algorithm; *)
\* BEGIN TRANSLATION (chksum(pcal) = "5731a129" /\ chksum(tla) = "58561358")
VARIABLES pc, n, got, puts

vars == << pc, n, got, puts >>

ProcSet == {"c"} \cup {"p"}

Init == (* Global variables *)
        /\ n = 0
        /\ got = 0
        /\ puts = 0
        /\ pc = [self \in ProcSet |-> CASE self = "c" -> "C1"
                                        [] self = "p" -> "P1"]

C1 == /\ pc["c"] = "C1"
      /\ pc' = [pc EXCEPT !["c"] = "Aw"]
      /\ UNCHANGED << n, got, puts >>

Aw == /\ pc["c"] = "Aw"
      /\ n > 0
      /\ n' = n - 1
      /\ got' = got + 1
      /\ pc' = [pc EXCEPT !["c"] = "C1"]
      /\ puts' = puts

C == C1 \/ Aw

P1 == /\ pc["p"] = "P1"
      /\ IF puts < 3
            THEN /\ n' = n + 1
                 /\ puts' = puts + 1
                 /\ pc' = [pc EXCEPT !["p"] = "P1"]
            ELSE /\ pc' = [pc EXCEPT !["p"] = "Done"]
                 /\ UNCHANGED << n, puts >>
      /\ got' = got

P == P1

Next == C \/ P

Spec == Init /\ [][Next]_vars

\* END TRANSLATION 
====
