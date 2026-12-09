Extends pstack skills/poteto-mode/playbooks/feature.md, skills/create-verification-skill/SKILL.md, skills/create-formal-verification-skill/SKILL.md.

# Change USE itself

**You own a change to USE that stays reusable after the prototype.**

A change to USE's grammar, metamodel or evaluator, or to anything else that comes from the
fork's `develop`, follows every step of `playbooks/fix.md` with no shortcut, so that it can be
reused later.

1. Run `playbooks/fix.md` with the `*-use` briefs.
2. The unit's verification agent adds the feature file and the journey with pstack
   `create-verification-skill`, or `maintain-verification-skill` when the skill exists: a skill
   that drives the real USE shell, with a feature map that covers the change, proved end to end.
3. The same agent adds the formal check with pstack `create-formal-verification-skill`, or
   `maintain-formal-verification-skill`: the promise the change makes, checked over every case in
   a stated scope, shown failing on a broken variant, with its coverage record and sync commit.
   Steps 2 and 3 are part of the unit, not upkeep.
4. Close the unit with `playbooks/close-unit.md`.

**Reply:** the change, the gate output, and the verification skill and formal check it added,
each with its proof.
