Extends pstack skills/poteto-mode/worker.md.

# Common brief for a ModelValidator fix

Variables: `$MV_CACHE` is the cache folder of `ci/lead-gate.sh` (default `$HOME/.cache/use4llm-gate`; it holds `use/use-7.5.0` (the USE 7.5.0 release), `junit` and `use-tests`). `$WORK` is your scratch folder outside the worktree. `<worktree>` is the git worktree the prompt names. `<evidence>` is the evidence folder the prompt names.

## Goal

The ModelValidator plugin is faithful to OCL as USE 7.5 evaluates it and is never wrong in
silence. Every verdict or answer is right, or an explicit ERROR. A WARN followed by a verdict
counts as silent. A SAT verdict is proved only when USE's `check` accepts the state.
The plugin is `plugins/ModelValidator/trunk` in kapp667/use4llm, the repository that also holds USE.

## Your workspace

- You work in your own git worktree of kapp667/use4llm, based on a freshly fetched `origin/TLA+`. Make your commits there. Do not push, do not open a PR, and do not touch GitHub.
- Make your role's commit only. End its message with this line:
  Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
- Commit messages and code hold no local paths, no session or model names, and no notes on how the work was produced.

## Files and traps

- Java files use CRLF line endings and tabs. Edit with the Edit tool or with a Python script that keeps `\r\n`. Never use sed on a Java file. Create a new Java file by writing LF text and converting it to CRLF with Python.
- Tests are JUnit 4 in `plugins/ModelValidator/trunk/test/org/tzi/use/kodkod/transform/ocl/`. A new test class must be added to `TestSuite.java` in that folder. Good patterns are `EmptyDomainAttribute_Test.java` (verdict through `OutcomeRecorder` and `TestSpecifications.configure(TestSpecifications.transform(spec), properties)`) and `OclAnyAttribute_Test.java` (capture of log output, and `PluginShell` to run a real `mv` command and `check`).
- Assert what a user sees: the verdict, an ERROR in the log, or the result of USE's `check`. Do not assert on private helpers.

## Build, test and oracle

Prebuilt inputs, read-only, in `$MV_CACHE` (`ci/lead-gate.sh` fills it): `use` (USE 7.5.0 release) and `junit` (JUnit jars). Write your outputs to a new folder of your own under `$WORK`, named after your issue.

- Full build and suite, from the worktree root, about 2 minutes:
  `ci/build-and-test.sh $MV_CACHE/use $MV_CACHE/junit $WORK/<your folder>/out > $WORK/<your folder>/suite.log 2>&1; grep -E "^OK|^Tests run|^[0-9]+\) " $WORK/<your folder>/suite.log`
  Run it on `TLA+` before your change. The `OK` count it prints there is your baseline.
- Oracle on a folder of `.use` models, which runs `mv -validate` and then USE's `check` on each solution:
  `ci/oracle/run.sh $MV_CACHE/use $WORK/<your folder>/out <model folder> $WORK/<your folder>/oracle`
  Put your repro model in a folder of its own and run the oracle on it before and after the fix. The jar comes from the build step above.

## Gates

`ci/gate.sh` runs every gate and prints one PASS or FAIL line per gate: the JUnit suite, the
corpus oracle on both corpora, the OCL translation oracle, and, when it is given a journeys
folder, the journeys judged with `.claude/skills/verify-modelvalidator`. Read its header for the
arguments and the journey format. A run counts only after the script prints `ALL GATES PASS`.
`ci/lead-gate.sh <worktree> <out dir>` runs it with the USE release, the JUnit jars and the USE test corpus fetched into `$MV_CACHE`, and with the journeys in `ci/journeys`, so a fresh clone reruns the whole lead gate with one command.
Before you trust a changed gate, run it on `TLA+` and see each gate pass there.

## Tool hooks in this session

A pstack hook can refuse a Write, Edit or Bash call and ask you to read a skill file first. Read the named file with the Read tool, in full, then make the same call again. The hook refuses each rule at most 3 times. For long shell commands, write a script into your own folder under `$WORK` with Write, then run `bash <script>`.

## Your report, at most 200 words

Your commit hash, the root cause, the fix, the suite result before and after (the failing test names, then `OK (N tests)`), the oracle rows of your repro before and after, and any related defect you found but did not fix.
