# P12.14 analysis: the TLA+ plugin build

Goal: a thin CI where Maven decides what runs and is never wrong in silence, with an inner loop
for the TLA+ plugin that is fast, idempotent and incremental through standard Maven means. This
file is the analysis that section P12.14 of `monorepo-migration-plan.md` asks for. It changes no
build file. The implementation PR takes its change list.

## Method

- Base: `c10074e3`, the P12.11 branch merged with `TLA+`. Machine: 4 cores, `./mvnw -o -B`.
- Command: `./mvnw -o -B -P checks -pl plugins/TlaPlugin -am verify`, with
  `-Dorg.slf4j.simpleLogger.showDateTime=true -Dorg.slf4j.simpleLogger.dateTimeFormat=HH:mm:ss.SSS`.
- Runs: one cold build, then each of three cases twice. "No change" reruns the command. "Core
  file" appends a comment to `core/Names.java`. "Check input" appends a blank line to
  `p2p/tla-plugin/plan.md`, which `CoverageTest` reads.
- A goal's time runs from its `---` header line to the next one. Every file newer than a marker
  touched before the run, outside `target/` and `.git/`, counts as an output outside `target/`.

Wall times of the whole command, in seconds:

| Run | First | Second |
| --- | --- | --- |
| Cold | 191.4 | |
| No change | 186.1 | 181.6 |
| Core file | 184.0 | 168.5 |
| Check input | 179.4 | 177.2 |

The three cases cost the same as a cold build. Every goal below reran in every run.

## Goals of the command

`-am` adds `use`, `use-core`, `use-gui` and `use-plugins` to `use-plugin-tla`. Times are in
seconds, first and second run. Goals under 0.5 s in the upstream modules are left out.

| Module | Goal (execution) | Inputs | Outputs | Cold | No change | Core file | Check input |
| --- | --- | --- | --- | --- | --- | --- | --- |
| use-core | `merge`, `antlr3:antlr`, `copy-rename` | `src/main/resources/grammars/**/*.gpart` | `target/grammars/*.g`, `target/generated-sources/antlr3` | 1.9 | 2.5 / 1.9 | 2.1 / 1.9 | 2.0 / 1.9 |
| use-core | `compiler:compile` | `src/main/java`, generated parsers | `target/classes` (589 files) | 4.8 | 5.6 / 4.9 | 6.1 / 4.8 | 4.8 / 5.0 |
| use-core | `surefire:test` 3.5.2 | `target/test-classes` | `target/surefire-reports`, `docs/archunit-results/*.txt` | 14.1 | 15.1 / 15.7 | 16.4 / 14.0 | 14.3 / 15.6 |
| use-core | `jar:jar`, `failsafe:integration-test` 2.22.2 | `target/classes` | `use-core-7.5.0.jar`, reports | 2.2 | 2.3 / 2.3 | 2.3 / 2.5 | 2.4 / 2.2 |
| use-gui | `compiler:compile` | `src/main/java`, `use-core` jar | `target/classes` (307 files) | 3.5 | 3.9 / 4.0 | 3.7 / 3.6 | 3.9 / 3.6 |
| use-gui | `surefire:test` 3.6.1 | `target/test-classes` | reports, ten `use-gui/*_results.csv` | 17.3 | 17.0 / 17.2 | 17.7 / 16.1 | 17.8 / 17.2 |
| use-gui | `assembly:single` (make-assembly) | `target/classes`, runtime jars | `target/use-gui.jar`, which replaces the main artifact | 11.6 | 11.8 / 11.9 | 11.7 / 11.4 | 13.5 / 12.0 |
| use-gui | `failsafe:integration-test` 2.22.2 | `target/test-classes` | reports | 29.5 | 28.5 / 26.4 | 25.8 / 24.2 | 25.7 / 25.6 |
| plugin | `enforcer:enforce` | the effective POM | none | 0.02 | 0.01 / 0.01 | 0.01 / 0.02 | 0.01 / 0.01 |
| plugin | `resources:resources` | `useplugin.xml` | `target/classes/useplugin.xml` | 0.07 | 0.06 / 0.03 | 0.03 / 0.04 | 0.04 / 0.04 |
| plugin | `compiler:compile`, javac with Error Prone and `-Werror` | `src/main/java` (88 files), `use-core` and `use-gui` jars, Error Prone 2.41.0 | `target/classes` | 5.1 | 3.6 / 3.4 | 2.7 / 2.7 | 3.0 / 2.9 |
| plugin | `build-helper:add-test-source` | `src/test/fixtures/java` | a test source root | 0.00 | 0.00 / 0.00 | 0.00 / 0.00 | 0.00 / 0.00 |
| plugin | `dependency:copy` (use-home-lib) | `use-core` and `use-gui` artifacts | `target/use-home/lib/*.jar` | 0.55 | 0.32 / 0.39 | 0.26 / 0.26 | 0.25 / 0.33 |
| plugin | `resources:copy-resources` (use-home-resources) | `use-core/src/main/resources/{etc,oclextensions}`, the plugins folder of `use-assembly` | `target/use-home` | 0.02 | 0.01 / 0.02 | 0.01 / 0.01 | 0.01 / 0.01 |
| plugin | `resources:testResources` | `src/test/resources` (28 files) | `target/test-classes` | 0.01 | 0.00 / 0.00 | 0.00 / 0.00 | 0.00 / 0.00 |
| plugin | `compiler:testCompile` | `src/test/java`, `src/test/fixtures/java` (107 files) | `target/test-classes` | 0.97 | 0.77 / 0.75 | 0.74 / 0.64 | 0.69 / 0.58 |
| plugin | `surefire:test`, `DriftTest` | `model/`, `src/test/resources/*.tsv`, `RefusalCode.java`, `target/use-home` | `target/surefire-reports` | 2.1 | 1.4 / 1.4 | 1.2 / 1.1 | 1.2 / 1.2 |
| plugin | `jar:jar`, `jar:test-jar` | `target/classes`, `target/test-classes` | `TlaPlugin.jar`, `TlaPlugin-tests.jar` | 0.26 | 0.24 / 0.25 | 0.20 / 0.22 | 0.21 / 0.20 |
| plugin | `download:wget` (tla2tools), `overwrite=true` | the release URL and its sha256 | `target/tla/tla2tools.jar` | 0.68 | 0.35 / 0.30 | 0.36 / 0.33 | 0.30 / 0.30 |
| plugin | `failsafe:integration-test`, 16 classes, 327 tests | `target/classes`, `target/test-classes`, `target/use-home`, `tla2tools.jar`, `TlaPlugin.jar`, `../../p2p/tla-plugin/plan.md` and `handover/`, `model/` | `target/failsafe-reports`, `target/work` | 92.7 | 88.3 / 87.2 | 88.6 / 81.0 | 85.6 / 84.9 |
| plugin | `failsafe:verify` | `target/failsafe-reports` | the verdict | 0.01 | 0.01 / 0.01 | 0.01 / 0.01 | 0.01 / 0.01 |

