# Test task: a USE model whose import has an error does not load (issue 335)

Role brief, read it first: `.claude/skills/use-mode/briefs/brief-tests-use.md` in the worktree. This file wins where they differ.

- <worktree> = $SCRATCH/im/wt. The branch is checked out. The spec is $SCRATCH/im/tests-in/spec-335.md, with its files in repro-335 next to it. Work from these alone. Do not open $SCRATCH/im/evidence or work-spec.
- `bazel` is on the PATH, with a shared disk cache. 4 cores, shared with other agents: one bazel at a time.
- Skip step 4 of the role brief. The lead has the end-to-end checks.
- Write no journey. Claims 1, 2 and 14 need the exit status, and a later agent covers them. Say which claims have no committed test.
- Copy the shell pairs t280 to t284 and their imports/ files. Read each expected transcript against the spec before you copy it. Add the line to t32_imports.fail that the spec gives.
- Claims 1, 3 to 10, 12, 17, 18, 20 and 21: add methods to USECompilerTest, as the spec says. Compare whole messages in order, not a count.
- Do not change ShellIT.java, use-core/BUILD.bazel, or any file under src/main. Another branch changes those. Add test methods to existing classes, not new classes. If a generated BUILD file must change, stop and say so.
- Commit subject: `test(use): ...`. Last line, exactly: `Co-Authored-By: Claude Sonnet 5.6 <noreply@anthropic.com>`. `ci/check-role-split.sh origin/TLA+ HEAD` must print ROLE SPLIT OK. Do not push.
- Write the fix plan to $SCRATCH/im/tests-in/fix-plan-335.md.
- Run `bazel test //use-core:unit //use-gui:it_ShellIT --test_output=errors` on the base and show that only the cases the spec calls refused or corrected fail, each for the reason that the spec gives. The "Unchanged" cases pass already.

Report in at most 200 words: the commit, the new cases with their count, the failures on the base in one line each, the claims without a committed test, and anything found and not fixed.
