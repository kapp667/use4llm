Extends pstack skills/poteto-mode/playbooks/bug-fix.md, skills/tdd/SKILL.md.

# Fix a bug with three roles

**You own the lot and its gate. Three agents write its spec, its tests and its code.**

Use the cheapest model that does each role well, as `reference/roles.md` sets it. Spend on the
spec: every later role works from it, and a gap in it costs a failed implementation downstream.
A feature follows the same roles as a bug: the spec measures today's behavior and states the
required behavior as claims. The ModelValidator's gate, `ci/gate.sh`, is in
`briefs/brief-common.md`. TLA+ work uses its own gate, named in its briefs.

1. **Spec writer.** It reproduces the bug on the real tool and writes the
   spec, which is the only input of the next role. The spec gives the behavior USE gives, with
   the USE output that shows it, and the behavior the plugin must give: the right value, or the
   ERROR text. Each expected behavior is a claim a test can check, with its input and its
   expected output. The spec also gives the root cause, found per Fix Root Causes and named by
   file, method and line, and the smallest fix in plain words. It writes no code in the worktree.
   It tries its fix in a scratch copy, runs the repro, and saves the tried diff as
   `<evidence>/fix-<n>.diff`: an untried fix missed a second root cause once and cost a second
   implementer.
2. **Test writer.** From the spec alone, it follows the pstack `tdd` skill
   and the `principle-test-behavior-not-implementation` skill. It commits a failing JUnit test
   on its own, shown failing for the intended reason. It also writes the end-to-end journeys
   as hidden checks, shown failing on the base branch. It writes no production code.
3. **Implementer.** It gets the spec, the JUnit tests and the tried diff, never the journeys. It
   applies the diff first, and writes its own fix only where the diff fails a test. It runs
   `ci/gate.sh` without journeys until every gate passes. It changes production code only. It
   never edits, weakens, skips or deletes a test. When it thinks a test is wrong, it stops and
   reports why.
   Before you start the implementer of a change to USE, run
   `prototypes/use-to-tla/ci/tests-on-tried-diff.sh <worktree> <tried diff> <scratch dir>`. It runs
   the new tests against the spec's tried diff and prints ALL PASS, or the expected lines that
   differ. A failure means a wrong test or a wrong diff, so it goes back to the test writer. For a
   plugin unit, set `EXTRA_TARGETS="//plugins/TlaPlugin:unit //plugins/TlaPlugin:it"` in the
   environment of that script, so that the plugin's own targets run on the tried diff too.
4. **You verify.** Run `ci/gate.sh` with the hidden journeys on the implementer's worktree, and
   read the diff. The check is a script, so it costs no agent. A failing gate goes to a fresh
   implementer with the gate output. When two implementations fail the same gate, Attack the
   Premise: the premise is the spec or the test, so the lot goes back to the spec writer.

The implementer cannot see the journeys, so a fix that passes them was written for the issue,
not for the checks.

Hidden checks stay hidden until their unit is merged:

- While a unit is open, keep its hidden checks in your scratch folder, under
  `<unit>/evidence/hidden/`. They stay outside every checkout an implementer gets, and no
  implementer brief names that folder. Run them yourself from there.
- Once the unit is merged, save its hidden checks, its Markdown evidence and the evidence files
  that the decision log cites with
  `prototypes/use-to-tla/ci/save-unit.py <unit scratch dir> <unit name> [decision log]`, in the
  same change that closes the unit. The script does not save per-unit briefs or other raw
  outputs. It replaces local paths and proxy settings, and refuses a file that still holds a
  local path. A hidden check of a closed unit tells a later implementer nothing about its own unit.
- Give each hidden check a public journey in the unit's verification skill, and name it in the
  check's header with a line `# Public journey: <path>[#<case>]`. `check-run.py` fails the unit
  close of a hidden check without that line, and CI runs `check-run.py` on the plugin run.
- While the unit is open, push its records to a side branch with
  `prototypes/use-to-tla/ci/save-open-unit.sh`, as the protocol's "Branches" section says.

One agent never writes both the tests and the code. When a lot mixed the roles, set its commit
aside, show it to no later agent, and restart the lot at the spec writer on a fresh copy of the base branch.

**Reply:** what was broken, the root cause, the fix, the gate output with the hidden checks, and
each bug found and not fixed with its issue.
