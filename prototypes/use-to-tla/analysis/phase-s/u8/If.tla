---- MODULE If ----
\* Judge of run-u8.sh for if.use: PlusCal in which the call runs through the await in the then
\* branch when it holds, in the step that starts the call, and stops at Aw only when it is false.
\* PlusCal assigns a variable once per step, so S adds 1 + 10 to log at once where the call ends.
EXTENDS Integers
(* --algorithm If
variables n = 0, log = 0, puts = 0;
process C = "c"
begin
  S:  if puts = 0 then
        if n > 0 then n := n - 1; log := log + 1 + 10; goto Done;
        else log := log + 1; goto Aw;
        end if;
      else log := log + 1 + 10; goto Done;
      end if;
  Aw: await n > 0;
      n := n - 1;
      log := log + 10;
end process;
process P = "p"
begin
  P1: while puts < 1 do n := n + 1; puts := puts + 1; end while;
end process;
end algorithm; *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
