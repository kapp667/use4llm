---- MODULE Loop ----
\* Judge of run-u8.sh for loop.use, whose while carries the label Turn: PlusCal in which the call
\* runs through an await that holds. Each turn of the while is a step from Turn, as the label
\* says. When n > 0 the turn takes an item in that step; otherwise the call stops at Aw, the
\* await, and Aw takes the item once n > 0. A call never stops before an await that holds.
EXTENDS Integers
(* --algorithm Loop
variables n = 0, got = 0, puts = 0, started = 0;
process C = "c"
begin
  S:    started := 1;
  Turn: while got < 2 do
          if n > 0 then n := n - 1; got := got + 1;
          else goto Aw;
          end if;
        end while;
        goto Done;
  Aw:   await n > 0;
        n := n - 1;
        got := got + 1;
        goto Turn;
end process;
process P = "p"
begin
  P1: while puts < 3 do n := n + 1; puts := puts + 1; end while;
end process;
end algorithm; *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
