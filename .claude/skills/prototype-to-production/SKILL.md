---
name: prototype-to-production
description: Move a prototype to production code that reuses none of the prototype's code and carries over only what it learned. Use when a prototype has settled its hypothesis and the work turns to the real build, or when asked to productionize, harden or rewrite a prototype.
disable-model-invocation: true
---

# Prototype to production

Run the steps of [the playbook](playbook.md). This file says how to drive them.

## Start

1. Read the playbook in full.
2. Copy its nine steps into the todolist. Give each step two sub-items: its gate and its `replan` row.
3. Make a run dir. Start its `decisions.tsv` with the row kinds of the `verify-prototype-to-production` skill. The first rows are `goal`, `exit` and `copy-check`.

## At each step

1. Do the step. Delegate the writing to agents. Production agents get the handover of step 3 and never the prototype's code.
2. Run the step's gate. Copy its evidence into the run dir and log a `gate` row, or log a `deviation` row per the playbook's rule on skips.
3. When the gate fails, fix the step, or log a return to the earlier step that the failure shows wrong. Do not start the next step.
4. Tick the step only with its evidence.

## At each re-planning point

Stop at the end of each step, and at the end of each unit of step 7.

1. Compare what the step found with the plan.
2. Log one `replan` row, `kept` or `changed`, with the reason. Log one row per change.
3. Run the check and keep its output in the run dir:

       python3 .claude/skills/verify-prototype-to-production/scripts/check-run.py <run dir>

   A `FAIL` line stops the next step until you fix the failure with a new row.
4. When the playbook says a change needs the owner's word, ask the owner. Pause only the work that the change touches.

## Reply

Give the playbook's Reply line, the path of the run dir, the last output of `check-run.py`, and the next step with its gate.
