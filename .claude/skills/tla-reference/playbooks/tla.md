# TLA+ language playbook

Rules for writing, translating, checking and reviewing TLA+ specs in the USE to TLA+ prototype.
The most harmful mistakes come first. They change a spec's meaning while TLC still reports no
error. Each rule cites its source and the example that proves it on the pinned jar.
`check.sh examples/tla` proves them again.

Sources: SS is Lamport's *Specifying Systems*, cited by section. "Modules" means the standard
modules shipped in the pinned jar. When a document and the jar disagree, the rule says so and
the jar wins.

## Mistakes that pass with no error

1. **A property that is a bare state predicate checks only the first state.** With
   `P == x = 0`, `PROPERTY P` passes even when `x` changes later. Write `[]P`. TLC checks a
   `PROPERTY []P` as an invariant and reports `Invariant P is violated`. SS 8.1.
   Examples: `examples/tla/first_state`, `examples/tla/always_state`.

2. **`[A]_v` allows every step that leaves `v` unchanged.** If `v` omits a variable, the formula
   allows steps that change that variable freely. `[][x' = x + 1]_x` holds on a spec that
   changes only `y`. With the subscript `<<x, y>>`, the same property fails. Make the subscript
   the tuple of all variables, `vars`. SS 2.3 and 16.2.3.
   Examples: `examples/tla/subscript_hides`, `examples/tla/subscript_full`.

3. **Without fairness, every liveness property can fail by stuttering.** `Init /\ [][Next]_vars`
   allows a behavior that stops forever, so `<>(x = 2)` fails with a trace that ends in
   `Stuttering`. Add `WF_vars(A)` for each action that must keep happening. SS 8.4.
   Examples: `examples/tla/nofair`, `examples/tla/wf`.

4. **Fairness on one action says nothing about the others.** `WF_vars(Ask)` does not make
   `Answer` happen, so `req ~> ack` fails by stuttering after `Ask`. Put fairness on the
   action that makes the goal true. SS 8.4 and 8.5.1. Example: `examples/tla/leadsto`.

5. **Weak fairness does not help an action that is enabled only now and then.** `WF_vars(A)`
   forces `A` only if `A` stays enabled without a break. If another action keeps disabling `A`,
   a behavior can loop forever without `A`. `SF_vars(A)` forces `A` when it is enabled
   infinitely often. SS 8.4 and 8.6.
   Examples: `examples/tla/sf_needed` (WF fails), `examples/tla/sf_holds` (SF holds).

6. **`[]<>P` and `<>[]P` differ.** `[]<>P` says P holds infinitely often. `<>[]P` says P holds
   forever from some point on. A spec where `x` toggles between 0 and 1 satisfies
   `[]<>(x = 0)` and violates `<>[](x = 0)`. SS 8.1. Example: `examples/tla/eventually_always`.

7. **`CHOOSE` is deterministic.** `CHOOSE e \in S : P` names one fixed value, the same at each
   evaluation. It never creates a choice of successor states. For a nondeterministic choice,
   write `x \in S` or `\E e \in S : x' = e`. In the examples, `CHOOSE` reaches 2 states and
   `\E` reaches 3. SS 6.6 and 16.1.2.
   Examples: `examples/tla/choose_det`, `examples/tla/choose_nondet`.

8. **`[f EXCEPT ![k] = e]` with `k` outside `DOMAIN f` equals `f`.** The update is lost. TLC
   prints only `Warning: The EXCEPT was applied to non-existing fields`, and the run passes.
   To add a key, write `(k :> e) @@ f`. SS 16.1.7. Example: `examples/tla/functions`.

9. **`f @@ g` keeps the value of `f` on a shared key.** `("k" :> 1 @@ "k" :> 2)["k"]` is 1.
   Modules: TLC (`:>`, `@@`). Example: `examples/tla/functions`.

10. **Prefix minus binds looser than `\div` and tighter than `%`.** `-7 \div 2` is
    `-(7 \div 2)`, which is -3. `-7 % 2` is `(-7) % 2`, which is 1. Put parentheses around a
    negative operand. SS 15.2.1 (precedence table). Example: `examples/tla/numbers`.

11. **`\div` rounds toward negative infinity, and `a % b` is in `0..b-1`.** `(-7) \div 2` is -4
    and `(-7) % 2` is 1. OCL `div` and `mod` truncate toward zero, so a translator must not map
    them to `\div` and `%` directly. The prototype uses its own `JDiv` operator for this.
    SS 18.4. Example: `examples/tla/numbers`.

12. **In `Naturals`, `a - b` can leave `Nat`.** TLC computes `2 - 3` as -1 with no error, and
    `(2 - 3) \in Nat` is FALSE. A type invariant `x \in Nat` is the only guard. The module text
    defines `a - b == CHOOSE n : b + n = a`, which leaves `2 - 3` unspecified. The jar computes
    with Java integers. Example: `examples/tla/natminus`.

