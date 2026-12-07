---- MODULE Loop ----
\* Judge of run-u8.sh for loop.use: PlusCal with a label right before the await in the while body.
EXTENDS Integers
(* --algorithm Loop
variables n = 0, got = 0, puts = 0, started = 0;
process C = "c"
begin
  S:  started := 1;
  C1: while got < 2 do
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
\* BEGIN TRANSLATION
\* END TRANSLATION
====
