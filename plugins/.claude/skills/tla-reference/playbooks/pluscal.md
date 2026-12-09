# PlusCal and its translation

How `pcal.trans` turns a PlusCal algorithm (C syntax) into TLA+, and the mistakes that change
what TLC checks. Sources: the PlusCal C manual (cited as "manual §n") and the pinned jar. Each
rule cites the example under `examples/pluscal/` that proves it on the jar. Run them all with
`check.sh examples/pluscal`. TLC configuration pitfalls are in `tlc.md`. The meaning of the TLA+
that the translation produces is in `tla.md`.

In this prototype, `Split.java` cuts a labeled SOIL operation into PlusCal steps, `@tla(calls)`
makes a pool of call records where PlusCal would use a process set, and `@tla(fair)` writes weak
fairness per call record. The hand-written judges under `analysis/phase-s/*/Judge.tla` are
PlusCal. The rules below apply to both.

## 1. Steps and atomicity

1. A step runs from one label to the next label, and TLC executes it as one atomic action. Two
   processes that do `x := x + 1` in one labeled statement never lose an update. Split the read
   and the write over two labels and they can. To model a race, put a label between the read and
   the write. (manual §2.6) `examples/pluscal/atomic_one_label`,
   `examples/pluscal/split_labels_race`
2. An `await` (or `when`) that is false blocks its whole step, including the statements that come
   before it in the same step. Those statements do not run, and no state with their effect exists.
   (manual §3.2.5) `examples/pluscal/await_blocks_whole_step`
   An `await` needs no label before it, and a true one adds no step boundary. `pcal.trans`
   accepts `A: x := 1; await TRUE; y := x;` and makes it one step, so no state has `x = 1` and
   `y = 0`. Put a label before an `await` only to let the statements before it take effect while
   it blocks. (manual §3.7) `examples/pluscal/await_needs_no_label`
3. Inside one step, a statement reads the values that earlier statements of the step assigned.
   `x := 1; y := x + 1` sets `y` to 2. This is not TLA+'s rule, where every unprimed read sees the
   old state. (manual §3.2.1) `examples/pluscal/sequential_reads_new_value`
4. A sequence of assignments is not a simultaneous assignment. `a := b; b := a` sets both to the
   old `b`. Write a swap as `a := b || b := a`. (manual §3.2.1)
   `examples/pluscal/sequential_reads_new_value`
5. An operator from the `define` block reads the state at the start of the step, even after an
   assignment in the same step. In `x := 1; z := Dx` with `Dx == x`, `z` gets the old `x`. Rule 3
   holds for a variable read, not for a defined operator. (manual §3.6)
   `examples/pluscal/sequential_reads_new_value`
6. `with (v \in S)` makes one successor per element of `S`. When `S` is empty, the step is
   disabled, as with a false `await`. Nothing reports it except a deadlock, and only if deadlock
   checking is on. (manual §3.2.6) `examples/pluscal/with_empty_blocks`
7. In `either { ... } or { ... }`, a branch whose `await` is false is not taken. The other branch
   runs. `either` with an `await` at the head of each branch is a guarded choice.
   (manual §3.2.3) `examples/pluscal/either_disabled_branch`
8. `goto L` sets `pc` to `L` and ends the step. Statements after it in the sequence never run on
   that path. (manual §3.2.11) `examples/pluscal/goto_ends_step`

## 2. Processes

9. Process identifiers must all be different across every `process` declaration (manual §3.3).
   Neither the translator nor TLC checks it. With `process (A \in {1, 2})` and
   `process (B \in {2, 3})`, `pc[2]` starts at A's first label, so B never runs for 2, and TLC
   reports no error. Make the id sets disjoint and of one type.
   `examples/pluscal/overlapping_process_ids`
10. Do not mix ids of different types, such as numbers and strings. TLC needs
    comparable values (manual §3.3). `unproved`: whether TLC fails depends on the expressions it
    evaluates, so no single run shows the rule.
11. In a multiprocess algorithm, `pc` is a function from `ProcSet` to label names, and a
    process-local variable is a function indexed by process id. `ProcSet` is the union of all the
    process id sets. (manual §3.8) `examples/pluscal/translation_names`
12. A label of a process set becomes an operator with one parameter, `Get(self)`, and the process
    becomes `C(self)`. A label of a single process `process (P = "p")` becomes an operator with no
    parameter, `Put`, with `self` replaced by `"p"`. (manual §3.8)
    `examples/pluscal/translation_names`
13. In a uniprocess algorithm, `pc` is a single label name, not a function. (manual §3.8)
    `examples/pluscal/goto_ends_step` (its invariant reads `pc \in {"A", "B", "C", "Done"}`)
14. A variable declared `x = S` starts with the set `S` as its value. `x \in S` gives one initial
    state per element of `S`. Writing `=` for `\in` gives a spec with one initial state and no
    error. (manual §2.1) `examples/pluscal/init_eq_vs_in`

## 3. Labeling rules

The translator refuses an algorithm that breaks a labeling rule with
`Missing label at the following location:` and a line and column. Use the location to find the
rule. The rules are in manual §3.7.

15. A label must come between two assignments to the same variable on any control path. This
    includes assignments to two components of the same variable in separate statements. A multiple
    assignment with `||` may assign different components. (manual §3.2.1, §3.7)
    `examples/pluscal/double_assign_needs_label`, `examples/pluscal/component_assign_needs_label`
16. The first statement of a process, of a procedure and of a uniprocess body must be labeled.
    A multiprocess algorithm with no label is refused. The translator adds missing labels only
    in a uniprocess algorithm with no label at all (manual §4.1, option `-label`).
    `examples/pluscal/multiprocess_needs_labels`
