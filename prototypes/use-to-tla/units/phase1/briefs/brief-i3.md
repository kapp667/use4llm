# Unit I3: the roadmap from today's USE to a USE that contains TLA+'s modeling subset

## Goal
The owner's goal: a USE language that contains TLA+'s modeling subset, so a TLA+ spec at the
full modeling power of TLA+ and PlusCal is compiled from a USE model, never written by hand.
The measure exists: `prototypes/use-to-tla/analysis/tla-inventory/tla-inventory.tsv` (91
constructs from tla2tools.jar; `tla_today` settled by runs; `coverage.py` scores 46.5 of 81
reaching TLA+ today) and `analysis/tla-inventory.md` (the snippets for each native extension).
This unit writes the plan, following pstack poteto-mode's Multi-phase plan playbook
(`playbooks/multi-phase-plan.md` in the poteto-mode folder: read it in full). The plan is the
deliverable. Do not implement anything.

## Where
- Worktree (branch `TLA+`, push guard active):
  `$SCRATCH/proto-report`
- Read: `analysis/tla-inventory.md`, `analysis/tla-inventory/tla-inventory.tsv`,
  `TLA-PROTOCOL.md` (phases D to G and the verdict), `analysis/coverage.md`, and the method for
  changes to USE in `.claude/skills/use-mode/SKILL.md` of this repository on branch
  `claude/serene-darwin-hwyj89` (read it with `git show origin/claude/serene-darwin-hwyj89:.claude/skills/use-mode/SKILL.md`):
  a change to USE's grammar or evaluator takes three roles (spec writer on Opus, test writer
  on Sonnet with hidden checks, implementer on Haiku), then the verification skills
  (`verify-use` and a formal verification skill). A translator change is prototype code: one
  agent, checked by the lead's rerun of its script.
- Measured costs to size the units (lead's records): translator units cost $1.1 to $3.6 each
  (D4a 1.6, D4b 3.6, E1 about 3, E2 3.3, E3 3.3, F2 1.2, G2 3.4); a change to USE with the
  three roles (D1, the `label` statement) cost several times one translator unit; say it as a
  range and label it inferred.

Write only `prototypes/use-to-tla/analysis/roadmap.md`. Change nothing else.

## What the plan contains
Per the playbook: what changes, the units in landing order, the dependency graph (which units
are independent, which wait for which, the files each may touch: the fork's grammar
`*.gpart` and evaluator, or the translator, or both). One section per unit, each with
checkboxes: depends on, files, the one change it builds (the USE snippet), the result you
see, and its verification: the probe from `tla-inventory/probes/` that must flip from
refused or no-form to generated, a hand-written TLA+ or PlusCal judge where the construct has
behaviour, and for a USE change the verify-use transcript and the formal check with a broken
variant. Group the 39 non-generated rows into units by shared mechanism (for example: value
types and records; functions and function sets; set operators CHOOSE/UNION/SUBSET; sequence
operators; PlusCal control: await, either, with, goto, assert; procedures and macros; value
constants and ASSUME; ENABLED). Order by modeling value per cost, translator-only units first
where the USE side already exists. End with the expected score after each unit, computed from
the TSV rows the unit flips, and what stays out of scope and why.

Under 200 lines, idiomatic software-engineering English, apply pstack `unslop` and
`technical-writing`.

## Done
One commit on `TLA+` (do not push), message ending with only
`Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. LF, no local paths.

## Report
The units in order with their expected score after each, the review-gated set (units that
change USE), the total cost range, the commit hash and `git show --stat`.
