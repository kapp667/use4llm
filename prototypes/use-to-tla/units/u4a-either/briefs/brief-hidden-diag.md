# U4a: diagnose 5 failing hidden checks

Goal: the hidden checks of U4a judge the behavior that the spec states, and the U4a code gives that behavior. You hold the test role. You write no production code.

## Inputs

- Spec: `$S/u4a/evidence/spec-u4a.md`, with claims under `$S/u4a/evidence/claims/`.
- Hidden checks: `$S/u4a/evidence/hidden/` (`run.sh`, `h-check.py`, `h-box.use`, `h-plain.use`).
- The fork worktree `$S/use-u4a`, branch `feat-either`, at commit c994c39 (code) on top of the tests. It is already built: `use-gui/target/use-gui.jar`.
- Env: `source $S/s3env.sh` sets `USE_RELEASE`. Wrap each run in `flock $S/fork.lock`.

`$S` is $SCRATCH.

## Failing cases (measured by the lead)

`bash $S/u4a/evidence/hidden/run.sh $S/use-u4a` prints PASS for `true-await-in-with-runs`, `control-plain-process-step` and `enumeration-7-and-3`, and FAIL for:

- `nested-either-asks-for-choices`
- `nested-either-and-with-run`
- `last-element-of-with`
- `false-await-in-with-disables-and-undoes`
- `empty-with-range-disabled`

The FAIL info shows the last 500 characters of raw output. That includes `Picked up JAVA_TOOL_OPTIONS` noise from the container's proxy settings, so it hides the real difference.

## Task

1. For each failing case, print what `h-check.py` expects and what the jar printed. Add a debug print in a scratch copy of `h-check.py`, not in the original.
2. Classify each case:
   - **check wrong**: the check expects something the spec does not state. Examples are a wording, a command form or a step count that differs from the spec claims. It may also parse the output wrongly.
   - **code wrong**: the jar's output breaks a spec claim. Quote the claim and the output line.
3. For each "check wrong" case, fix `h-check.py` or its models in place. Make the smallest change that makes the check judge the spec's claim. Never loosen a check so that it accepts output the spec forbids.
4. Rerun `run.sh` and report its full output.

## Do not

- Edit or commit anything in `$S/use-u4a`.
- Weaken a check to make it pass.

## Report

For each case, give the class, the expected and actual lines, the spec claim number, and what you changed. Then give the final output of `run.sh`. For a "code wrong" case, add one line that says where the code and the spec differ.

Budget: $1.5
