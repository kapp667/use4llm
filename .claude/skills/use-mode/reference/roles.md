Extends pstack skills/poteto-mode/SKILL.md.

# Roles, models and budgets

This table is the only place where a role of use-mode gets its model, its effort and its budget.
pstack's own roles take theirs from the owner's pstack model rule.

Use the cheapest model that does each role well. See "Proposing a budget" below for how to size a request.

| Role | Playbook | Model | Effort | Measured cost |
| --- | --- | --- | --- | --- |
| Spec writer | `playbooks/fix.md` | Opus | high | per unit in `prototypes/use-to-tla/RESUME.md`, "Measured cost per unit" |
| Test writer | `playbooks/fix.md` | Sonnet | high | per unit in `prototypes/use-to-tla/RESUME.md`, "Measured cost per unit" |
| Implementer | `playbooks/fix.md` | Haiku; Sonnet for the next round after one failed Haiku round | medium, or high when the fix spans several places | per unit in `prototypes/use-to-tla/RESUME.md`, "Measured cost per unit" |
| Source agent, one per changed feature file | `playbooks/upkeep.md` | Haiku | not set | about $0.03 each |
| Live pass and doc fixes | `playbooks/upkeep.md` | Sonnet | not set | about $0.6 |
| Formal skill upkeep, model steps unchanged | `playbooks/upkeep.md` | the lead | not set | about $0.3 |
| Formal skill upkeep, code changed shape | `playbooks/upkeep.md` | one agent, model not set | not set | about $1 |
| Translator agent | `playbooks/translator-unit.md` | not set | not set | per unit in `prototypes/use-to-tla/RESUME.md`, "Measured cost per unit" |
| `tla-reviewer` | `playbooks/translator-unit.md` | set in `.claude/agents/tla-reviewer.md` | set there | per unit in `prototypes/use-to-tla/RESUME.md`, "Measured cost per unit" |
| Arena runner, cross-judge or eval seat | pstack `arena` | Opus, every seat | the effort the task needs, xhigh for the hardest design work | per unit in `prototypes/use-to-tla/RESUME.md`, "Measured cost per unit" |

## Escalating an implementer

A Haiku implementer round that spends a lot and fails shows that the task needs a stronger model. The lead gives the next round of the same task to a fresh Sonnet agent at high effort. It does not start another Haiku round. Failure: repeated Haiku rounds on one task cost more than one Sonnet round would have, and a failed Haiku round left work undone against its spec.

## Proposing a budget

Too little budget is cheap. The lead stops cleanly between two steps and the owner tops up. Too much budget is costly, because it gives the lead room to start heavy or useless tasks. So the lead asks small and builds the figure from facts. There is no formula, script or cost model. A mechanical formula was tried and proved wrong.

1. **Measure.** Compute a unit's cost as the `Budget Used` line of the budget tracker at the unit's close, minus the same line at its start. The figure includes the lead's own spend. An estimate built from agent costs alone misses that spend. Write both values and the difference on the unit's close record. An agent's cost is the figure the tracker reports when the agent returns.
2. **Find the closest past unit.** Start from the measured cost of the past unit that most resembles the next one. Do not use an average over units.
3. **Name what drove that cost.** List each driver in one line, from the unit's records. Examples: implementer rounds, CI failures, hidden checks that had to be repaired, a compaction, a container restart. For each driver, say whether the next unit shares it. Move the figure up or down with a one-line reason. This step is judgment. It assigns no weights.
4. **Ask small.** Ask for the next unit only, at about that figure. Add no wide margin and propose no envelope that covers several units. The owner tops up when the budget runs short.
5. **Check the ask.** At the unit's close, write the asked amount next to the measured cost. When they differ by more than half, say which driver was missed, so the next ask improves.

Failure: an estimate built from agent costs alone left out the lead's own spend and fell far below the measured cost of a unit. A request that then covered several units at once was refused by the owner.
