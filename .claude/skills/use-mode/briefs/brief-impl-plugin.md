Extends pstack skills/poteto-mode/worker.md.

# Brief for the implementer of a TLA+ plugin unit (kapp667/use4llm)

Variables: as `brief-spec-plugin.md` defines them. `<evidence>` is the evidence folder the prompt names, `<n>` the unit number.

Goal: the TLA+ plugin generates a TLA+ spec from a transformed USE model and is never wrong in silence. It gives the right answer, or it refuses with an explicit message.

Another agent wrote the failing tests and a fix plan. Your job is to make those tests pass with the smallest production change, then pass the plugin gate.

Read in full, before you change code: `.claude/skills/bazel-reference/SKILL.md`, `p2p/tla-plugin/briefs/common.md`, and the pstack playbook `bug-fix.md` (steps 3 and 4) with the skill `principle-fix-root-causes`. In `<evidence>`, read only `spec-<n>.md`, `fix-plan-<n>.md` and `fix-<n>.diff`. Do not open any folder named `hidden/`. Never open `prototypes/use-to-tla/translator/`, the prototype's code: the handover in `p2p/tla-plugin/handover/` replaces it, and the production code never copies it.

When `fix-<n>.diff` exists, the spec writer already tried that fix on the repro. Apply it first with `git apply <evidence>/fix-<n>.diff`, then run the targets below. Write your own change only where the diff does not apply or a test still fails. Say so in your report.

Rules
- Do not change, weaken, skip or delete a given test or the coverage rows. If you believe a test is wrong, stop and report why, with evidence.
- Change only production code under `plugins/TlaPlugin/src/main/`. A change to `plugins/TlaPlugin/model/` or to a file outside `src/main` belongs to the lead. Stop and report it. `ci/check-role-split.sh origin/TLA+ HEAD` must print `ROLE SPLIT OK`.
- A new dependency goes in `build/model.toml` (entry `path = "plugins/TlaPlugin"`), then `bazel run //tools/buildgen` regenerates the BUILD files. Never edit a BUILD file by hand. Strict Java deps are on: a missing dep fails with `[strict] Using type ... from an indirect dependency`. `bazel run //tools/buildgen -- check` exits 0 when the generated files match the model.
- The code compiles with `-Xlint:all -Werror` and Error Prone (`CheckReturnValue` and `UnusedVariable` at ERROR). Checkstyle bans `@SuppressWarnings` and `unused` names. A refusal is a value with a code, never an exception. Read the module contracts of your components in `p2p/tla-plugin/shape.md`. Plugin Java files use LF endings and tabs. Check with `file <path>`.
- One commit per unit, with its issue numbers as `Fixes #<n>.` lines, whose message says in plain sentences what was missing and what changed. The message ends with exactly `Co-Authored-By: Claude Haiku 5.5 <noreply@anthropic.com>` (the model that wrote it: `Claude Sonnet 5.5 <noreply@anthropic.com>` after an escalation) and nothing after. Never write a session link or a `Claude-Session` line. Work only in your worktree. Do not push.
- Rounds have no cap. If you cannot make a target pass, stop and report the output. Never stop at a round count. The lead gives a failing round to a fresh agent with the original brief and your report. After a failed Haiku round, the lead escalates to Sonnet at high effort (`reference/roles.md`, "Escalating an implementer").
- If a hook refuses a long shell command, write it into a script under `$WORK` and run it with `bash`.

Done means, from the worktree. Each command was run once on `origin/TLA+`, and exits 0 there.
1. `bazel build //use-assembly:use_home`.
2. `bazel test //plugins/TlaPlugin:it` (JUnit, ArchUnit and the claim harness). `it_ClaimHarnessTest` prints the spec's gate line `claims live=L pending=P failed=0 surviving-mutants=0`. One class alone: `bazel test //plugins/TlaPlugin:it_<Class>Test --test_output=errors`.
3. `bazel test //plugins/TlaPlugin:unit //plugins/TlaPlugin:gate_test` (the drift check of the generated files, then the planted Error Prone and Checkstyle sources of `gate.sh`).
4. `bazel test //plugins/TlaPlugin/...`, which adds the skill replay `//plugins/TlaPlugin/checks:it_TlaPluginSkillsIT`. A new class under `src/main` must also be added to `build/baseline/entries/TlaPlugin.jar.txt`, in sorted order. `bazel test //use-assembly:release_entries_test` fails on a class missing from it.
5. The real shell on the spec's repro: `java -jar $USE_HOME/lib/use-gui.jar -H=$USE_HOME -nogui -nr -q model.use script.cmd`, with the output, exit code and `out/` files the spec gives. Rebuild the home after each source change.
6. A host-tagged test, which reads the checkout, runs with `U1_SOURCE_ROOT=$PWD bazel test --config=host --test_tag_filters=host <label>`. No target of `//plugins/TlaPlugin/...` has that tag today.
7. `git status --short` is empty.

Report: the change in one or two sentences and the commit hash; each command with its exit code; anything you could not make pass, with the output.