## Findings

1. **No goal skips its work on a rerun with no change.** Three causes explain it.
   - use-core rewrites its parsers on every run. `merge` rewrites `target/grammars/*.g`,
     `antlr3:antlr` regenerates them, and `copy-rename` moves the parsers into their package
     folders, so `antlr3` finds no output of its own on the next run. The new parsers make
     `compiler:compile` log "Recompiling the module because of changed source code" for 589 files.
     Every later compile then logs "changed dependency": use-gui, the plugin with Error Prone, and
     both test compiles. Measured from the logs and from the file times of `USE.g`,
     `USEParser.java` and `USEParser.class` in one run. Cost per run: about 15 s of compile and jar.
   - Surefire and Failsafe have no up-to-date check. Every run reruns all tests of the three
     modules: about 62 s upstream and 82 to 93 s in the plugin, so about 150 s of the 182 s.
     Of the means the owner allows, none skips a test goal on unchanged inputs. The only standard
     tool that does, `maven-build-cache-extension`, is outside that list.
   - `assembly:single` rebuilds `use-gui.jar` in 11.4 to 11.9 s on every run. Whether it would
     skip with unchanged classes was not measured, because the classes always change.
2. **The plugin's tests run one class after another in one JVM.** `StepClaimsTest` (27 s) and
   `ClaimHarnessTest` (22 s) take 57% of the 88 s of Failsafe. Measured from the per-class times.
3. **The plan's command never builds `TlaPlugin/checks`.** `-am` adds only the modules the plugin
   needs, so the reactor summary lists five modules and no checks module. `gate.sh` (Checkstyle
   and the planted Error Prone sources) and `TlaPluginSkillsIT` never run in it. The `maven` job
   adds `-amd`, which reaches them. Measured from the reactor summary. The goals of that module
   were not measured.
