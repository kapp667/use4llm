---- MODULE strong_fair_catches_flicker ----
EXTENDS Integers
\* fair+ is SF: W is enabled infinitely often, so it must run.
(* --algorithm strong_fair_catches_flicker {
  variables flag = FALSE;
  fair process (T = "t") { t: while (TRUE) { flag := ~flag } }
  fair+ process (W = "w") { w: await flag }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
WDone == <>(pc["w"] = "Done")
====
