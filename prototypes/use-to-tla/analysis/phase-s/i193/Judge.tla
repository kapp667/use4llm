---- MODULE Judge ----
\* Hand-written judge for kapp667/use4llm-plugins#193: the PlusCal counter of i193/entry.use. The
\* body opens with the labelled while Top, which jumps back to Top after each turn, and Back jumps
\* back to Top once more after raising the bound k. run-193.sh translates it with pcal.trans.
EXTENDS Integers

(* --algorithm Judge {
  variables n = 0, k = 2;
  {
    Top:  while (n < k) { Inc: n := n + 1 };
    Back: if (k < 4) { k := k + 2; goto Top };
  }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
