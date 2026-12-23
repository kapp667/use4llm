# Verification task: USE refuses a repeated annotation name or key

S = $SCRATCH. Worktree: S/ua/wt, branch claude/use-annotations-1798026190, with the tests and the fix committed. Work and commit there. Do not push.

Read in full first: `.claude/skills/use-mode/playbooks/use-change.md`, `.claude/skills/use-mode/playbooks/upkeep.md`, `.claude/skills/bazel-reference/SKILL.md`, and the pstack skills `maintain-verification-skill`, `create-formal-verification-skill`, `technical-writing` and `unslop`. The spec is S/ua/impl-in/spec-UA.md, with its models in S/ua/tests-in. Do not open S/ua/evidence.

## Goal

Every tool of this fork is never wrong in silence. It gives the right answer, or it refuses with an explicit message. The promise to check: no annotation and no key that the modeller wrote is lost without a message.

## Deliver

1. **verify-use.** A feature file `features/annotations.md`, its line in `features/README.md`, and the journey `journeys/annotation-repeated` (claims 4 and 5 of the spec: the refusal, its positions, `open` in a running shell with the loaded model and its object kept, and the exit status). Add a second journey for what stays valid (claims 7 to 11) only if the first cannot show it. An absolute path in the transcript must be normalized or avoided: see how the journey `load-error` does it. The transcript is checked by hand against the spec before it becomes the expectation. The feature file names the limit of issue 335: a repeat in an imported file. Another unit fixes that one, so write the sentence so that it is easy to remove.
2. **A formal skill `verify-annotations`**, in the form of a small existing one such as `verify-exit-status` or `verify-constants`. The spec's section "Formal check" gives the promise, the scope (27 places, 15 lists of names and 15 lists of keys for each) and the two broken variants. One script runs all cases through the real USE jar in as few USE processes as it can, and compares with a Python model of the rule. Both broken variants must fail, each on the cases that the spec predicts. Say in the skill what the check does not cover. Give it a coverage record and a sync commit.
3. **Registration.** The skill runs in the build like its siblings (`plugins/use-skill-checks`, `build/model.toml`, then `bazel run //tools/buildgen` and `bazel run //tools/buildgen -- check`). Never edit a BUILD file by hand. Find every list that names the sibling skill, and add the new one where it belongs.
4. **Other skills made STALE by this change.** Run `ci/verification-sync.sh`. For each STALE skill, read the diff of its covered files, rerun it, and move its sync commit only when it passes. Say why its model still holds. If the change makes a claim of another skill false, correct the claim.

## Limits

- Change nothing under src/main, and no test of USE or of the TLA+ plugin. The one test file you may change is `plugins/use-skill-checks/src/test/java/org/tzi/use/skillchecks/UseSkillChecksIT.java`, to register the skill. `ci/test-check-inputs.sh` also lists the sibling. If a check shows a defect in the fix, stop and report it.
- Keep each script run to about a minute.
- Everything committed is plain English with no local path, no session link, no cost and no story of who did what.
- Commits: the journey and feature, the formal skill with its registration, and the sync commits, each on its own. A sync commit id must name a commit that exists on this branch after the fix. Last line of each message, exactly: `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`.
- `bazel` is on the PATH. 4 cores, shared with other agents: one bazel at a time.

## Done

- `.claude/skills/verify-use/scripts/prove.sh` prints ALL PASS, or the new journeys pass with `drive.sh` if a missing USE release blocks the rest. Say which.
- The formal check passes on the branch's jar and fails on each broken variant. Quote the lines.
- `bazel test` passes on the new target, on each target whose skill you touched, on `//docs:target_table_test` and on `//ci:links_test`, `//ci:lint_test` if they exist.
- `ci/verification-sync.sh`, `ci/hygiene.sh` and `ci/check-role-split.sh origin/TLA+ HEAD` pass.
- `git status --short` is empty.

Report in at most 300 words: the commits, what each new check covers and what it does not, the broken-variant results, each command with its result, and each defect found and not fixed.