13. **A bulleted list ends at the first token left of its bullets.** The column of `/\` and `\/`
    decides the structure, not the line breaks. The same three lines give TRUE when the
    `\/ TRUE` line starts left of the `/\` bullets, and FALSE when it starts right of them,
    inside the second conjunct. SS 15.2.2. Example: `examples/tla/alignment`.

14. **A quantifier over an empty set is vacuous.** `\A e \in {} : FALSE` is TRUE and
    `\E e \in {} : TRUE` is FALSE. An invariant over an empty pool of objects passes without
    testing anything. SS 16.1.1. Example: `examples/tla/sets`.

15. **An action whose `x' \in S` meets an empty `S` is disabled, not an error.** The step does not
    exist. If no other action is enabled, TLC reports `Deadlock reached`. A guard that is
    always false hides an action the same way. SS 14.2.6. Example: `examples/tla/empty_action`.

## Actions and frames

16. **Every action must give each variable a next value.** An action that does not mention `y'`
    leaves it unconstrained. TLC stops with `Successor state is not completely specified`.
    Write `UNCHANGED y` or `UNCHANGED <<y, z>>`, which means `y' = y /\ z' = z`. SS 14.2.6 and
    16.2.3. Example: `examples/tla/unassigned`.

17. **TLC reads conjuncts left to right and needs `x' = e` or `x' \in S` before any other use of
    `x'`.** `x' > 0 /\ x' = x + 1` fails with `the identifier x is either undefined or not an
    operator`. Swap the conjuncts. The math ignores the order, but TLC does not. SS 14.2.6.
    Example: `examples/tla/prime_order`.

18. **`ENABLED A` is true in a state where some next state satisfies `A`.** For an action
    `g /\ x' = e`, `ENABLED` is the guard `g`, provided `e` is defined. TLC evaluates `ENABLED`
    in an invariant. SS 16.2.3. Example: `examples/tla/enabled`.

## Values

19. **A record is a function whose domain is a set of strings.** `[a |-> 1, b |-> 2]` equals
    `"a" :> 1 @@ "b" :> 2`, and its `DOMAIN` is `{"a", "b"}`. `[r EXCEPT !.a = 5]` updates one
    field. SS 16.1.8. Example: `examples/tla/functions`.

20. **A tuple and a sequence are functions on `1..n`.** `<<10, 20>>` equals
    `[i \in 1..2 |-> i * 10]`, and `<<>>` equals any function on `{}`. Indexes start at 1.
    SS 16.1.9. Example: `examples/tla/functions`.

21. **Applying a function outside its domain is an error in TLC.** `f[3]` on a function with
    domain `1..2` stops TLC with `which is not in the domain of the function`. The math only
    says the value is unspecified. SS 6.2 and 16.1.7. Example: `examples/tla/outside_domain`.

22. **`CHOOSE` with no element that satisfies the predicate is an error in TLC.** TLC stops with
    `no element of S satisfied P`. The math gives an unspecified value. SS 16.1.2.
    Example: `examples/tla/choose_empty`.

23. **TLC refuses to compare values of different kinds.** `1 = "a"` stops TLC with
    `Attempted to check equality of integer 1 with non-integer`. The math only says the result
    is unspecified. Use model values for distinct constants of no type. SS 14.7.2.
    Example: `examples/tla/mixed_types`.

24. **`SUBSET S` is the set of all subsets. `UNION S` flattens a set of sets.**
    `SUBSET {1, 2}` has 4 elements. `UNION {{1}, {2, 3}}` is `{1, 2, 3}`. SS 16.1.6.
    Example: `examples/tla/sets`.

25. **`[S -> T]` is a set of functions. `[a : S]` is a set of records.** `[{1, 2} -> {"a", "b",
    "c"}]` has 9 elements. `[a : {1, 2}, b : {"x"}]` has 2. SS 16.1.7 and 16.1.8.
    Example: `examples/tla/sets`.

26. **Set map and set filter are different forms.** `{e % 2 : e \in 1..4}` is `{0, 1}`.
    `{e \in 1..4 : e > 2}` is `{3, 4}`. A set has no duplicates: `Cardinality({1, 1, 2})` is 2.
    SS 16.1.6 and 18.2. Example: `examples/tla/sets`.

27. **`Sequences` operators.** `SubSeq(s, m, n)` is `<<>>` when `m > n`. `Tail` drops the first
    element. `\o` concatenates. `SelectSeq(s, Test)` keeps the elements that pass `Test`.
    TLC decides `s \in Seq(Nat)` without listing `Seq(Nat)`. SS 18.1.
    Example: `examples/tla/sequences`.

28. **A bag is a function from elements to positive counts.** `SetToBag({"x"}) (+)
    SetToBag({"x"})` is `[x |-> 2]`, and `BagToSet` of it is `{"x"}`. SS 18.3.
    Example: `examples/tla/sequences`.

## Unproved rules

29. **Fairness belongs on subactions of `Next` only.** `WF_vars(A)` where `A` is not a disjunct
    of `Next`, or not a subaction of one, can make the spec not machine closed. The fairness
    then forbids safe behaviors. `unproved`: TLC does not check machine closure, so no run shows
    it. SS 8.9.2.

30. **A spec of the form `Init /\ [][Next]_vars /\ Fairness` is invariant under stuttering.**
    Adding or removing steps that leave `vars` unchanged never changes whether a behavior
    satisfies it. Write action properties the same way, as `[][A]_vars`. `unproved`: the rule
    is about all behaviors of all specs, and a TLC run checks one spec. SS 2.3 and 8.9.1.
