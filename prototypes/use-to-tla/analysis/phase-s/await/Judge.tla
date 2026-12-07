---- MODULE Judge ----
\* Hand-written judge: the PlusCal producer and consumers of await/toy.use. The producer adds an
\* item when the buffer is empty; each consumer counts itself in started, waits at Wait until an
\* item is there, takes it and counts it in got. run-await.sh deletes the producer, the lines
\* between its two markers, for the deadlock case, and translates the algorithm with pcal.trans.
EXTENDS Integers, TLC

(* --algorithm Judge {
  variables n = 0, started = 0, got = 0;
  \* producer begin
  process (P = "p") {
    Put: while (TRUE) { if (n < 1) { n := n + 1 } }
  }
  \* producer end
  process (C \in {"c1", "c2"}) {
    Start: started := started + 1;
    Wait:  await n > 0;
           n := n - 1;
           got := got + 1;
  }
} *)
\* BEGIN TRANSLATION
\* END TRANSLATION
====
