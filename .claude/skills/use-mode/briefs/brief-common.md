# Common brief for a ModelValidator fix

Variables: `$MV_CACHE` is the cache folder of `ci/lead-gate.sh` (default `$HOME/.cache/use4llm-gate`; it holds `use/use-7.5.0` (the USE 7.5.0 release), `junit` and `use-tests`). `$WORK` is your scratch folder outside the worktree. `<worktree>` is the git worktree the prompt names. `<evidence>` is the evidence folder the prompt names.

Goal of the project: the ModelValidator plugin (repository kapp667/use4llm-plugins, folder `ModelValidator/trunk`) must be faithful to OCL as USE 7.5 evaluates it. It must never give a wrong verdict silently. Each verdict is either right or an explicit refusal (an ERROR). A WARN followed by a verdict counts as a silent verdict.

## Your workspace

- You work in your own git worktree of use4llm-plugins, based on `origin/develop`. Make your commits there. Do not push, do not open a PR, and do not touch GitHub.
- Make two commits: first a test that fails before the fix, then the fix. End each commit message with these two lines:
  Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
- Commit messages and code hold no local paths, no session or model names, and no notes on how the work was produced.

## Files and traps

- Java files use CRLF line endings and tabs. Edit with the Edit tool or with a Python script that keeps `\r\n`. Never use sed on a Java file. Create a new Java file by writing LF text and converting it to CRLF with Python.
- Tests are JUnit 4 in `ModelValidator/trunk/test/org/tzi/use/kodkod/transform/ocl/`. A new test class must be added to `TestSuite.java` in that folder. Good patterns are `EmptyDomainAttribute_Test.java` (verdict through `OutcomeRecorder` and `TestSpecifications.configure(TestSpecifications.transform(spec), properties)`) and `OclAnyAttribute_Test.java` (capture of log output, and `PluginShell` to run a real `mv` command and `check`).
- Assert what a user sees: the verdict, an ERROR in the log, or the result of USE's `check`. Do not assert on private helpers.

## Build, test and oracle

Prebuilt inputs, read-only, in `$MV_CACHE` (`ci/lead-gate.sh` fills it): `use` (USE 7.5.0 release) and `junit` (JUnit jars). Write your outputs to a new folder of your own under `$WORK`, named after your issue.

- Full build and suite, from the worktree root, about 2 minutes:
  `ci/build-and-test.sh $MV_CACHE/use $MV_CACHE/junit $WORK/<your folder>/out > $WORK/<your folder>/suite.log 2>&1; grep -E "^OK|^Tests run|^[0-9]+\) " $WORK/<your folder>/suite.log`
  The baseline on develop is `OK (3533 tests)`.
- Oracle on a folder of `.use` models, which runs `mv -validate` and then USE's `check` on each solution:
  `ci/oracle/run.sh $MV_CACHE/use $WORK/<your folder>/out <model folder> $WORK/<your folder>/oracle`
  Put your repro model in a folder of its own and run the oracle on it before and after the fix. The jar comes from the build step above.

## Tool hooks in this session

A pstack hook can refuse a Write, Edit or Bash call and ask you to read a skill file first. Read the named file with the Read tool, in full, then make the same call again. The hook refuses each rule at most 3 times. For long shell commands, write a script into your own folder under `$WORK` with Write, then run `bash <script>`.

## Your report, at most 200 words

The two commit hashes, the root cause, the fix, the suite result before and after (the failing test names, then `OK (N tests)`), the oracle rows of your repro before and after, and any related defect you found but did not fix.
