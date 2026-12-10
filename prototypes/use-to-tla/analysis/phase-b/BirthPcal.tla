---- MODULE BirthPcal ----
\* Phase B: birth() written by hand in PlusCal, two calls, labels check and write.
\* names is the sequence of the names of the persons born, in birth order.
EXTENDS Naturals, Sequences, TLC

Names == {"Ada", "Bob"}

(* --algorithm Birth
variables names = <<>>;

process Call \in {1, 2}
variables n \in Names, free = FALSE;
begin
check:
  free := \A i \in 1..Len(names) : names[i] # n;
write:
  if free then
    names := Append(names, n);
  end if;
end process;
end algorithm; *)
\* BEGIN TRANSLATION (chksum(pcal) = "6c387d52" /\ chksum(tla) = "5e4042a2")
VARIABLES pc, names, n, free

vars == << pc, names, n, free >>

ProcSet == ({1, 2})

Init == (* Global variables *)
        /\ names = <<>>
        (* Process Call *)
        /\ n \in [{1, 2} -> Names]
        /\ free = [self \in {1, 2} |-> FALSE]
        /\ pc = [self \in ProcSet |-> "check"]

check(self) == /\ pc[self] = "check"
               /\ free' = [free EXCEPT ![self] = \A i \in 1..Len(names) : names[i] # n[self]]
               /\ pc' = [pc EXCEPT ![self] = "write"]
               /\ UNCHANGED << names, n >>

write(self) == /\ pc[self] = "write"
               /\ IF free[self]
                     THEN /\ names' = Append(names, n[self])
                     ELSE /\ TRUE
                          /\ names' = names
               /\ pc' = [pc EXCEPT ![self] = "Done"]
               /\ UNCHANGED << n, free >>

Call(self) == check(self) \/ write(self)

(* Allow infinite stuttering to prevent deadlock on termination. *)
Terminating == /\ \A self \in ProcSet: pc[self] = "Done"
               /\ UNCHANGED vars

Next == (\E self \in {1, 2}: Call(self))
           \/ Terminating

Spec == Init /\ [][Next]_vars

Termination == <>(\A self \in ProcSet: pc[self] = "Done")

\* END TRANSLATION 

NameIsUnique == \A i, j \in 1..Len(names) : i # j => names[i] # names[j]
====
