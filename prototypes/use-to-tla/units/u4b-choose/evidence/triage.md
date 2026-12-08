# Triage: U4b, `any` on an unordered collection translated to `CHOOSE`

**Decision (D2).** The translator writes `S->any(x | p)`, with `S` a Set or a Bag, as
`IF \E x \in S : p THEN CHOOSE x \in S : p ELSE Undef`. The unit claims agreement between USE and
the generated spec only for properties whose value does not depend on which matching element
`any` returns.

**Ambitions and oracles.**
- Ambition at stake: never wrong in silence. USE's `any` and TLA+'s `CHOOSE` are both
  deterministic for a given set and predicate, but they may pick different elements.
- A property that depends on the pick could then get one verdict from USE and another from TLC.
- The oracle is the transformed USE's `any`, as `Translator.java:518` already writes it for a
  sequence.

**Skill kept.** pstack `interrogate`, in its lightest form. The question it answers: when does
the generated spec mean what USE does? The answer is the restricted claim above. A measurement
settles the rest: on the unit's test sets, does TLC's `CHOOSE` pick the element USE's `any`
returns?

**Proof.**
- `analysis/phase-s/run-u4b.sh` shows that USE and TLC give the same value for a
  choice-independent property in every state of a small model.
- It shows that an empty match gives `Undef` on both sides.
- It records, as a measured note, whether the two picks coincide on its test sets.

**Reversal criterion.** Either of these observed facts would show the decision wrong:
- a choice-independent property on which USE and the generated spec disagree;
- a USE `any` with no match that does not give undefined.

**Rejected forms.**
- Refusing `any` on a Set stays the status quo. It leaves the `CHOOSE` row open.
- A nondeterministic `\E` would change the meaning. `CHOOSE` is a function, and USE's `any`
  returns one value.
