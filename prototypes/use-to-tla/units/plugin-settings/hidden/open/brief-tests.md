# Test task: no setting written for the TLA+ plugin is lost without a message

Role brief, read it first: `.claude/skills/use-mode/briefs/brief-tests-plugin.md` in the worktree. This file wins where they differ.

- <worktree> = $SCRATCH/ps/wt (detached at a fresh origin/TLA+; commit there, the lead takes the commit). The spec is $SCRATCH/ps/tests-in/spec-PS.md. Its models are next to it in repro/. Work from these alone. Do not open $SCRATCH/ps/evidence.
- `bazel` is on the PATH, with a shared disk cache. 4 cores, shared with other agents: one bazel at a time. TLC jar: $SCRATCH/repro/tla2tools.jar.
- Hidden checks exist already. Skip step 2 of the role brief. Write no journey: a later agent does.
- The gate line of H12 does not change, and coverage.tsv gets no row.
- Write one test per claim, PS-1 to PS-14, in new classes of your own under `src/test/java/org/tzi/use/tla/`. Do not add tests to VerdictFileTest, VerdictClaims or VerdictGeneratedAndUsageTest: another branch splits them. Do not call their helpers either.
- Each test class is a Bazel target with a 300 s limit in CI, and CI is slower than this machine. Keep each class under about 60 s alone here. Group the claims so that one class does not start USE and TLC more than about 25 times. Where a claim is about a refusal before TLC, do not pass -check, or let the refusal stop the run first. PS-14's scan of 381 models is not a test: cover a few representative models.
- Test each claim's near misses too: names that must be refused, names that must be left alone, a foreign key with a foreign value.
- Existing expectations that change: apply the parts of $SCRATCH/ps/tests-in/texts-PS.diff that are under plugins/TlaPlugin/src/test. Leave out its changes to .claude/skills and tools/, which the lead applies. Read each hunk against the spec first, and report a hunk that the spec does not explain.
- The model and the files generated from it (RefusalCode.java, useplugin.xml, components.tsv, entries.tsv, effect-jdk.tsv) are the lead's. A test must compile on the base, so name the new code `SETTING_NOT_READ` as text, not as an enum constant.
- New classes need `bazel run //tools/buildgen` and then `bazel run //tools/buildgen -- check`.
- Commit subject: `test(tla): ...`. Last line, exactly: `Co-Authored-By: Claude Sonnet 5.6 <noreply@anthropic.com>`.
- Show each new test failing on the base for the reason that the spec gives, and the keep-working cases passing. Say which existing tests now fail on the base because their expected text changed.
- Write the fix plan to $SCRATCH/ps/tests-in/fix-plan-PS.md.

If the spec is wrong or cannot be tested, stop and say why. Report in at most 250 words: the commit, each class with its number of tests and its time, the failures on the base in one line each, the hunks left out, and anything found and not fixed.
