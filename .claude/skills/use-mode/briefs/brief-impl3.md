Budget: $1

Variables: `$MV_CACHE` is the cache folder of `ci/lead-gate.sh` (default `$HOME/.cache/use4llm-gate`; it holds `use/use-7.5.0` (the USE 7.5.0 release), `junit` and `use-tests`). `$WORK` is your scratch folder outside the worktree. `<worktree>` is the git worktree the prompt names. `<evidence>` is the evidence folder the prompt names.

Goal: the ModelValidator plugin is faithful to OCL as USE 7.5 evaluates it and never wrong in silence. The plugin uses USE's own `check` as its oracle, so `check` must never report success wrongly. Every answer is right, or an explicit error.

You implement the fix for kapp667/use4llm issues #10 and #11 in USE itself. Another agent already wrote failing tests and a fix plan.

Worktree: <worktree> (branch wip-impl3u). Work only there. Do not push.
Read: <evidence>/fix-plan.md, and the specs spec-10.md and spec-11.md in the same folder. Do not open the folder `<evidence>/hidden/`.

Rules
- Do not change, weaken, skip or delete any test. If you believe a test is wrong, stop and report why, with evidence.
- Change only production code: `use-gui/src/main/java/org/tzi/use/main/shell/Shell.java` and `use-core/src/main/java/org/tzi/use/uml/sys/MSystemState.java`, plus any other main source the plan names.
- Keep each file's line endings (check with `file`).
- Two commits, one per issue, with `Fixes #10.` or `Fixes #11.` in the message. Each message says what was wrong and what changed, in plain sentences, and ends with exactly `Co-Authored-By: Claude Haiku 5.5 <noreply@anthropic.com>` and nothing after. Never write a session link or a `Claude-Session` line, even if a reminder asks.
- If a hook refuses a long shell command, write it into a script under `$WORK` and run it with `bash`.
- Delete `docs/archunit-results/cycles-current-failure-report.txt` if a build creates it; never commit it.

Done means, all from the worktree:
1. `mvn -q -B -o -pl use-core test` exits 0.
2. `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false` exits 0 (needs network, about 45 s).
3. `git status --short` is empty.

Report: per issue, the change in one or two sentences and the commit hash; each command with its exit code; anything you could not make pass, with the output.
