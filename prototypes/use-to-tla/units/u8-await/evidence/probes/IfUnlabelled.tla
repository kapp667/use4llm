---- MODULE IfUnlabelled ----
EXTENDS Integers
(* --algorithm IfUnlabelled
variables n = 0, log = 0, puts = 0;
process G = "g"
begin
  G1: log := log + 1;
      if TRUE then
        await n > 0;
        n := n - 1;
      end if;
  G2: log := log + 10;
end process;
process P = "p"
begin
  P1: while puts < 1 do n := n + 1; puts := puts + 1; end while;
end process;
end algorithm; *)
\* BEGIN TRANSLATION (chksum(pcal) = "ee2ed40a" /\ chksum(tla) = "d58127db")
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
            THEN /\ n > 0
                 /\ n' = n - 1
            ELSE /\ TRUE
                 /\ n' = n
      /\ pc' = [pc EXCEPT !["g"] = "G2"]
      /\ puts' = puts

G2 == /\ pc["g"] = "G2"
      /\ log' = log + 10
      /\ pc' = [pc EXCEPT !["g"] = "Done"]
      /\ UNCHANGED << n, puts >>

G == G1 \/ G2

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
