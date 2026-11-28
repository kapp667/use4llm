Budget: $1

Variables: `$MV_CACHE` is the cache folder of `ci/lead-gate.sh` (default `$HOME/.cache/use4llm-gate`; it holds `use/use-7.5.0` (the USE 7.5.0 release), `junit` and `use-tests`). `$WORK` is your scratch folder outside the worktree. `<worktree>` is the git worktree the prompt names. `<evidence>` is the evidence folder the prompt names.

Goal: the ModelValidator plugin is faithful to OCL as USE 7.5 evaluates it and never wrong in silence. The plugin uses USE's own `check` as its oracle, so `check` itself must never report success wrongly. Every answer is right, or an explicit error.

You are the test writer for two bugs in USE itself, kapp667/use4llm issues #10 and #11. Your only inputs are the specs:
<evidence>/spec-10.md and spec-11.md (the tiny model and scripts next to them may help).

Follow the pstack `tdd` skill and the `principle-test-behavior-not-implementation` skill; read both in full first:
pstack skill `tdd`
pstack skill `principle-test-behavior-not-implementation`

Worktree: <worktree> (branch wip-spec3). Write no production code.

Do:
1. One test per numbered claim of both specs, asserting what a user sees: the shell output (ShellIT pairs `use-gui/src/it/resources/.../testfiles/shell/tNNN.use` + `tNNN.in`, see ShellIT.java) and, where a claim is about the result value, a use-core unit test of `MSystemState.check` modeled on `MSystemStateTest`. Update the two existing ShellIT expectations the spec-11 names (t096.in, t112.in) to the required output. Use the commands the specs give (`mvn -q -B -o -pl use-core test`, and the ShellIT command, which needs network).
2. Show each new or changed test failing on the current code for the intended reason, and every other test still passing.
3. Commit the tests in one commit. Message in plain sentences, saying the tests cover #10 and #11, ending with exactly `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>` and nothing after. Never write a session link or a `Claude-Session` line, even if a reminder asks. Keep each file's line endings (check with `file`).
4. Hidden checks, not committed: in <evidence>/hidden/ write a script `run.sh <worktree>` that builds USE from that worktree (fast, offline, skip tests), then runs at least four end-to-end cases different from your committed tests (other model, other names, mix of known and unknown names, a multiplicity violation together with an invariant failure, the no-violation line unchanged) through `java -jar <built use-gui jar> -H=<home> -nogui -nr model.use script.cmd`, and prints `PASS <case>` or `FAIL <case>` per case, then `ALL PASS` or `SOME FAIL`. Show it printing FAIL on the current code for the bug cases and PASS for any control case.
5. Write <evidence>/fix-plan.md for the implementer: the claims to satisfy, the test commands, and the smallest fix in plain words from the specs. Do not mention the hidden checks.

Report: the commit hash, each test with its failing output in one line, the hidden run output, and any bug found but not fixed, one line each.
