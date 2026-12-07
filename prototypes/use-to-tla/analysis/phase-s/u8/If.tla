---- MODULE If ----
\* Judge of run-u8.sh for if.use: PlusCal with a label right before the await in the then branch.
EXTENDS Integers
(* --algorithm If
variables n = 0, log = 0, puts = 0;
process C = "c"
begin
  S:  log := log + 1;
      if puts = 0 then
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
\* BEGIN TRANSLATION
\* END TRANSLATION
====
