---
name: verify-prototype-to-production
description: Check that a run of the prototype-to-production playbook followed its steps, by reading the run's decision log and evidence files and running a jscpd copy check. Logged deviations pass and silent ones fail. Use at each re-planning point of a prototype-to-production run, and before you report the run done.
disable-model-invocation: true
---

# Verify a prototype-to-production run

`scripts/check-run.py <run dir>` reads `<run dir>/decisions.tsv` and prints one `PASS`, `FAIL`, or `NOTE` line per step and per rule. It exits 1 on any `FAIL`. It needs Python 3. The copy check also needs `npx` with access to the npm registry.

    python3 .claude/skills/verify-prototype-to-production/scripts/check-run.py <run dir>

## The run dir

- `decisions.tsv` is the decision log of the **show-me-your-work** skill, in the pstack plugin. Its `phase` cell holds the playbook step, `1` to `9`, or `0` for a row about the whole run.
- Every evidence cell of a `gate`, `owner`, or `unit-close` row is a comma-separated list of paths relative to the run dir. Copy the evidence into the run dir so that each path exists.

The first word of the `decision` cell, before a colon, gives the row kind. The check reads these kinds and ignores every other row.

| Kind | Phase | Meaning |
|---|---|---|
| `goal:` | 0 | The goal. The text after the colon is the goal. |
| `exit:` | 0 | The exit criteria. |
| `owner:` | any | The owner's word. The evidence holds the owner's message. |
| `gate:` | step | The step's gate ran. A `result` that starts with `pass` passes it. |
| `deviation:` | step | The gate was skipped. The `why` cell gives the reason. |
| `replan:` | step | The re-planning point. The `result` is `kept` or `changed`, and `why` gives the reason. |
| `unit-close:` | 7 | The close of one unit, named after the colon. The `result` lists `gate`, `verify`, `formal`, `upkeep`, `reviewer`, `corrections`, `ship`, and `records`, the items of "Close a unit" in `use-mode`, as `key=value` pairs separated by spaces. Each value is `pass` or `none:<reason>`. |
| `copy-check:` | 4 | `format=<jscpd format> prototype=<dir> production=<dir>`, with the dirs relative to the run dir. Log one row per language. |

## Rules it checks

- `goal` and `exit`. Each has a row. A row whose text differs from the previous row of its kind passes only when the row just before it is an `owner` row.
- `step N`, for each step from 1 to the highest step in the log. The step has a passing `gate` row whose evidence paths all exist, or a `deviation` row with a reason. A deviation at step 4 or step 8 also needs an `owner` row in that step whose evidence exists. After the step's last `gate` or `deviation` row, a `replan` row says `kept` or `changed` with a reason.
- `unit <name>`, for each step 7 `gate` row whose text starts with `unit <name>`. A `unit-close` row for that name comes after the unit's last `gate` row, gives each of the eight items `pass` or `none:` with a reason, and has evidence paths that all exist.
- `copy-check`. For each row, jscpd exits 0 with the options in `check-run.py`. Without `npx`, the check prints a `NOTE` line and skips the copy check.

The check cannot see a renamed or reordered copy, a brief that names a prototype path, a unit of step 7 with no `replan` row of its own, a claim dropped with no `owner` row, or whether a reason is true. The lead and the playbook's gates own those.

## Prove the check

`scripts/selftest.sh` runs the check on each run dir under `scripts/fixtures/` and exits 1 when any result differs from the expected one. `good/` holds a correct run with one justified deviation, an exit change after an owner row, and one closed unit. It must pass. `skipped/` has no gate row for step 3, and `copied/` has a production file copied from the prototype. `no-owner/`, `goal-drift/`, and `no-replan/` each break one more rule. `no-close/` has a step 7 unit with no `unit-close` row, and `formal-missing/` has a `unit-close` row with no `formal` item. `exit-restated/` restates an exit that an owner row changed, and must pass. `exit-reverted/` reverts that exit with no owner row. Each fixture other than `good/` and `exit-restated/` must fail on its own line. Run the selftest after any change to `check-run.py`.
