---- MODULE Judge ----
\* Hand-written judge: the PlusCal goto counter of u3b/goto.use. A backward goto loops until n is
\* 3, a forward goto skips n := 9. LIMIT is replaced by 4 (Below holds) or by 3 (Below fails on
\* the third turn). run-u3b.sh translates the algorithm with pcal.trans.
EXTENDS Integers, TLC

(* --algorithm Judge {
  variable n = 0;
  {
    Start: n := 0;
    Loop: n := n + 1;
          if (n < 3) { goto Loop };
    Jump: goto Fin;
    Dead: n := 9;
    Fin:  skip;
  }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION

Below == n <= LIMIT - 1
====
