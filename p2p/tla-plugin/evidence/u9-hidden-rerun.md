# Hidden checks of U9a, U9b and U9c pass on the fork's `TLA+` head

The hidden end-to-end checks of the three units pass on fork commit `a7888fcda9571ba1990fc2391d1175a078fbf134`, the head of `origin/TLA+` in kapp667/use4llm on 2026-12-08. That commit is the merge of PR #52.

## How the checks ran

1. The run built USE once from a `git archive` of `a7888fc` with `mvn -q -B -o -DskipTests package`. Maven exited 0.
2. The U9a and U9b scripts ran on that build with `SKIPBUILD=1`.
3. The U9c script has no `SKIPBUILD` switch. It rebuilt `use-core` and `use-gui` in the same tree, then ran its cases.

Each script ran with `SCRATCH` set to the folder that holds `s3env.sh`. That file sets `USE_RELEASE` to the USE 7.5.0 release folder.

| Unit | Command | Exit code | Cases passed | Transcript |
| --- | --- | --- | --- | --- |
| U9a processes | `SKIPBUILD=1 prototypes/use-to-tla/units/u9a-process/hidden/run.sh <scratch>/src` | 0 | 6 of 6 | `u9a-hidden.txt` |
| U9b procedures | `SKIPBUILD=1 prototypes/use-to-tla/units/u9b-procedure/hidden/run.sh <scratch>/src` | 0 | 6 of 6 | `u9b-hidden.txt` |
| U9c refinement | `prototypes/use-to-tla/units/u9c-refines/hidden/run.sh <scratch>/src` | 0 | 5 of 5 | `u9c-hidden.txt` |

Each transcript ends with `ALL PASS`.

## What the numbers mean

- The exit code does not carry the verdict. All three scripts exit 0 after `SOME FAIL` too, and only a failed build makes the U9c script exit 1. Read the last line, `ALL PASS` or `SOME FAIL`, and the `PASS` or `FAIL` line of each case.
- The checks fail on a fork without the change. The committed `hidden/base-run.txt` of U9a and of U9b shows 1 case of 6 passing on the base, and that case is the control. U9c has no recorded base run. Its control case is the one case meant to pass on the base.
- Each case runs the real USE shell, built from the fork, on a model and a command file. The script then matches the transcript against the expected lines in order.
