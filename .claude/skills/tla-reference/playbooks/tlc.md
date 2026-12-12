# TLC playbook

How TLC checks a spec, and how to tell a real pass from a result that only looks like one.
The TLA+ language is in `tla.md`. PlusCal and its translation are in `pluscal.md`.

Sources: the pinned jar (`TLC2 Version 2026.11.28.004411`), *Specifying Systems* chapter 14
(cited as SS 14.x), and the TLA+ tools guide (cited as Tools, TLC options). Every example runs
under `check.sh` as `tlc2.TLC -workers 1 -cleanup <name>`. A rule that needs another command
line flag cannot run under `check.sh`. Such a rule is marked `manual`, with the command and the
output seen on the pinned jar. A rule that no run can show is marked `unproved`.

## Read every pass before you trust it

"No error has been found" says only that no checked state broke a checked property. Each rule
below gives a pass over states that were never checked.

1. Read the distinct-state count next to every pass, and compare it with the count you expect.
   An `Init` that no state satisfies gives "No error has been found" and "0 distinct states
   found", whatever the invariant says.
   SS 14.3.1, step 2. Example: `examples/tlc/EmptyInit`.

2. A `CONSTRAINT` is a bound on the graph, not an assumption TLC checks. TLC does not explore
   past the first state that breaks it, so a violation further out gives a pass.
   SS 14.3.1. Example: `examples/tlc/TightConstraint`.

3. TLC still checks the invariants in the first state outside a `CONSTRAINT`, but it does not
   count that state in the distinct states and does not explore from it. A violation exactly
   one step past the bound is found. A violation two steps past it is not.
   SS 14.3.1, step 3(d). Example: `examples/tlc/ConstraintEdge`.

4. An `ACTION_CONSTRAINT` removes steps from the graph. A state that only a removed step reaches
   is never generated, and its violations are never seen.
   SS 14.3.1. Example: `examples/tlc/ActionConstraint`.

5. Put a state predicate under `INVARIANT`, never under `PROPERTY`. Under `PROPERTY` it is a
   temporal formula that holds when the first state satisfies it, so TLC checks the initial
   states only. The jar prints a warning that starts "The formula Below3 is a state-level
   formula", then "No error has been found". Write `[]P` if it must be a property. TLC then
   checks it in every state and reports "Invariant Below3 is violated".
   SS 8.1, SS 14.7.1. Examples: `examples/tlc/PropertyNotInvariant`, `examples/tlc/PropertyBoxed`.

6. A `VIEW` makes TLC treat two states with the same view value as one state. TLC does not
   explore from the second state, and the jar does not even check the invariant in it. A
   `VIEW` is sound for an invariant only when the invariant depends on the view alone and two
   states with the same view have successors with the same views.
   SS 14.3.3. Examples: `examples/tlc/ViewMerge` (a state never reached),
   `examples/tlc/ViewUnchecked` (a reached state never checked).

7. `SYMMETRY` is sound only when `Init`, `Next` and every checked property give the same result
   under each permutation in the symmetry set. An invariant or an `Init` that names one model
   value of the set breaks that condition. TLC prints no warning, and the run passes.
   SS 14.3.4. Examples: `examples/tlc/SymmetryUnsound`, and `examples/tlc/SymmetryOff` for the
   same spec without `SYMMETRY`, where TLC finds the violation.

8. Do not check liveness with a `CONSTRAINT` or an `ACTION_CONSTRAINT`. The cut graph can drop
   every fair behavior that breaks the property, and TLC then reports no error. Make the state
   space finite inside the spec instead, for example with `%` or a bounded set.
   SS 14.3.5. Examples: `examples/tlc/LiveConstraint` (a false pass),
   `examples/tlc/LiveNoConstraint` (the same property, found false).

9. Do not check liveness with `SYMMETRY`. The jar warns "Declaring symmetry during liveness
   checking is dangerous" and may miss a violation.
   SS 14.3.4. Example: `examples/tlc/LiveSymmetry`.

10. Treat a liveness result under a `VIEW` as unsound too. `unproved`: no example here shows a
    missed liveness violation under a `VIEW`. The rule follows from rule 6, since the view
    merges the states the behaviors pass through.

