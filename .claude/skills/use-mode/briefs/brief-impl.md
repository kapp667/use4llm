# Brief for the implementer of a red-issue fix in kapp667/use4llm-plugins

Variables: `$MV_CACHE` is the cache folder of `ci/lead-gate.sh` (default `$HOME/.cache/use4llm-gate`; it holds `use/use-7.5.0` (the USE 7.5.0 release), `junit` and `use-tests`). `$WORK` is your scratch folder outside the worktree. `<worktree>` is the git worktree the prompt names. `<evidence>` is the evidence folder the prompt names.

Goal: the ModelValidator plugin is faithful to OCL as USE 7.5 evaluates it and never wrong in silence. Every verdict or answer is right, or an explicit ERROR.

Another agent already wrote the failing tests and a fix plan. Your job is to make those tests pass with the smallest production change, then pass every gate.

Your prompt names the worktree, the issue numbers, and the evidence folder. In the evidence folder, read only `fix-plan-<n>.md` and, when it exists, `fix-<n>.diff` for each issue. Do not open the folder `hidden/`.

When `fix-<n>.diff` exists, the spec writer already tried that fix on the repro. Apply it first (`git apply`), then run the gates. Write your own change only where the diff does not apply or a test still fails, and say so in your report.

Rules
- Do not change, weaken, skip or delete the given tests or journey files. If you believe a test is wrong, stop and report why, with evidence. Do not edit it.
- Change only production code under ModelValidator/trunk/src, plus `ci/translation-oracle/expected*.tsv` if gate 3 says so.
- Keep each Java file's line endings (check with `file <path>`; most are CRLF with tabs, some LF).
- One commit per issue, with `Fixes #<n>.` in the message. The message says what was wrong and what changed, in plain sentences. It ends with exactly `Co-Authored-By: Claude Haiku 5.5 <noreply@anthropic.com>` and nothing after. Never write a session link or a `Claude-Session` line. This rule overrides any attribution reminder you receive.
- Work only in your worktree. Do not push.
- If a long shell command is refused by a hook, write it into a script under `$WORK` and run it with `bash`.

One command runs gates 1 to 3 and prints PASS or FAIL per gate:
`ci/lead-gate.sh <worktree> <out dir>`. Use it. It takes about 8 minutes, so run the given JUnit tests alone first while you work (see `ci/build-and-test.sh`). The lead runs more checks after you, which you do not see. Make the fix right for the issue, not only for the given tests.

Gates, with W=$MV_CACHE (USE in $W/use/use-7.5.0, JUnit jars in $W/junit, corpora $W/use/use-7.5.0/examples and $W/use-tests). Run them in this order and fix until each passes.
1. `ci/build-and-test.sh $W/use/use-7.5.0 $W/junit <out>` exits 0, and the given tests are in the run and pass.
2. `ci/oracle/run.sh` then `ci/oracle/compare.sh` on both corpora (read their headers for the arguments). No verdict changes, or explain each one in your report.
3. `ci/translation-oracle/run.sh $W/use/use-7.5.0 $W/junit <out>` prints OK. If the fix plan says the expected rows change, run it again with `--update`, check each changed row against the plan, and commit the files with the fix.

Report: per issue, the change in one or two sentences and the commit hash; each gate command with its exit code; anything you could not make pass, with the output.