17. A `while` statement must be labeled. Its label names the step that tests the condition. The
    body up to the next label runs in that step. (manual §3.2.4)
    `examples/pluscal/while_needs_label`
18. The statement after a `goto`, a `return`, or a `call` must be labeled. After a `call`, a
    `return` or a `goto` may follow without a label. (manual §3.7)
    `examples/pluscal/goto_next_needs_label`, `examples/pluscal/procedure_stack` (`call` then
    `return`)
19. The statement after an `if` or `either` must be labeled when the `if` or `either` contains a
    label, a `goto`, a `call` or a `return` anywhere inside. (manual §3.7)
    `examples/pluscal/if_with_goto_next_needs_label`
20. The body of a `with` cannot contain a label. The translator reports
    ``Label in `with' statement``. (manual §3.7) `examples/pluscal/label_in_with_forbidden`
21. `Done` and `Error` are reserved label names. The translator reports
    ``Cannot use `Done' as a label.`` `pc = "Done"` means the process has finished. (manual §3.7)
    `examples/pluscal/done_label_reserved`, `examples/pluscal/translation_names`

## 4. Procedures and macros

22. A procedure returns no value. Pass results through a global variable. `call P(e)` pushes a
    record with the return label and the old values of `P`'s parameters and locals onto `stack`,
    and `return` pops it. `stack` exists only when the algorithm has a procedure. In a uniprocess
    algorithm it is a sequence. In a multiprocess algorithm it is a function of `self`. (manual §3.4, §3.8)
    `examples/pluscal/procedure_stack` shows the uniprocess case.
23. Parameters and locals of a procedure are TLA+ variables. `return` restores the values they had
    before the call, so the caller cannot read a parameter's last value after the call returns.
    Before any call they hold the constant `defaultInitValue`, which the configuration must
    assign. (manual §3.4) `examples/pluscal/return_restores_params`
24. A procedure may call itself, with a fresh frame per call. (manual §3.4)
    `examples/pluscal/procedure_stack`
25. A macro call is replaced by the macro's body in the calling step. Two calls that assign the
    same variable in one step therefore break rule 15, and the error points into the macro.
    (manual §3.5) `examples/pluscal/macro_inlined_in_step`
26. The manual forbids a label, `while`, `call`, `return` or `goto` in a macro (§3.5). The jar
    accepts a `while` in a macro when the call is the first statement of a labeled step. That
    label becomes the loop's label, as for a labeled `while`. Do not rely on it. Write the loop
    outside the macro.
    `examples/pluscal/macro_while_accepted`

## 5. Termination and fairness

27. The translation adds `Terminating` to `Next`. When every process is at `Done`, `Terminating`
    lets the state stutter. TLC therefore does not report a finished algorithm as a deadlock. A blocked process
    is still a deadlock. (manual §4.1, option `-noDoneDisjunct`)
    `examples/pluscal/termination_not_deadlock`, `examples/pluscal/with_empty_blocks`
28. `--algorithm` and a plain `process` add no fairness. The translation is
    `Spec == Init /\ [][Next]_vars`, which allows the algorithm to stop forever. Every liveness property, `Termination` included, then
    fails with a `Stuttering` trace. Use `--fair algorithm` or `fair process` when a liveness
    property must hold. (manual §4.6) `examples/pluscal/unfair_stutters`,
    `examples/pluscal/termination_not_deadlock`
29. `fair process` gives weak fairness, `WF_vars`, on the process's next-state action. It does
    not force a step that is enabled only now and then. A process that waits on a flag that
    another process toggles may never run. `fair+ process` gives strong fairness, `SF_vars`, which forces
    it. (manual §4.6) `examples/pluscal/weak_fair_misses_flicker`,
    `examples/pluscal/strong_fair_catches_flicker`
30. The translation defines `Termination == <>(\A self \in ProcSet : pc[self] = "Done")`. A
    process with `while (TRUE)` never reaches `Done`, so for such an algorithm write the liveness
    property for the processes that do end, as `WDone` does in the example. (manual §3.8)
    `examples/pluscal/weak_fair_misses_flicker`

## 6. assert and print

31. `assert e` becomes `Assert(e, msg)` from the `TLC` module, so the module must extend `TLC`.
    Without it, SANY reports ``Unknown operator: `Assert'``. A failing assert reports
    `The first argument of Assert evaluated to FALSE`. (manual §3.2.9)
    `examples/pluscal/assert_needs_tlc`, `examples/pluscal/assert_fails`
32. TLC evaluates an `assert` where it stands in the step, before the conditions that follow it.
    An `assert` placed before an `await` fires even when the `await` is false and the step can
    never run. The manual's semantics says the step does not happen, so the jar reports an error
    the algorithm does not have. Put each `await` before any `assert` in its step.
    `examples/pluscal/assert_before_await`
33. `print e` becomes `PrintT(e)`, which also needs `TLC`. TLC prints each time it evaluates the
    step, which can be more than once per state and in any order, so the output is not a trace.
    (manual §3.2.8) `unproved`: a fixed-string check cannot count evaluations or order.
34. `skip` does nothing. It fills a place that needs a statement, such as a labeled step with no
    effect. (manual §3.2.7) `examples/pluscal/init_eq_vs_in`

## Where the documents and the jar disagree

- Rule 32: the manual gives `await` and `assert` the semantics of one atomic step, but TLC on the
  pinned jar reports an assert whose step is disabled by a later `await`.
- Rule 26: the manual forbids `while` in a macro body. The pinned jar (pcal.trans 1.12) accepts
  one when the macro call opens a labeled step.
