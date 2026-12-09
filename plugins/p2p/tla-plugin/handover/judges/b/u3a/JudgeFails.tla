---- MODULE JudgeFails ----
\* Hand-written judge: the PlusCal assert of the counter in assert.use. The limit is 3.
EXTENDS Integers, TLC

(* --algorithm JudgeFails {
  variable n = 0;
  {
    Tick: while (n < 3) {
      n := n + 1;
      assert n < 3;
    }
  }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
