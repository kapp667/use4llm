# Brief for a red-issue fix in kapp667/use4llm-plugins

Variables: `$MV_CACHE` is the cache folder of `ci/lead-gate.sh` (default `$HOME/.cache/use4llm-gate`; it holds `use/use-7.5.0` (the USE 7.5.0 release), `junit` and `use-tests`). `$WORK` is your scratch folder outside the worktree. `<worktree>` is the git worktree the prompt names. `<evidence>` is the evidence folder the prompt names.

Goal: the ModelValidator plugin is faithful to OCL as USE 7.5 evaluates it and never wrong in silence. Every verdict or answer is right, or an explicit ERROR. A WARN followed by a verdict counts as silent.

Your prompt names the issues and your worktree. Read each issue with `curl -s https://api.github.com/repos/kapp667/use4llm-plugins/issues/<n>`. For each: reproduce it, find the root cause, fix it there, so the outcome is right or an explicit ERROR, as USE's semantics call for. Do the cheapest issue first. If one is out of reach in budget, leave it and report your trace.

Split of roles (overrides anything below that says you write the fix)
- You are the test writer. You diagnose and write the failing tests. You do not write the production fix: another agent implements it from your tests.
- Deliver, per issue: the failing JUnit test committed alone (run it, show it fails for the intended reason), the end-to-end journey files (command file, properties, judge options) under the evidence folder with its FAIL on develop, and a file `<evidence>/fix-plan-<n>.md` with the root cause (file, method, line), the measured evidence, and the smallest fix in plain words, plus which gates the fix must pass.
- Leave no production code change in the worktree.
- Journey format (the implementer never sees these, they are hidden checks): one folder per journey at `<evidence>/hidden/<name>/` with `model.use`, `journey.cmd` (ends with `exit`), `judge.args` (the `judge.sh` options on one line, for example `--expect SAT`) and any properties file the cmd names. Show it FAIL on develop with `ci/lead-gate.sh <worktree> <out> <evidence>/hidden` (the journey lines must say FAIL; the other gates pass on develop).
- The fix plan must not quote the hidden journeys.

Rules
- Work only in your worktree. Do not push. Do not touch other worktrees.
- Check each Java file's line endings (most are CRLF with tabs, some LF) and keep them.
- Per issue: a failing JUnit test first (under ModelValidator/trunk/test, registered in its package's TestSuite), committed alone. Then the fix, with `Fixes #<n>.` in its message.
- Commit messages end with exactly `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` and nothing after. Never write a session link or a `Claude-Session` line anywhere.
- If a long shell command is refused by a hook, write it into a script under `$WORK` and run it with `bash`.

Gates, with W=$MV_CACHE (USE in $W/use/use-7.5.0, JUnit jars in $W/junit, corpora $W/use/use-7.5.0/examples and $W/use-tests)
1. `ci/build-and-test.sh $W/use/use-7.5.0 $W/junit <out>` passes. Each new test failed before its fix (show the run).
2. `ci/oracle/run.sh` then `ci/oracle/compare.sh` on both corpora (read their headers for arguments). Explain each changed verdict, or report none.
3. `ci/translation-oracle/run.sh $W/use/use-7.5.0 $W/junit <out>` prints OK. If the fix changes it on purpose, run with `--update`, explain each changed row, and commit the new expected files with the fix.
4. One end-to-end journey per fixed issue with `.claude/skills/verify-modelvalidator` (scripts setup.sh, drive.sh, judge.sh; read its SKILL.md). Judged PASS on your fix and FAIL on a build of develop.

Put evidence under the folder your prompt names.

Report: per issue, the root cause with measured evidence, the fix, commit hashes; each gate command with its exit code; anything found but not fixed (one line each, so an issue can be opened).
