---- MODULE IfLabelled ----
EXTENDS Integers
(* --algorithm IfLabelled
variables n = 0, log = 0, puts = 0;
process G = "g"
begin
  G1: log := log + 1;
      if TRUE then
  Aw:   await n > 0;
        n := n - 1;
      end if;
  G2: log := log + 10;
end process;
process P = "p"
begin
  P1: while puts < 1 do n := n + 1; puts := puts + 1; end while;
end process;
end algorithm; *)
\* BEGIN TRANSLATION (chksum(pcal) = "8353437a" /\ chksum(tla) = "116578d2")
VARIABLES pc, n, log, puts

vars == << pc, n, log, puts >>

ProcSet == {"g"} \cup {"p"}

Init == (* Global variables *)
        /\ n = 0
        /\ log = 0
        /\ puts = 0
        /\ pc = [self \in ProcSet |-> CASE self = "g" -> "G1"
                                        [] self = "p" -> "P1"]

G1 == /\ pc["g"] = "G1"
      /\ log' = log + 1
      /\ IF TRUE
            THEN /\ pc' = [pc EXCEPT !["g"] = "Aw"]
            ELSE /\ pc' = [pc EXCEPT !["g"] = "G2"]
      /\ UNCHANGED << n, puts >>

Aw == /\ pc["g"] = "Aw"
      /\ n > 0
      /\ n' = n - 1
      /\ pc' = [pc EXCEPT !["g"] = "G2"]
      /\ UNCHANGED << log, puts >>

G2 == /\ pc["g"] = "G2"
      /\ log' = log + 10
      /\ pc' = [pc EXCEPT !["g"] = "Done"]
      /\ UNCHANGED << n, puts >>

G == G1 \/ Aw \/ G2

P1 == /\ pc["p"] = "P1"
      /\ IF puts < 1
            THEN /\ n' = n + 1
                 /\ puts' = puts + 1
                 /\ pc' = [pc EXCEPT !["p"] = "P1"]
            ELSE /\ pc' = [pc EXCEPT !["p"] = "Done"]
                 /\ UNCHANGED << n, puts >>
      /\ log' = log

P == P1

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == G \/ P
           \/ Terminating

Spec == Init /\ [][Next]_vars

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION 
====
