---- MODULE Judge ----
\* Hand-written judge: the PlusCal assert of the counter in assert.use. LIMIT is replaced by 4
\* (the assert holds) or by 3 (it fails on the third tick). run-u3a.sh translates the algorithm
\* with pcal.trans.
EXTENDS Integers, TLC

(* --algorithm Judge {
  variable n = 0;
  {
    Tick: while (n < 3) {
      n := n + 1;
      assert n < LIMIT;
    }
  }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