11. Before you trust a liveness pass, check a liveness property that you know is false on the
    same configuration, and see TLC report it. A run that cannot fail proves nothing.
    SS 14.3.5. Example: `examples/tlc/LiveNoConstraint`.

## Deadlock and termination

12. TLC reports "Deadlock reached" when a reachable state has no successor. `CHECK_DEADLOCK
    FALSE` in the configuration turns the check off, and a stuck spec then passes.
    SS 14.3.1, step 3(c). Examples: `examples/tlc/Deadlock`, `examples/tlc/DeadlockOff`.

13. The command line flag `-deadlock` turns deadlock checking off, whatever the
    `CHECK_DEADLOCK` entry of the configuration says. It never turns the check on. It turns off
    only the "Deadlock reached" error. TLC still checks every `ASSUME`, `INVARIANT` and
    `PROPERTY`. The flag is harmless when no verdict of the run is a deadlock, for example a
    judge made of `ASSUME`s over a spec whose `Next` is `x' = x` (`run-s1.sh` and `run-u1.sh` of
    the prototype). A run whose verdict is a deadlock, or that must show that no state is stuck,
    runs without the flag and with `CHECK_DEADLOCK TRUE`, as `run-s5.sh` step 2 does.
    `manual`: `tlc2.TLC -workers 1 -deadlock Deadlock` on `examples/tlc/Deadlock` prints
    "No error has been found".

14. Model intended termination as a stuttering step that is enabled in the final state only,
    for example `Done == x = 2 /\ UNCHANGED vars` as a disjunct of `Next`. Keep deadlock checking
    on, so TLC still reports a state that is stuck before the end. A disjunct `UNCHANGED vars`
    with no guard hides every deadlock. PlusCal adds such a step for you. See `pluscal.md`.
    SS 14.3.1. Example: `examples/tlc/Termination`.

## Safety and liveness

15. `INVARIANT` names a state predicate that TLC checks in every distinct state it finds.
    `PROPERTY` names a temporal formula that TLC checks over behaviors. TLC checks a property
    `[]P`, with `P` a state predicate, as an invariant and reports it as one.
    SS 14.3.1, SS 14.7.1. Example: `examples/tlc/PropertyBoxed`.

16. Use `SPECIFICATION Spec` whenever you check liveness, with the fairness conjuncts in `Spec`.
    `INIT` and `NEXT` give a spec with no fairness, so every behavior may stop, and each
    `<>P` fails with a trace that ends in "Stuttering".
    SS 14.7.1. Example: `examples/tlc/Stuttering`.

## Reading an error trace

17. A trace starts at "State 1: <Initial predicate>". Each next state names the action that took
    the step and its position in the module, for example `<Next line 6, col 9 to ...>`. An
    initial state that fails an invariant is reported as "Invariant Inv is violated by the
    initial state:", followed by that state alone.
    SS 14.5.2. Examples: `examples/tlc/ConstraintEdge`, `examples/tlc/SymmetryOff`.

18. A liveness trace that ends in "State n: Stuttering" is a behavior that stops in its last
    state forever. Check whether the spec should forbid that with fairness.
    SS 14.5.2. Example: `examples/tlc/Stuttering`.

19. A liveness trace that ends in "Back to state k" is a lasso. The behavior loops from the last
    state back to state k forever, and the property fails on that infinite behavior.
    SS 14.5.2. Example: `examples/tlc/BackToState`.

20. After a violation, TLC writes `<Module>_TTrace_<n>.tla` and `.bin` next to the spec, and
    `-cleanup` does not remove them. Do not commit them by mistake.
    `manual`: a run of `examples/tlc/ConstraintEdge` with `-cleanup` leaves
    `ConstraintEdge_TTrace_<n>.tla` and `.bin` in the run directory.

## State counts

21. The summary line is "N states generated, M distinct states found, K states left on queue".
    N counts every successor TLC computed, duplicates and stuttering steps included. M counts
    the states in the graph. Those are the states inside the constraints, with one state per
    view value or per symmetry class.
    SS 14.3.1. Example: `examples/tlc/Counts` (15 generated, 9 distinct).

22. A run that ends with K above 0 stopped before it explored the whole graph, as every error
    run does. A pass always ends with 0 states left on queue.
    SS 14.3.1. Example: `examples/tlc/Termination` ("1 states left on queue").

