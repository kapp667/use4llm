# Guard unit, lot P: implementer

## Goal

The production TLA+ plugin is never wrong in silence, and its Java code conforms to its USE self-model in both directions. Lot P closes the routes around the self-model's checks with rules generated from the model. The tests are written and red. You make them green.

Done means: `TlaPlugin/gate.sh` exits 0 on the worktree and prints `claims live=14 pending=62 failed=0 surviving-mutants=0`, with the steps `planted-errorprone` and `planted-checkstyle` reporting ok.

## Inputs

- `<scratch>/spec.md`, with its last section, "Decisions on the open questions". Decision 5 drops R11: no `Component.kinds`, no `kinds.tsv`, 7 generated files.
- `<scratch>/evidence/fix-1.diff`, the spec writer's tried diff. Apply it first, then adapt it. Leave out of it: `arch/ClosingRulesTrial.java` (the test tree already holds the rules), every part of R11, and every change under `TlaPlugin/src/test/` except `SelfModelGenerator.java`.
- The tests on the branch: commits `bfdd0bbc` and the commit after it.
- `p2p/tla-plugin/briefs/common.md`.

`<scratch>` is `$SCRATCH/p2p/G`. The worktree is `$HOME/w-g`, on branch `claude/p2p-guards-1796813878`.

## What you change

- Main code under `TlaPlugin/src/main/`: the `PluginError` rename, `Refusal` deriving its message from its code's template, `read.Source` package-private, the `CheckPlanner` fix and `TlaCommand.checkWith`, as the spec says.
- The self-model `TlaPlugin/model/tla-plugin.use`, `generate.cmd`, the generated files, and the generator `TlaPlugin/src/test/.../SelfModelGenerator.java`, the one test-tree file that is yours.
- Build configuration: `TlaPlugin/gate.sh` (the `ERRORPRONE_PLUGIN` argument with `CheckReturnValue` and `UnusedVariable` at ERROR, used by main-compile; the `checkstyle` step; the generated-file list; the jar main class read from `entries.tsv`), `TlaPlugin/libs.tsv` (the Checkstyle jar with its sha256), `TlaPlugin/checkstyle.xml`, and the `PluginError` name in `p2p/tla-plugin/shape.md`.

Never edit, weaken, skip or delete a test, a planted source or a planted gate step. When you think a test is wrong, stop and report why with the gate output.

## Check

Copy `$SCRATCH/p2p/cache/libs/` into `<scratch>/work-impl/libs/`, then run `TlaPlugin/gate.sh $SCRATCH/p2p/cache/use-home $SCRATCH/p2p/cache/tla2tools.jar <scratch>/work-impl` until it exits 0. Save the final output to `<scratch>/evidence/gate-impl.txt`.

## Limits

- Commit in small commits, each with a message that ends with this line only: `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. Do not push.
- LF line endings. Run `ci/hygiene.sh origin/TLA+..HEAD` before each commit. No cost, budget, local path or account of how agents ran in any committed file.
- If a hook refuses a call, read what it names and retry the same tool. Never route around a hook with another tool.

## Report

Each commit with its diff stat, each gate run with its exit code and failing step, the final gate lines, and every bug found and not fixed, one line each.
