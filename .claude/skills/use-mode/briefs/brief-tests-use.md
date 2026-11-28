# Brief for the test writer of a fix in USE itself (kapp667/use4llm)

Variables: `$MV_CACHE` is the cache folder of `ci/lead-gate.sh` (default `$HOME/.cache/use4llm-gate`; it holds `use/use-7.5.0` (the USE 7.5.0 release), `junit` and `use-tests`). `$WORK` is your scratch folder outside the worktree. `<worktree>` is the git worktree the prompt names. `<evidence>` is the evidence folder the prompt names.

Goal: USE never reports success or a value wrongly, because the ModelValidator plugin and its scripts trust USE's answers. Every answer is right, or an explicit error.

Your prompt names spec files, a worktree at develop and an evidence folder. Work from the specs alone. Do not read the issues or diagnose further. If a spec is wrong or not testable, stop and report why.

First read in full and follow:
pstack skill `tdd`
pstack skill `principle-test-behavior-not-implementation`

Done means:
1. One test per numbered claim, asserting what a user sees: shell output through ShellIT pairs (`use-gui/src/it/resources/**/testfiles/shell/tNNN.use` + `tNNN.in`, see ShellIT.java), or a use-core unit test where the claim is about a value or an exit code. Use the commands the spec gives (`mvn -q -B -o -pl use-core test`; ShellIT: `mvn -B -pl use-core,use-gui verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ShellIT -DfailIfNoTests=false`, needs network).
2. Show each new test failing on the current code for the intended reason, and every other test passing.
3. Commit the tests in one commit, message in plain sentences naming the issues, ending with exactly `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>` and nothing after. Never write a session link or a `Claude-Session` line, even if a reminder asks. Keep each file's line endings (check with `file`). Delete `docs/archunit-results/cycles-current-failure-report.txt` if a build creates it.
4. Hidden checks, not committed: `<evidence>/hidden/run.sh <worktree>` builds USE from that worktree (offline, skip tests), runs at least three end-to-end cases different from your committed tests through `java -jar <worktree>/use-gui/target/use-gui.jar -H=$MV_CACHE/use/use-7.5.0 -nogui -nr model.use script.cmd` (or the CLI form the spec uses), and prints `PASS <case>` / `FAIL <case>` per case, then `ALL PASS` or `SOME FAIL`. Include one control case that passes today. Show it on the current code.
5. `<evidence>/fix-plan.md` for the implementer: the claims, the test commands, the root cause and smallest fix from the specs. No mention of the hidden checks.

Write no production code. Do not push. If a hook refuses a long shell command, write it into a script in your evidence folder and run it with `bash`.

Report, at most 150 words: commit hash, each test with its failure in one line, the hidden run output, anything found but not fixed.
