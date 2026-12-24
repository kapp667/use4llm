Extends pstack skills/poteto-mode/playbooks/opening-a-pr.md, skills/poteto-mode/playbooks/shipping.md.

# Close a unit

**You own what lands. A unit is done only when every item below holds.** Each item points to the
file that defines it.

1. **Gate.** You run the gate with the hidden checks, and you read the diff: its size, the line endings, and the role split (`ci/check-role-split.sh`). See `playbooks/fix.md`.
2. **Verification skill.** For a change to USE, the unit's verification agent adds the feature file and the journey with pstack `create-verification-skill` or `maintain-verification-skill`, proved end to end. See `playbooks/use-change.md`.
3. **Formal verification skill.** The same agent adds the formal check with pstack `create-formal-verification-skill` or `maintain-formal-verification-skill`: every case of a stated scope, a broken variant that fails, the coverage record and the sync commit. A unit of the TLA+ plugin always has both skills. Any other unit with no formal check logs why.
4. **Upkeep.** `bazel test //plugins/use-skill-checks:it` passes. A STALE formal skill and a NOTE from `verify-use` go through `playbooks/upkeep.md`.
5. **Blind check.** A TLA+ unit gets its `tla-reviewer` pass, handled as `.claude/agents/tla-reviewer.md` says.
6. **Corrections.** Each owner correction during the unit went through pstack `correct`: the fix, the rule in `reference/rules.md` or in `SKILL.md`, and its enforcement. Read the log's new rows for a correction that happened twice.
7. **Ship.** The draft PR to `TLA+` is green in CI and merged. `save-unit.py` saves the hidden checks, the Markdown evidence and the evidence files that the decision log cites in the same change.
8. **Records.** The protocol box is ticked with its evidence, the log has the unit's rows, and `RESUME.md` and the handoff are current. No PR to `TLA+` stays open before the next unit starts.

## A red gate

When a gate fails in CI, follow these steps in order. Do not rerun the gate before step 3.

1. **Read the failure in the log.** Name the failing step, the test target or check, and the lines
   it printed. Write the failure in one line before you change anything. A cause you did not read
   in the log is a guess.
2. **Prove the fix on what failed, and nothing wider.** Run by hand only the targets that failed,
   named one by one, such as `bazel test //plugins/ModelValidator:unit_TestSuite`. Give each target
   the flags that CI gives it: `--config=host` for a host test and `--config=ci` for the others.
   Then run only the fast checks whose inputs the fix changed: `ci/hygiene.sh`,
   `ci/verification-sync.sh`, and `buildgen check` after a change to `build/model.toml`. Never run
   a suite, a package pattern such as `//...`, or a script that runs as long as the gate. Such a
   run pays for the gate twice. Prove a timeout fix with the test's own time under its new limit,
   not with an older time.
3. **Rerun the gate.** Push only once every failed check passes by hand. Dispatch a Full run only
   once the PR gate is green on the fix. Rerun a gate unchanged only once, and only for a flake
   whose log shows a runner or network fault.

Failure mode: a timeout fix pushed without running the test under its new limit fails the gate
again. A fix that changes a file a verification skill covers fails the gate on
`ci/verification-sync.sh`, a check that takes seconds by hand. A Full run dispatched before the PR
gate passes is wasted when the gate fails.

## Shipping

- Work in kapp667/use4llm, which holds USE and its bundled plugins. kapp667/use4llm-plugins is
  frozen and takes no new PR.
- Start each worktree from a freshly fetched `origin/develop`. During experimental work it is
  `origin/TLA+`, which already has `develop` merged in.
- Push each unit to its own `claude/<topic>-<ts>` branch and open one draft PR for it, with the
  headings Why, Decision and reasons, What changed, Verification, Found, not fixed. CI on that PR
  is the unit's gate. Merge the PR once CI is green. A unit that changes both USE and a plugin
  is still one PR.
- The commit is the unit of proof: a small change with the targeted check that proves it, run on
  that commit alone. The PR is the unit of delivery. It groups commits that are already proved,
  and its CI confirms them once. The number of PRs does not follow the number of commits.
- A PR runs only the checks whose inputs its diff changed. Dispatch a Full run only for a change
  to the build, or to files that only the Full run checks. Never dispatch one for a change to
  Markdown alone.
- Collect changes to Markdown and skills on one docs branch while the work goes on. Open a single
  docs PR when that round of changes is done, never one PR per document.
- On an experimental branch, such as `TLA+`, the rules on branches, merges, PR
  targets and scope are in `prototypes/use-to-tla/TLA-PROTOCOL.md`, sections "Branches" and
  "Push guard".
- Open an issue for each bug found and not fixed.
- Privacy: no session links, no local paths and no personal data in commits, PRs, issues or
  files. AI mentions are fine. A commit message ends with a `Co-Authored-By: Claude <model>`
  line only. `.claude/hooks/privacy-gate.sh` checks each push and each GitHub post.

**Reply:** each item with its evidence, the PR and its CI result, and the issues opened.
