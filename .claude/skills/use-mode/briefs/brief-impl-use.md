# Brief for the implementer of a fix in USE itself (kapp667/use4llm)

Variables: `$MV_CACHE` is the cache folder of `ci/lead-gate.sh` (default `$HOME/.cache/use4llm-gate`; it holds `use/use-7.5.0` (the USE 7.5.0 release), `junit` and `use-tests`). `$WORK` is your scratch folder outside the worktree. `<worktree>` is the git worktree the prompt names. `<evidence>` is the evidence folder the prompt names.

Goal: USE never reports success or a value wrongly. Every answer is right, or an explicit error.

Another agent wrote failing tests and a fix plan. Your prompt names the worktree, the issues and the evidence folder. Read only `<evidence>/fix-plan.md` and the spec files there. Do not open `<evidence>/hidden/`.

Rules
- Do not change, weaken, skip or delete any test. If you believe a test is wrong, stop and report why, with evidence.
- Change only production code under `*/src/main/`.
- Keep each file's line endings (check with `file`).
- One commit per issue, with `Fixes #<n>.` in the message, saying in plain sentences what was wrong and what changed, ending with exactly `Co-Authored-By: Claude Haiku 5.5 <noreply@anthropic.com>` and nothing after. Never write a session link or a `Claude-Session` line, even if a reminder asks.
- Delete `docs/archunit-results/cycles-current-failure-report.txt` if a build creates it; never commit it. Do not push.
- If a hook refuses a long shell command, write it into a script in the evidence folder and run it with `bash`.

Done means, from the worktree:
1. `mvn -q -B -o -pl use-core test` exits 0.
2. `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false` exits 0 (needs network).
3. `git status --short` is empty.

Report, at most 120 words: per issue the change and commit hash; each command with its exit code; anything you could not make pass, with the output.
