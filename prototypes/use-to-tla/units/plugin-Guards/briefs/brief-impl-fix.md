# Guard unit, lot P: drop the test-only variable from the model

## Goal

The production TLA+ plugin is never wrong in silence, and its self-model holds only what describes the plugin. `Plugin::build` in `TlaPlugin/model/tla-plugin.use` declares `dbg : Entry`, which no statement of the model uses; it was there only for test P16, which now declares its own variable.

## Task

In `$HOME/w-g`, branch `claude/p2p-guards-1796813878`, remove `, dbg : Entry` from that `declare` line. Change nothing else. Run the gate: copy `$SCRATCH/p2p/cache/libs/` into `$SCRATCH/p2p/G/work-fix/libs/`, then `TlaPlugin/gate.sh $SCRATCH/p2p/cache/use-home $SCRATCH/p2p/cache/tla2tools.jar $SCRATCH/p2p/G/work-fix`. It must exit 0 with `claims live=14 pending=62 failed=0 surviving-mutants=0`. If the drift step reports a generated file, regenerate it as the gate's message says and commit it with the model.

Never edit a test. If a test fails, stop and report the gate output.

## Limits

- One commit, message ending with this line only: `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. Do not push. LF line endings.
- If a hook refuses a call, read what it names and retry the same tool. Never route around a hook with another tool.

## Report

The commit, its diff stat, the gate's exit code and last lines.