4. **use-core and use-gui write outside `target/`.** Each run writes
   `docs/archunit-results/cycles-current-failure-report.txt` and
   `layers-current-failure-report.txt` at the repository root, which git shows as untracked, and
   ten `use-gui/*_results.csv`, which `.gitignore` hides. The writers are
   `MavenCyclicDependenciesCoreTest`, `MavenLayeredArchitectureTest`,
   `MavenCyclicDependenciesGUITest` and `AntCyclicDependenciesGUITest`. The plugin module wrote
   nothing outside `target/` in any run. Measured.
5. **Check inputs that no POM declares.** `Env.planFile()` and `Env.handover()` default to
   `../../p2p/tla-plugin/plan.md` and `handover/`. `DriftTest` and `Generated` read `model/`
   through the working folder. `gate.sh` reads `libs.tsv`, `checkstyle.xml`, `src/main/java`,
   `src/test/planted` and the plugin's `target/classes`. Read from the sources. Nothing is skipped
   today, because each of these checks always reruns. The "check input" runs reran all 327 tests,
   measured. A skip added later would miss a change to any of them.
6. `dependency:copy` logs that `use-gui.jar` "already exists", yet it copies the new jar. After a
   bytecode change to a use-gui class, `target/use-home/lib/use-gui.jar` had the same sha256 as
   `use-gui/target/use-gui.jar`. Measured, so the copy is not stale.
7. **The outputs are reproducible.** `TlaPlugin.jar`, `use-gui.jar` and `use-gui-7.5.0.jar` had
   the same sha256 after every run. Measured.
8. `gate.sh` fetches Checkstyle and Error Prone with `curl` into `target/gate/libs`, a cache keyed
   by the sha256 in `libs.tsv`. Maven already resolves Error Prone 2.41.0 for the compile. Read.

## Cost of `check-run.py` inside the build

`check-run.py p2p/tla-plugin` was bound with `exec-maven-plugin` at `validate` of the plugin
module, in a scratch copy of its POM. As a goal it took 7.07 s and 5.75 s.
Run alone it took 5.11 s and 5.16 s, and the `light` job records 5.4 s. The wall time of the
build with it, 180.5 s and 182.1 s, falls inside the spread of the runs without it, 177.2 s to
186.1 s. Its marginal cost inside the build is its own run time, 6 to 7 s. Measured.

No log in the repository records the 25 s of the plan. A standalone `mvn` call adds Maven
start-up and the resolution of the reactor and its plugins to the script's 5 s, and a cold `npx`
download of jscpd adds more. That explanation is inferred, not measured.

## Actions that CI runs outside Maven

The six workflows have 31 `run` steps. Four are Maven builds: the `maven` job, the two builds of
`maven4-compat` and `release.yml`. The other 27 run outside Maven. "Cost" is the marginal cost
under Maven, estimated as the time of the script plus about 0.1 s of `exec` start, unless the
row says measured.

| Workflow, job | Steps | Input | Reason to stay out | Cost under Maven |
| --- | --- | --- | --- | --- |
| `pr.yml` changes | `test-select-checks.sh`, `select-checks.sh` | the git range | Their output is the `-pl` list that Maven receives | none, it must run first |
| `pr.yml` light | `hygiene.sh`, `check-role-split.sh`, `tla-base-check.sh` | the git range | A git range is not a module input | not applicable |
| `pr.yml` light | `pstack-extends.py` and its test | `.claude/skills`, the pstack copy | No module owns `.claude/` | estimated under 1 s |
| `pr.yml` light | `test-upstream-intake.sh`, `test-check-role-split.sh` | scratch git repositories | They test the git-range scripts | not applicable |
| `pr.yml` light | Lint the CI scripts | `ci/*.py`, `ci/*.sh` | No module owns `ci/`. ruff and shellcheck come from pip | estimated 2 s, plus the venv |
| `pr.yml` light | Test the hooks | `.claude/hooks` | No module owns `.claude/` | estimated under 5 s |
| `pr.yml` light | `verification-sync.sh`, `plugin-skill-sync.sh` | the git history of covered files | Their input is commits | not applicable |
| `pr.yml` light | `selftest.sh`, `check-run.py` | `p2p/tla-plugin` | No module owns `p2p/` | measured 5.8 to 7.1 s for `check-run.py` |
| `pr.yml` light | effective POM and `check-reactor.sh` | every tracked `pom.xml` | It checks the reactor, so it cannot be a module of it | not applicable |
| `pr.yml` light | `test-check-inputs.sh` | the scripts with no build | It proves that a script refuses a missing input | not applicable |
| `pr.yml` tla-prototype | USE release, `tla2tools.jar`, `tla-ci.sh` | `prototypes/use-to-tla` | `prototypes/` is out of P12 | not measured |
| `pr.yml` verdict | job results, `check-failsafe-reports.sh` | `needs`, `maven.log`, the reports artifact | It judges the Maven job from outside | not applicable |
| `full.yml` report | `gh api` issue | the run result | GitHub API | not applicable |
| `maven4-compat.yml` | download Maven 4, job summary | the Maven 4 archive, the logs | They set up and report the Maven 4 build | not applicable |
| `upstream-intake.yml` | list, pick, light checks, push, open PR | upstream commits | git and GitHub work | not applicable |
| `upstream-watch.yml` | watch | the upstream repositories | GitHub API | not applicable |

