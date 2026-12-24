# Triage U4a: PlusCal `either` and `with` in USE

- Decision: a process step takes its choices as numbers after the process name: `step p 2 1`. Each `either` and `with` that the step runs takes the next number, in run order. A missing choice fails the step, undoes it, and lists the options. Running every choice list gives exactly PlusCal's successor set of that step.
- Class: D4 (language and evaluator semantics, reversible before `TLA+` reaches `develop`).
- Ambitions at stake: USE never reports success wrongly, the generated `\/` and `\E` mean what USE does; `write` replays a run.
- Oracles: TLC on `probes/Choice.tla` gives 7 distinct states with `Free = {1, 2}` and 3 with `Free = {1}`. The USE run of every schedule in `claims/enum.sh` gives the same 7 and 3 states.
- Syntax: `either S1 | S2 | ... end` and `with v in S do T end`. `either` and `with` stay ordinary identifiers.
- Forms rejected:
  - `either S1 or S2 end`. OCL's `or` is greedy (`OCLBase.gpart:142`). In `self.x := 1 or self.x := 2`, the expression parser takes `or` (read, not measured on a grammar with an `or` separator). The tried change refuses `claims/choice-or.use` with a parse error (`claims/out-try-or.txt`).
  - A choice prompt inside `step` that waits for input. The shell reads commands from files, and a prompt would break batch runs and replay.
  - A `successors p` command that enumerates the successors. It needs state copies and a new output format, and it is a larger change. The choice list gives the same set with one rerun per choice.
  - `either` and `with` outside a process step pick the first option. That is a silent choice, which the hypothesis forbids. They fail instead.
- Proof: `claims/enum.sh <use-gui.jar>` prints the distinct states. Compare with `probes/states.txt` (TLC `-dump dot`).
- Safety fact (blast radius): no model or command of the corpus changes behaviour. The new rules apply only when `either` is followed by a statement and `|`, or `with` by an identifier and `in`. Level 4: ShellIT (248 tests) and `mvn -pl use-core test` (443 tests) pass on the tried diff. The identifiers `either` and `with` still work (`claims/out-base-ident.txt` equals `claims/out-try-ident.txt`).
- Reversal: reverse this decision if a later unit needs a step's successors without a rerun per choice, for example a USE-side model checker. Then add a `successors p` command over the same choice points.
