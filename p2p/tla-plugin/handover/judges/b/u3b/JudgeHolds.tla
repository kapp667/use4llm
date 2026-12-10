---- MODULE JudgeHolds ----
\* Hand-written judge: the PlusCal goto counter of u3b/goto.use. A backward goto loops until n is
\* 3, a forward goto skips n := 9. The limit is 4.
EXTENDS Integers, TLC

(* --algorithm JudgeHolds {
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

Below == n <= 4 - 1
====
