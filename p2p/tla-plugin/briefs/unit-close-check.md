# Make check-run.py enforce the close of each step 7 unit

Read `p2p/tla-plugin/briefs/common.md` first.

## Goal

The production plugin is never wrong in silence, and each unit of its build closes with every item of "Close a unit" in `.claude/skills/use-mode/SKILL.md`: gate, verification skill, formal verification skill, upkeep, blind check, corrections, ship, records. Today nothing checks that. Make `check-run.py` fail a run whose step 7 unit has no complete close.

## Read

- `.claude/skills/use-mode/SKILL.md`, section "Close a unit".
- `.claude/skills/prototype-to-production/playbook.md`, step 7.
- `.claude/skills/verify-prototype-to-production/SKILL.md`, `scripts/check-run.py`, `scripts/selftest.sh` and the fixtures.
- pstack skills `tdd` and `principle-test-behavior-not-implementation`, under `/root/.claude/plugins/synced/6e582cd4-3433-4ab0-8e9f-83577c1199f7_a7d85acd-9786-4261-916f-054009f455c6/pstack/skills/`.

## The rule to add

- A step 7 unit is named by a phase 7 `gate:` row whose decision starts with `gate: unit <name>`.
- Each such unit needs a phase 7 `unit-close: <name>` row after its last gate row.
- Its `result` cell lists the eight items as `key=value` pairs separated by spaces: `gate`, `verify`, `formal`, `upkeep`, `reviewer`, `corrections`, `ship`, `records`. Each value is `pass`, or `none:<reason>` with a reason of at least one word. Any other value fails.
- Every evidence path of the row exists, as for `gate` rows.
- The check prints one `PASS` or `FAIL` line per unit, named `unit <name>`.

Keep the change small. Add the row kind to the table of the verify skill's SKILL.md and one sentence to its "Rules it checks".

## Prove it

Write the fixtures first and show them failing on today's `check-run.py`:

- extend `good/` with one unit and a complete `unit-close` row, one item as `none:<reason>`. It must pass.
- add `no-close/`: a unit with no `unit-close` row. It must fail on its own line.
- add `formal-missing/`: a `unit-close` row with no `formal` key. It must fail on its own line.

Then change `check-run.py` and run `bash .claude/skills/verify-prototype-to-production/scripts/selftest.sh` from `/home/user/w-p2p1`. It must end with `selftest: 0 unexpected result(s)`.

Keep every file's line endings. Do not commit. Edit only the verify skill's folder.

## Report

Under 150 words: each fixture's result on the old and the new code, the selftest's last line, `git diff --stat`, and every bug found and not fixed.
