---- MODULE Busy ----
\* Judge of run-u8.sh for busy.use: busy := true; await true; busy := false runs in one step,
\* as USE runs through an await that holds, so no state has busy true and Idle holds. PlusCal
\* assigns a variable once per step, so S writes the net effect of the step on busy.
EXTENDS Integers
(* --algorithm Busy
variables busy = FALSE;
process C = "c"
begin
  S:  if TRUE then busy := FALSE; goto Done;
      else busy := TRUE; goto Aw;
      end if;
  Aw: await TRUE;
      busy := FALSE;
end process;
end algorithm; *)
\* BEGIN TRANSLATION
\* END TRANSLATION
Idle == ~busy
====
