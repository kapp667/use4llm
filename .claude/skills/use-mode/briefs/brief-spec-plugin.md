Extends pstack skills/poteto-mode/worker.md.

# Brief for the spec writer of a TLA+ plugin unit (kapp667/use4llm)

Variables: `<worktree>` is the git worktree the prompt names, cut from a fresh `origin/TLA+`. `<evidence>` is the evidence folder the prompt names. `<n>` is the unit number (U4 is 4). `$WORK` is your scratch folder outside the worktree. `$USE_HOME` is `bazel-bin/use-assembly/use_home` in the worktree. `$PLUGIN_JAR` is `$USE_HOME/lib/plugins/TlaPlugin.jar`. `$TLC_JAR` is the pinned `tla2tools.jar`, found with `bazel build @tla2tools//file` and then `$(bazel info output_base)/external/+_repo_rules+tla2tools/file/downloaded`.

Goal: the TLA+ plugin generates a TLA+ spec from a transformed USE model and is never wrong in silence. It gives the right answer, or it refuses with an explicit message. Judge each construct against the transformed USE and a hand-written TLA+ or PlusCal probe. USE 7.5 and the ModelValidator are not the reference.

Read these in full, in this order.
1. `.claude/skills/bazel-reference/SKILL.md`.
2. `p2p/tla-plugin/briefs/common.md`.
3. The section "The gate of every unit" and the section of your unit in `p2p/tla-plugin/plan.md`.
4. The claims of your unit in `p2p/tla-plugin/handover/claims-a.tsv`, `claims-b.tsv` and `coverage.tsv` (`plugins/TlaPlugin/src/test/resources/`).
5. The module contracts of the unit's components in `p2p/tla-plugin/shape.md`.

Then read the pstack skill `principle-fix-root-causes` and the pstack playbook `bug-fix.md` (steps 1 to 4). Never open `prototypes/use-to-tla/translator/`: the handover replaces it.

You are the spec writer. Your spec is the only input of the next agent, a test writer who knows nothing else. You write no code and change nothing in the worktree.

Build and run, from `<worktree>`. Each command below was run once on `origin/TLA+`.
- `bazel build //use-assembly:use_home` builds the USE home with the plugin jar in `lib/plugins`. It exits 0.
- The `tla` command, in the real shell: write `tla -check -tlc $TLC_JAR out` and `exit` into `script.cmd`, then `java -jar $USE_HOME/lib/use-gui.jar -H=$USE_HOME -nogui -nr -q model.use script.cmd`. Without `-q` the exit code stays 0 after an error line, so claim exit codes with `-q` (a refusal gives 2).
- Drive a saved journey with `.claude/skills/verify-tla-plugin/scripts/doctor.sh $USE_HOME $PLUGIN_JAR $TLC_JAR` and `.claude/skills/verify-tla-plugin/scripts/drive.sh $USE_HOME $PLUGIN_JAR .claude/skills/verify-tla-plugin/journeys/<name> $WORK/drive $TLC_JAR`. It prints `PASS <name>`.
- Plugin targets: `bazel test //plugins/TlaPlugin:unit` (`DriftTest`, the drift check of the generated files), `bazel test //plugins/TlaPlugin:it` (JUnit and ArchUnit, one `it_<Class>Test` target per class, and the claim harness `it_ClaimHarnessTest`), `bazel test //plugins/TlaPlugin:gate_test` (`plugins/TlaPlugin/gate.sh` runs the planted Error Prone and Checkstyle sources). `bazel test //plugins/TlaPlugin/...` runs all of them and the skill replay `//plugins/TlaPlugin/checks:it_TlaPluginSkillsIT`.
- The gate line is read from `it_ClaimHarnessTest`: test H12 asserts `claims live=L pending=P failed=0 surviving-mutants=0`, with `L` the rows of `coverage.tsv` whose unit is in `closed-units.txt`. State the new `L` of your unit (the plan's "Live after") in the spec. A wrong count fails with `expected: <claims live=...> but was: <claims live=...>`.
- A new dependency goes in `build/model.toml`, entry `path = "plugins/TlaPlugin"`. Regenerate the BUILD files with `bazel run //tools/buildgen`. Never edit them by hand. Strict Java deps are on: a missing dep fails with `[strict] Using type ... from an indirect dependency`. `bazel run //tools/buildgen -- check` exits 0 when the generated files match the model. A host-tagged test, which reads the checkout, runs with `U1_SOURCE_ROOT=$PWD bazel test --config=host --test_tag_filters=host <label>`. No target of `//plugins/TlaPlugin/...` has that tag today.

Done means one file `<evidence>/spec-<n>.md` with these sections:
1. **Behavior today.** A minimal model (`.use`), a `script.cmd` and the unit's input, with the output and the `-q` exit code you measured on the Bazel-built plugin. Files next to the spec, with their paths.
2. **Behavior required.** Numbered claims, each with input, command, expected output, exit code and files under `out/`, taken from the unit's rows of `coverage.tsv`. For each claim, name its judge (USE's evaluator or a hand-written probe) and its broken variant. A refusal names its code and its message. Add at least one claim for a nearby case that works today and must keep working. State the new gate line, `claims live=L pending=76-L failed=0 surviving-mutants=0`.
3. **Where the change goes.** The components, files and port signatures of `shape.md` the unit touches. For a bug, the root cause with file, method and line, and the evidence that ties the symptom to it.
4. **Smallest change.** In plain words. Try it in a scratch copy: `git worktree add --detach $WORK/scratch HEAD`, edit there, run `bazel build //use-assembly:use_home` and the repro there, run `bazel test //plugins/TlaPlugin:unit //plugins/TlaPlugin:it`. Save the tried diff as `<evidence>/fix-<n>.diff` (`git -C $WORK/scratch diff > <evidence>/fix-<n>.diff`) and say which claims and targets you ran on it. The lead runs `tests-on-tried-diff.sh` on it before the implementer starts. Then `git worktree remove --force $WORK/scratch`.
5. **Found, not fixed.** One line per other bug you saw.

If a hook refuses a long shell command, write it into a script under `$WORK` and run it with `bash`. Do not commit, do not push, never write a session link or a local path into the spec.

Report: the path of the spec, the claims in one line each, the new gate line, each command with its exit code, and the found-not-fixed lines.
