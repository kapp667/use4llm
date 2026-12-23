# Test task: USE refuses a repeated annotation name or key

Role brief, read it first: `.claude/skills/use-mode/briefs/brief-tests-use.md` in the worktree. This file wins where they differ.

- <worktree> = $SCRATCH/ua/wt. The branch is checked out. The spec is $SCRATCH/ua/tests-in/spec-UA.md, with its files next to it. Work from these alone. Do not open $SCRATCH/ua/evidence.
- `bazel` is on the PATH, with a shared disk cache. 4 cores, shared with another agent: one bazel at a time.
- Skip step 4 of the role brief. The lead has the end-to-end checks.
- Skip the journey that the spec names. A later agent writes it. Claims 4 and 5 get a committed test only if ShellIT.java can run them unchanged. Say which claims have no committed test.
- Shell pairs are numbered from t275. t264 to t274 belong to another branch.
- Do not change ShellIT.java, use-core/BUILD.bazel, or any file under src/main. Another branch changes those. So add test methods to existing test classes, not new classes. If a generated BUILD file must change, stop and say so.
- Claim 3 needs all 27 places. Compare the errors with the expected list, not with a count alone.
- Claim 12 (existing models) needs no new test.
- Commit message subject: `test(use): ...`. Last line, exactly: `Co-Authored-By: Claude Sonnet 5.6 <noreply@anthropic.com>`.
- `ci/check-role-split.sh origin/TLA+ HEAD` must print ROLE SPLIT OK.
- Write the fix plan to $SCRATCH/ua/tests-in/fix-plan-UA.md.
- Run `bazel test //use-core:unit //use-gui:it_ShellIT --test_output=errors` on the base and show that only the new cases fail, for the reason that the spec gives. The cases that must stay valid pass already, except claim 7.