23. When you add a `VIEW`, a `SYMMETRY` or a constraint, the distinct count drops. Compare the
    count with and without it before you trust the reduction.
    SS 14.3.3, SS 14.3.4. Examples: `examples/tlc/ViewMerge`, `examples/tlc/SymmetryUnsound`.

## The configuration file

24. The keywords are `INIT`, `NEXT`, `SPECIFICATION`, `CONSTANT` or `CONSTANTS`, `INVARIANT`,
    `PROPERTY`, `CONSTRAINT`, `ACTION_CONSTRAINT`, `SYMMETRY`, `VIEW` and `CHECK_DEADLOCK`.
    Give either `INIT` and `NEXT`, or `SPECIFICATION`.
    SS 14.7.1. Examples: every `.cfg` under `examples/tlc/`.

25. In `CONSTANTS`, `N = 3` gives an ordinary value, `p = p` makes `p` a model value, and
    `S = {p1, p2}` gives a set of model values. `Op <- Def` replaces a constant or an operator
    by the definition `Def` from the module. The examples show the first three forms.
    SS 14.2.1, SS 14.7.1. Examples: `examples/tlc/ModelValues`, `examples/tlc/SymmetryUnsound`.

26. A model value equals itself and nothing else. TLC compares it with a number, a string or a
    set without an error, and the comparison is `FALSE`.
    SS 14.2.1, SS 14.7.2. Example: `examples/tlc/ModelValues`.

27. `SYMMETRY` and `VIEW` each name one operator of the module. For `SYMMETRY`, the operator is a
    set of permutations, usually `Permutations(S)` from module `TLC`. For `VIEW`, the operator is
    an expression over the variables.
    SS 14.3.3, SS 14.3.4. Examples: `examples/tlc/SymmetryUnsound`, `examples/tlc/ViewMerge`.

## Assert and Print

28. `Assert(P, msg)` fails only when TLC evaluates it. TLC evaluates `\/` and `/\` from left to
    right and stops at the first disjunct that settles the result, so an `Assert` behind a true
    disjunct never runs. A failing `Assert` prints "The first argument of Assert evaluated to
    FALSE" and the message.
    SS 14.2.2, SS 14.4. Examples: `examples/tlc/AssertSkipped`, `examples/tlc/AssertFires`.

29. `Print(out, val)` and `PrintT(out)` print each time TLC evaluates them, so one in `Init`
    prints once per initial state.
    SS 14.4. Example: `examples/tlc/PrintEval`.

## Command line flags

30. `-dump dot file` writes the state graph to `file.dot` in GraphViz format. `-dump file`
    without `dot` writes a list of the states to `file.dump`. So `-dump graph`, as used in the
    prototype's phase S scripts, writes the list `graph.dump`, not a graph.
    Tools, TLC options. `manual`: on `examples/tlc/Counts`, `-dump dot g` writes `g.dot`,
    which starts `strict digraph DiskGraph`, and `-dump graph` writes `graph.dump`, which
    starts `State 1:`.

31. Run with `-workers 1` when you read a trace or `Print` output. With more workers, the order
    of `Print` output and the trace TLC reports among several violations can change between runs.
    Tools, TLC options. `unproved`: the order is not deterministic, so no fixed-string check
    can show it.

32. `-cleanup` cleans up the states directory that TLC uses for its own files. It does not
    remove trace files. See rule 20. Use a separate `-metadir` for each TLC run that shares a
    directory with another one.
    Jar help for `-cleanup` and `-metadir`. `unproved`: the states directory is empty after a
    passing run with or without the flag, so no run here shows a difference.

## Where a document and the jar disagree

- SS 14.3.1, step 3(d)i, says TLC checks the invariant in every successor state. The jar skips
  a successor whose view or symmetry class it has already seen (`examples/tlc/ViewUnchecked`),
  and it does the same for initial states under `SYMMETRY`, against step 2(a)
  (`examples/tlc/SymmetryUnsound`). The jar wins. The first state outside a `CONSTRAINT` is
  still checked, as the book says (`examples/tlc/ConstraintEdge`).
- *Specifying Systems* does not mention the jar's warning for a state predicate under
  `PROPERTY` (`examples/tlc/PropertyNotInvariant`). The result agrees with the book.
