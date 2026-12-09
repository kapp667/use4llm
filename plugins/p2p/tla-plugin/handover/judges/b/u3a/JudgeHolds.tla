---- MODULE JudgeHolds ----
\* Hand-written judge: the PlusCal assert of the counter in assert.use. The limit is 4.
EXTENDS Integers, TLC

(* --algorithm JudgeHolds {
  variable n = 0;
  {
    Tick: while (n < 3) {
      n := n + 1;
      assert n < 4;
    }
  }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
