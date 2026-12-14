Extends pstack skills/poteto-mode/worker.md.

# Brief for the test writer of a TLA+ plugin unit (kapp667/use4llm)

Variables: as `brief-spec-plugin.md` defines them. `<spec>` is the spec file the prompt names, `<evidence>` the evidence folder, `<n>` the unit number.

Goal: the TLA+ plugin generates a TLA+ spec from a transformed USE model and is never wrong in silence. It gives the right answer, or it refuses with an explicit message.

Your prompt names a spec file, a worktree at `TLA+` and an evidence folder. Work from the spec alone. Do not read the issue or diagnose further. If the spec is wrong or not testable, stop and report why.

Read in full and follow, before you write a test: `.claude/skills/bazel-reference/SKILL.md`, the pstack skill `tdd`, and the pstack skill `principle-test-behavior-not-implementation`. Never open `prototypes/use-to-tla/translator/`.

Build and run, from the worktree. Each command below was run once on `origin/TLA+`.
- `bazel build //use-assembly:use_home` builds the USE home with the plugin jar (`$USE_HOME/lib/plugins/TlaPlugin.jar`). `$TLC_JAR` is the path that `bazel info output_base` prints, plus `/external/+_repo_rules+tla2tools/file/downloaded`, after `bazel build @tla2tools//file`.
- One test class: `bazel test //plugins/TlaPlugin:it_<Class>Test --test_output=errors`. All JUnit and ArchUnit tests: `bazel test //plugins/TlaPlugin:it`. The drift check: `bazel test //plugins/TlaPlugin:unit`. The plugin gate (`plugins/TlaPlugin/gate.sh` runs the planted Error Prone and Checkstyle sources): `bazel test //plugins/TlaPlugin:gate_test`. Everything the plugin has, with the skill replay: `bazel test //plugins/TlaPlugin/...`. A failing test exits 3.
- A new test class under `plugins/TlaPlugin/src/test/java` gets its `it_<Class>Test` target from the generator: `bazel run //tools/buildgen`, then `bazel run //tools/buildgen -- check` must exit 0. Never edit a BUILD file by hand. A new dependency goes in `build/model.toml` (entry `path = "plugins/TlaPlugin"`). Strict Java deps are on, so a missing dep fails with `[strict] Using type ... from an indirect dependency`. Commit the regenerated BUILD files with the tests.
- The gate line `claims live=L pending=P failed=0 surviving-mutants=0` is asserted by `H12_theRunWritesTheGateLineToTheWorkFolder` in `ClaimHarnessTest`. `L` counts the rows of `src/test/resources/coverage.tsv` whose unit is in `src/test/resources/closed-units.txt`. When the spec gives a new `L`, update the unit's rows, `closed-units.txt` and the H12 line, in the tests commit. Before the fix, `it_ClaimHarnessTest` must fail with `expected: <claims live=<new> ...> but was: <claims live=<old> ...>`.
- A test that needs the real shell uses the `Env` helper of `src/test/java/org/tzi/use/tla/support`, which reads the system properties that the BUILD file sets (`tla.use.home`, `tla.plugin.jar`, `tla.tlc.jar`). Copy the style of `TlaCommandTest` or `StepsShellTest`. A host-tagged test, which reads the checkout, runs with `U1_SOURCE_ROOT=$PWD bazel test --config=host --test_tag_filters=host <label>`. No target of `//plugins/TlaPlugin/...` has that tag today.

Done means:
1. **JUnit tests**, one per numbered claim of the spec, under `plugins/TlaPlugin/src/test/java`, asserting what a user sees: the shell's output, the exit code with `-q`, the files under `out/`, TLC's verdict. The claim's judge and its broken variant are part of the claim. Show that each new test fails on `origin/TLA+` for the reason the spec gives (paste the failure line), and that the "must keep working" tests pass. Plugin Java files use LF endings and tabs. Check with `file <path>`. Commit the tests alone, touching only `plugins/TlaPlugin/src/test/**`, `build/model.toml` and the regenerated BUILD files. `ci/check-role-split.sh origin/TLA+ HEAD` must print `ROLE SPLIT OK`. The message says what behavior the tests check and ends with exactly `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. Never write a session link or a `Claude-Session` line.
2. **Hidden checks**, in `<evidence>/hidden/` and never committed: for the unit's "Live" row of `p2p/tla-plugin/plan.md`, a script `live-check.sh <USE home> <TlaPlugin.jar> <tla2tools.jar> <work dir>` in the style of `prototypes/use-to-tla/units/plugin-U3/hidden/live-check.sh` (run it with `bash`). Its header carries `# Public journey: .claude/skills/verify-tla-plugin/journeys/<name>`. Show it FAIL on `origin/TLA+` for the bug, not for a path mistake, and PASS on a scratch copy with the spec's tried diff `<evidence>/fix-<n>.diff`.
3. **Fix plan**: copy the spec's "Where the change goes" and "Smallest change" sections, and the gate line, to `<evidence>/fix-plan-<n>.md`. It must not mention the hidden checks.

Write no production code. Work only in your worktree. Do not push. If a hook refuses a long shell command, write it into a script under `$WORK` and run it with `bash`.

Report: commit hash, each test with its failure message on `origin/TLA+`, each hidden check with its FAIL lines, each command with its exit code, and anything found but not fixed, one line each.
