# Guard unit, lot P: P16 declares its own variable

## Goal

The production TLA+ plugin is never wrong in silence, and its self-model holds only what describes the plugin. Test P16 in `TlaPlugin/src/test/java/org/tzi/use/tla/model/SelfModelGeneratorTest.java` edits the self-model to add a second shell command, and its edit assigns `dbg` without declaring it. To make it load, the model now declares `dbg : Entry` in `Plugin::build`, a variable that exists only for this test. The test must carry its own declaration, so that the model can drop `dbg`.

## Task

In the worktree `$HOME/w-g`, branch `claude/p2p-guards-1796813878`, change P16's edit so that it also adds `dbg : Entry` to the `declare` line of `Plugin::build` in the edited copy of the model, and still expects only `R10_OneMainOneCommand` to fail. Change nothing else. Check P16 on a scratch copy of the worktree where `, dbg : Entry` is removed from `TlaPlugin/model/tla-plugin.use`: P16 must pass there. Save the command and its output to `$SCRATCH/p2p/G/evidence/p16-fix.txt`.

## Limits

- Write in the worktree only under `TlaPlugin/src/test/`.
- One commit. Its message ends with this line only: `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. Do not push.
- LF line endings. No cost, budget, local path or account of how agents ran in any committed file.
- If a hook refuses a call, read what it names and retry the same tool. Never route around a hook with another tool.

## Report

The commit, its diff stat, the command and exit code of the check.
