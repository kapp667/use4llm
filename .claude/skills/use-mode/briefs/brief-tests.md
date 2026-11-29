# Brief for the test writer of a ModelValidator fix (kapp667/use4llm-plugins)

Variables: `$MV_CACHE` is the cache folder of `ci/lead-gate.sh` (default `$HOME/.cache/use4llm-gate`; it holds `use/use-7.5.0` (the USE 7.5.0 release), `junit` and `use-tests`). `$WORK` is your scratch folder outside the worktree. `<worktree>` is the git worktree the prompt names. `<evidence>` is the evidence folder the prompt names.

Goal: the ModelValidator plugin is faithful to OCL as USE 7.5 evaluates it and never wrong in silence. Every verdict or answer is right, or an explicit ERROR. A WARN followed by a verdict counts as silent.

Your prompt names a spec file, a worktree at develop and an evidence folder. Work from the spec alone. Do not read the issue or diagnose further. If the spec is wrong or not testable, stop and report why.

Before you write a test, read the pstack skills `tdd` and `principle-test-behavior-not-implementation`, and follow them.

Done means:
1. **JUnit tests**, one per numbered claim of the spec, under `ModelValidator/trunk/test`, registered in the package's `TestSuite`. Copy the style of a nearby test (for example `KodkodValidateCmd_Test.java` in `transform/ocl`). Keep each file's line endings (`file <path>`; most are CRLF with tabs). Show that the new tests fail on develop for the reason the spec gives, and that the "must keep working" tests pass. Commit the tests alone. The message says what behavior they check and ends with exactly `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. Never write a session link or a `Claude-Session` line.
2. **Hidden journeys**, one or more, at `<evidence>/hidden/<name>/`: `model.use`, `journey.cmd` (USE shell commands, ending with `exit`), any properties file it names, and `judge.args` (the options of `.claude/skills/verify-modelvalidator/scripts/judge.sh`, quoted as in a shell, for example `--expect SAT --require 'INFO: true'`). Read that skill's SKILL.md for the judge options. Show each journey FAIL on develop with `ci/run-journeys.sh <worktree> <out> <evidence>/hidden`, and read the judge output to check it fails for the bug, not for a format mistake.
3. **Fix plan**: copy the spec's root cause and smallest-fix sections to `<evidence>/fix-plan-<n>.md`. It must not mention the journeys.

Write no production code. Work only in your worktree. Do not push. With W=$MV_CACHE, run JUnit with `ci/build-and-test.sh $W/use/use-7.5.0 $W/junit <out>`. If a long shell command is refused by a hook, write it into a script under `$WORK` and run it with `bash`.

Report: commit hash, each test with its failure message on develop, each journey with its FAIL lines, and anything found but not fixed, one line each.
