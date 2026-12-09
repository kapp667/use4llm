# Guard unit, lot P: verification skills

## Goal

The production TLA+ plugin is never wrong in silence, and its Java code conforms to its USE self-model in both directions. Lot P added effects, entries and closing rules to the self-model and the build. You bring the plugin's verification skills in line with the new code, so that each one checks what the code now promises and fails on a broken variant.

## Read first

- The pstack skills `maintain-verification-skill` and `maintain-formal-verification-skill`, under the pstack folder your kickoff names, in full. Follow them.
- `$SCRATCH/p2p/G/spec.md`, section on verification skills and the decisions at its end.
- The four `.claude/skills/verify-tla-plugin*` skills, their `ci.sh`, and `ci/plugin-skill-sync.sh` and `ci/plugin-skills.sh`.

## Tasks

1. Run `ci/plugin-skill-sync.sh`. For each STALE skill, run its upkeep from the pstack skill above, then move its sync commit.
2. `verify-tla-plugin-model`: its formal check covers the new model elements (`Component.effects`, `Entry`, the R7 and R10 invariants). Add a broken variant for each new invariant group and show it fails.
3. `verify-tla-plugin-model`: add the public journey `planted-routes.md`. It states, for a reader with no other context, how to plant routes 1, 5 and 8 of the spec in a copy of the plugin, run the gate, and see it fail with one line per route naming the rule and the class. Its script layer, run from the skill's `ci.sh`, does the same and passes only on those lines. A hidden check names this file as its public journey.
4. Run `ci/plugin-skills.sh` on a jar built by the gate, and `ci/plugin-skill-sync.sh`. Both must exit 0.

## Limits

- Work in `$HOME/w-g`, branch `claude/p2p-guards-1796813878`. Edit only under `.claude/skills/verify-tla-plugin*/`. Do not edit code under `TlaPlugin/` or any test.
- Gate inputs: USE home `$SCRATCH/p2p/cache/use-home`, `tla2tools.jar` in `$SCRATCH/p2p/cache/`, libs in `$SCRATCH/p2p/cache/libs/`, copied into your work folder under `$SCRATCH/p2p/G/work-verify/`.
- Small commits, each message ending with this line only: `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. Do not push. LF line endings. No cost, budget, local path or account of how agents ran in any committed file.
- If a hook refuses a call, read what it names and retry the same tool. Never route around a hook with another tool.

## Report

Each skill with its outcome (in sync, updated, bug or blocked), the commits, each broken variant and how it failed, the final outputs of the two scripts, and every gap found and not fixed, one line each.
