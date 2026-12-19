---- MODULE weak_fair_misses_flicker ----
EXTENDS Integers
\* fair is WF: W is enabled only every other state, so it may never run.
(* --algorithm weak_fair_misses_flicker {
  variables flag = FALSE;
  fair process (T = "t") { t: while (TRUE) { flag := ~flag } }
  fair process (W = "w") { w: await flag }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
WDone == <>(pc["w"] = "Done")
====
