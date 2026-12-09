---- MODULE Judge ----
\* The hand-written judge of unit S4: the PlusCal algorithm below has a macro and the call that
\* s4.use makes. In PlusCal a label is one step: the loop label L holds the whole body, so the
\* macro and the assignment after it run in one step, as the generated spec runs the inlined call.
\* The first branch stands for the step new of the model, which makes its one object. The
\* assignment of k holds the value USE computes after the call (n + m = 3), because a macro
\* reads the state at the start of the step.
EXTENDS Integers, TLC

(* --algorithm Judge
variables made = FALSE, n = 0, m = 0, k = 0;

macro helper(a, b) begin
  n := a;
  m := b;
end macro;

begin
L: while TRUE do
  either
    await ~made;
    made := TRUE;
  or
    await made;
    helper(1, 2);
    k := 3;
  end either;
end while;
end algorithm *)

Inv == k = 0 \/ (n = 1 /\ m = 2 /\ k = 3)
ViewNMK == <<made, n, m, k>>
====
