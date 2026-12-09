# Guard unit, lot P: test update after decision 5

## Goal

The production TLA+ plugin is never wrong in silence, and its Java code conforms to its USE self-model in both directions. The spec of lot P changed: its last section, "Decisions on the open questions", item 5, drops rule R11. You update the tests of commit `bfdd0bbc` to match. You write no main code.

## Inputs

- `$SCRATCH/p2p/G/spec.md`, decision 5. Do not open `evidence/fix-1.diff` or `work/`.
- The worktree `$HOME/w-g`, branch `claude/p2p-guards-1796813878`, head `bfdd0bbc`.
- `p2p/tla-plugin/briefs/common.md`.

## Task

Remove R11 from the test tree: its rule in `arch/ClosingRules.java`, the `kinds.tsv` reading, test P7, and every expectation of `kinds.tsv` or of 8 generated files (now 7). Change P8 so it expects only the R7a violation that names `java.nio.file.Files`. Change nothing else. Then compile the test tree on a scratch copy with `PluginError` added, as you would for red evidence, and save the list of failing tests to `<scratch>/evidence/red-P2.txt`. No failing test may name R11 or `kinds`.

## Limits

- Write in the worktree only under `TlaPlugin/src/test/`.
- One commit. Its message ends with this line only: `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. Do not push.
- LF line endings. No cost, budget, local path or account of how agents ran in any committed file.
- If a hook refuses a call, read what it names and retry the same tool. Never route around a hook with another tool.

## Report

The commit, its diff stat, the command and exit code of the check, and the failing tests left.