## Proposed check: no unlisted action outside Maven

- Input: `.github/workflows/*.yml` and a new `ci/outside-maven.tsv` with the columns `workflow`,
  `job`, `step`, `input`, `reason` and `cost`. Its rows start as the 27 steps above, one row per
  step, plus a row for the check itself.
- Rule: `ci/check-outside-maven.py` fails when a `run` step whose first command is not `./mvnw`
  or `mvn` has no row with its workflow, job and step name. It also fails when a row names no
  step, and when a step `uses` an action outside a fixed list (`checkout`, `setup-java`,
  `setup-python`, `cache`, `upload-artifact`, `download-artifact`). Each failure names the file,
  the job and the step.
- Where: a step of the `light` job. Its input is the workflows, which no module owns, and the
  `light` job runs on every pull request, also on one that changes only a workflow.
- Planted fault: `ci/test-check-outside-maven.sh` copies the workflows to a scratch folder, adds
  `run: bash ci/new.sh` to the `light` job and expects exit 1 with the step name. It then removes
  a listed step and expects exit 1 with the stale row.

## Change list of the implementation PR

Each line names the files, the change and the planted fault that proves it.

1. `use-core/pom.xml`. Make `merge` and `antlr3` write only when their inputs change, and write
   each parser at its package path so that `copy-rename` goes. Fault: a rerun with no change logs
   "Nothing to compile" in use-core, use-gui and the plugin, and a one-byte change to
   `OCLBase.gpart` recompiles use-core. The file comes from `develop`, so use-mode's three roles
   apply. It is outside the file table of P12.14, so the lead decides whether the table grows.
2. The four ArchUnit tests of finding 4. Write their reports under `target/`. Fault: after a
   build, `git status --porcelain --ignored` lists nothing outside `target/`. Same status as 1.
3. `plugins/TlaPlugin/pom.xml` and `support/Env.java`. Declare `tla.plan`, `tla.handover` and
   `tla.model` as system properties of Surefire and Failsafe, and make `Env` require them with no
   default. Fault: drop `tla.plan` from a scratch POM, and `CoverageTest` fails with a message
   that names `tla.plan`.
4. `plugins/TlaPlugin/pom.xml`. Run Failsafe with `forkCount` 2 and `tla.work` at
   `target/work-${surefire.forkNumber}`. Fault: with `forkCount` 1 in a scratch POM, the
   one-file run of the Perf box is slower. The gain, about 88 s to 50 s, is an estimate.
5. `plugins/TlaPlugin/pom.xml`, `gate.sh` and `libs.tsv`. Run Checkstyle 10.21.1 with
   `maven-checkstyle-plugin` `check` at `verify` of the plugin module, and drop it from
   `gate.sh` and its row from `libs.tsv`. Fault: a scratch source with a violation fails
   `verify` with the rule name.
6. `ci/check-outside-maven.py`, `ci/outside-maven.tsv`, `ci/test-check-outside-maven.sh` and a
   step of the `light` job in `pr.yml`. Fault: the two planted cases of the proposed check.
7. `plugins/docs/monorepo-migration-plan.md`, P12.14. Measure the Perf box with
   `-pl plugins/TlaPlugin -am -amd`, the command that reaches `TlaPlugin/checks` as the `maven`
   job does. Fault: the reactor summary of each Perf run lists `use-plugin-tla-checks`.
8. `.claude/skills/verify-build/`, as the Skill box says. The promise on actions outside Maven
   cites the CI check of change 6 and is not driven by hand. `verify-build` is retired.
   `.claude/skills/verify-build-orchestration/` replaces it and checks the Bazel build against the
   Bazel documentation.

Left as they are: the upstream tests and `assembly:single` that `-am` runs, about 74 s per run.
None of the allowed means skips them. `maven-build-cache-extension` would, and it needs a scope
decision first.
