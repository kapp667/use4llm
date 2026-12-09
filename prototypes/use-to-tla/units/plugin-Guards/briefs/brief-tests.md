# Guard unit, lot P: test writer

## Goal

The production TLA+ plugin is never wrong in silence, and its Java code conforms to its USE self-model in both directions. Lot P closes the routes around the self-model's checks with rules generated from that model. You write its tests. You write no main code.

Done means: one commit of tests on the branch, shown failing for the intended reason, plus one hidden check in the scratch folder, shown failing on the base branch.

`<scratch>` is `$SCRATCH/p2p/G`. The worktree is `$HOME/w-g`, on branch `claude/p2p-guards-1796813878`. Its head already holds another lot's commits; they touch no file under `TlaPlugin/`.

## Inputs

- `<scratch>/spec.md`, your only source of required behavior, with its last section, "Decisions on the open questions", which adds claims P30 and P31. Do not open `<scratch>/evidence/fix-1.diff` or the scratch copy under `<scratch>/work/`.
- `p2p/tla-plugin/briefs/common.md`, read first.
- The pstack skills `tdd` and `principle-test-behavior-not-implementation`, under the pstack folder your kickoff names, read in full before you write a test.
- The tests and support classes of U1 to U3 under `TlaPlugin/src/test/`, which you extend.

Never open `prototypes/use-to-tla/translator/` or the source under `ModelValidator/`.

## What you write

1. Tests under `TlaPlugin/src/test/` for claims P1 to P31, one test per claim that a JUnit test can check, named after the claim id. The planted variants of routes 1 to 6 are test fixtures under `src/test`, never under `src/main`. Rules read the generated tables; a test copies no value a table holds. Fix every existing test that hard-codes a count or a value that a generated table holds (6 components, 7 ports, 11 methods, the 4 generated files), so that it reads the table instead.
2. The gate steps `planted-errorprone` and `planted-checkstyle` that the spec names, in `TlaPlugin/gate.sh`, with their planted sources (routes 7 and 8, P30 and P31) under a test-only folder. They fail on the base because the tools are absent; say so in the red evidence. The tool jars, flags and Checkstyle config are main build configuration, not yours.
3. In `<scratch>/evidence/hidden/planted-gate.sh`: a check that copies the worktree to a temporary folder, plants routes 1, 5 and 8 in real `src/main` classes of the copy, runs `TlaPlugin/gate.sh`, and passes only when the gate fails with one line per planted route naming the rule and the class. Its header has the line `# Public journey: .claude/skills/verify-tla-plugin-model/<file>` with the journey file you expect that skill to add; name it in your report. Run it on the base branch and save the output; it fails there, because the gate passes with the routes planted.

## Showing red

Run `TlaPlugin/gate.sh <USE home> <tla2tools.jar> <scratch>/work-tests`. USE home: `$SCRATCH/p2p/cache/use-home`. tla2tools.jar: `$SCRATCH/p2p/cache/tla2tools.jar`. First copy `$SCRATCH/p2p/cache/libs/` into `<scratch>/work-tests/libs/`. A test that names a main type the spec adds fails at compile time; keep the test tree compiling through the narrowest seam the spec names, and when that is impossible, compile the test tree against the current main classes and save the missing-symbol list. Every test of U1 to U3 that the spec does not change still passes. Save the evidence to `<scratch>/evidence/red-P.txt`.

## Limits

- Write in the worktree only under `TlaPlugin/src/test/` and in `TlaPlugin/gate.sh` for the two planted steps.
- One commit. Its message ends with this line only: `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. Do not push.
- LF line endings. No cost, budget, local path or account of how agents ran in any committed file.
- When the spec is ambiguous for a claim, write the test for the reading you chose and list both readings in your report.
- If a hook refuses a call, read what it names and retry the same tool. Never route around a hook with another tool.

## Report

Each step with its command and exit code, the tests per claim, the red evidence, the hidden check and its base-branch result, every ambiguity and every bug found and not fixed, one line each.
