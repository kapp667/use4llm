# Apply the order-of-procedures findings

Read `p2p/tla-plugin/briefs/common.md` first.

## Goal

The production TLA+ plugin is built under an order of procedures: the owner, then `use-mode`, then the prototype-to-production playbook, then pstack's `poteto-mode`. A blind check found 13 places where the documents break or blur that order. The lead has decided each fix below. Apply them with the smallest wording change, through the pstack `technical-writing` and `unslop` skills.

## The findings and the decisions

Findings: `/tmp/claude-0/-home-user/459d5f13-d2fc-5e35-9ddd-4c7e32473dae/scratchpad/p2p/order-audit/final.md`. Line numbers there may be off by a few lines. Find each place by its text.

1. **Barrier scope.** In `p2p/tla-plugin/briefs/common.md` and in a new section "Run settings" at the top of `p2p/tla-plugin/skills-map.md`, state that for this run the prototype's code dir of step 4 is `prototypes/use-to-tla/translator/`. The prototype's process tooling (`ci/`, `githooks/`, unit records) stays in use and is not behind the barrier.
2. **Trunk.** In the same "Run settings": trunk is `origin/TLA+`.
3. **Step 7 fail conditions.** In `.claude/skills/prototype-to-production/playbook.md` step 7, after the list of fail conditions, add one sentence: a fresh agent that wrote none of the unit checks these conditions blind, and any hit fails the unit. Add that check to the step 7 verification row of `skills-map.md`, marked blocking, beside the non-blocking `tla-reviewer` pass.
4. **Step 7 and use-mode.** Add a step 7 row to `skills-map.md` that runs each unit through use-mode's "One bug, three roles" and "Close a unit", with the Feature playbook as method only.
5. **Gate.** In `common.md`, state that the plugin's gate command is set by the scaffold unit of step 6 and named in every later brief. Until it exists, the gate is CI on `TLA+`. In `.claude/skills/use-mode/SKILL.md` section "Gates", add one sentence: `ci/gate.sh` is the ModelValidator's gate, and TLA+ work uses its own gate, named in its briefs.
6. **One decision log.** Add a `class` column, last, to `p2p/tla-plugin/decisions.tsv`, and fill it: `owner` rows and `goal`, `exit`, `gate`, `replan` rows get the class the matching row of `prototypes/use-to-tla/tla-protocol-log.tsv` gives, or empty. In `common.md`, state that the run's decisions live in `decisions.tsv`, and that `tla-protocol-log.tsv` gets one row per closed step that points to it. A D2 to D4 decision carries its triage in the `why` cell, as use-mode's "Decide without asking" lists it. Check that `python3 .claude/skills/verify-prototype-to-production/scripts/check-run.py p2p/tla-plugin` still passes after the new column.
7. **Role models.** Under "Order of procedures" in `use-mode/SKILL.md`, add one sentence: the model of a role named in this skill comes from this skill, and the owner's pstack model rule sets the models of pstack's own roles only.
8. **PRs.** In `common.md`, one line: the lead opens draft PRs to `TLA+` with use-mode's headings. Agents commit only what their brief asks and open no PR.
9. **Override rows.** In use-mode's "Order of procedures", replace the `deviation` row with an `override` row that names the higher rule. The lower step still needs its own `gate` or `deviation` row.
10. Hidden checks in scratch. Do nothing. The lead opens an issue.
11. The exit row. Do nothing. The lead asks the owner.
12. **Base branch.** In `use-mode/SKILL.md`, where "One bug, three roles" says `develop` for the base a test fails on and for a fresh restart, write "the base branch" and nothing else.
13. Do nothing. The lead logs the rows.

## Check

Run `bash .claude/skills/verify-prototype-to-production/scripts/selftest.sh` and the `check-run.py` command of item 6 from `/home/user/w-p2p1`. Both must pass. Keep every file's line endings. Do not touch `.claude/skills/verify-prototype-to-production/`, which another agent is editing. Do not commit.

## Report

Under 150 words: one line per item with the file and line changed, both check results, `git diff --stat`, and every bug found and not fixed.
