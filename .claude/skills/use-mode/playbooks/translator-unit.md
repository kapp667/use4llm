Extends pstack skills/poteto-mode/playbooks/feature.md.

# Run a translator unit

**You own a prototype unit that stays light.** Its lighter bar is a row of "Deviations from
pstack" in `SKILL.md`.

Prototype code that is not part of USE, such as a translator under `prototypes/`, may stay
light: one agent per unit, checked by you against numbers already measured.

1. Give the agent `briefs/brief-tla-translator.md` plus a unit brief like those in
   `prototypes/use-to-tla/units/*/briefs/`.
2. Check its report against numbers already measured.
3. At the close of each TLA+ unit, spawn the `tla-reviewer` agent (`.claude/agents/tla-reviewer.md`)
   with the unit's scope file.
4. Close the unit with `playbooks/close-unit.md`.

**Reply:** the numbers the unit moved, the judge and broken-variant verdicts, and the reviewer's
findings with what became an issue.
