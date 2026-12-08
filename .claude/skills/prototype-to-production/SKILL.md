---
name: prototype-to-production
description: Move a prototype to production code that reuses none of the prototype's code and carries over only what it learned. Use when a prototype has settled its hypothesis and the work turns to the real build, or when asked to productionize, harden or rewrite a prototype.
disable-model-invocation: true
---

# Prototype to production

Run the steps of [the playbook](playbook.md). Where the repository has a lead procedure, such as `use-mode`, that procedure comes first and this playbook runs inside it, as its "Order of procedures" says.

## Start

1. Follow the pstack **poteto-mode** skill. Read its SKILL.md in full before step 1. Its principles, model choices and agent kickoff apply to every step.
2. Read the playbook in full.
3. Copy its nine steps into the todolist. Give each step two sub-items: its gate and its `replan` row.
4. Make a run dir. Start its `decisions.tsv` with the row kinds of the `verify-prototype-to-production` skill. The first rows are `goal` and `exit`.

## At each step

1. Do the step. Delegate the writing to agents. Production agents get the handover of step 3 and never the prototype's code.
   Before you brief an agent for a design or a verification task, walk the poteto-mode skill: match the task to its playbook, skills and principle skills, and name each in the brief. Keep the choices in one skills map in the run dir.
2. Run the step's gate. Copy its evidence into the run dir and log a `gate` row, or log a `deviation` row per the playbook's rule on skips.
3. Tick the step only with its evidence.

## At each re-planning point

Run the check and keep its output in the run dir:

    python3 .claude/skills/verify-prototype-to-production/scripts/check-run.py <run dir>

A `FAIL` line stops the next step until you fix the failure with a new row.

## Reply

Give the playbook's Reply line, the path of the run dir, the last output of `check-run.py`, and the next step with its gate.
