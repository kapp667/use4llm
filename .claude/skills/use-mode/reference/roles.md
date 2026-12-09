Extends pstack skills/poteto-mode/SKILL.md.

# Roles, models and budgets

This table is the only place where a role of use-mode gets its model, its effort and its budget.
pstack's own roles take theirs from the owner's pstack model rule.

Use the cheapest model that does each role well. Before a wave, estimate its cost from the
measured cost of past agents in each role. Set each budget from the measured cost of the role
plus a margin, so that a stop stays rare. The costs below are measured, and a role's budget
starts from its cost.

| Role | Playbook | Model | Effort | Measured cost |
| --- | --- | --- | --- | --- |
| Spec writer | `playbooks/fix.md` | Opus | high | per unit in `prototypes/use-to-tla/RESUME.md`, "Measured cost per unit" |
| Test writer | `playbooks/fix.md` | Sonnet | high | per unit in `prototypes/use-to-tla/RESUME.md`, "Measured cost per unit" |
| Implementer | `playbooks/fix.md` | Haiku | medium, or high when the fix spans several places | per unit in `prototypes/use-to-tla/RESUME.md`, "Measured cost per unit" |
| Source agent, one per changed feature file | `playbooks/upkeep.md` | Haiku | not set | about $0.03 each |
| Live pass and doc fixes | `playbooks/upkeep.md` | Sonnet | not set | about $0.6 |
| Formal skill upkeep, model steps unchanged | `playbooks/upkeep.md` | the lead | not set | about $0.3 |
| Formal skill upkeep, code changed shape | `playbooks/upkeep.md` | one agent, model not set | not set | about $1 |
| Translator agent | `playbooks/translator-unit.md` | not set | not set | per unit in `prototypes/use-to-tla/RESUME.md`, "Measured cost per unit" |
| `tla-reviewer` | `playbooks/translator-unit.md` | set in `.claude/agents/tla-reviewer.md` | set there | per unit in `prototypes/use-to-tla/RESUME.md`, "Measured cost per unit" |
| Arena runner, cross-judge or eval seat | pstack `arena` | Opus, every seat | the effort the task needs, xhigh for the hardest design work | per unit in `prototypes/use-to-tla/RESUME.md`, "Measured cost per unit" |
