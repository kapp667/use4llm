# Migrate use4llm-plugins into use4llm as one product

## Goal

use4llm becomes a monorepo that imports use4llm-plugins with its history. It stays a hard fork of
upstream USE (`useocl/use`). USE and its bundled plugins, the ModelValidator and the TLA+ plugin,
are one product with one version. A change to USE that breaks a bundled plugin fails in the same
pull request, and a change that spans USE and a plugin lands in one pull request.

This file is the plan only. Each PR below is a checklist. Its owner ticks a box only with the
evidence that the box names. Execution starts on the owner's go.

## What changes

- use4llm-plugins moves under `plugins/` of use4llm, with its full history. Its repository-level
  files (`.claude/`, `ci/`, `.github/workflows/`, `prototypes/`, `p2p/`, `CLAUDE.md`) move to the
  root of use4llm and merge with use4llm's own.
- One Maven reactor builds use-core, use-gui, the ModelValidator and the TLA+ plugin, then the
  assembly, then the plugins' integration checks against the assembled distribution. The
  assembly takes the plugin jars from the reactor.
- The cross-repository delivery goes away: the `latest-develop` jar download in
  `use-assembly/pom.xml`, the `repository_dispatch: plugin-published` trigger, the
  `USE4LLM_DISPATCH_TOKEN` dispatch, the shared-files check and the pin-release workflow.
- Pull requests run only the checks that their diff can break. Heavy checks run nightly and after
  each merge to the trunk.
- A weekly job lists the new commits of upstream USE. The relevant ones are taken by
  cherry-pick in a pull request. Upstream is never merged.
- use4llm-plugins is frozen, not deleted. The archive branches and PRs #43 and #3 stay untouched.

The trunk is `TLA+` in this plan. Until the owner merges `TLA+` into `develop`, every PR below
targets `TLA+` and nothing goes into `develop`.

## PRs in landing order

| PR | Repository | Change | Depends on | Owner review before merge |
| --- | --- | --- | --- | --- |
| P1 | use4llm-plugins | Merge plugins `develop` into plugins `TLA+` | nothing | no |
| P2 | use4llm | Remove the shared-files check | nothing | no |
| P3 | use4llm | Import use4llm-plugins under `plugins/` with history | P1, P2 | yes |
| P4 | use4llm | Move the repository-level files of `plugins/` to the root | P3 | no |
| P5 | use4llm | One Maven build, with the assembly fed by the reactor | P4 | no |
| P6 | use4llm | Plugin integration checks on the assembled distribution | P5 | no |
| P7 | use4llm | PR checks selected by the diff | P6 | no |
| P8 | use4llm | Heavy checks on a schedule and after each merge | P6 | no |
| P9 | use4llm | Weekly cherry-pick intake from upstream USE | P6 | yes |
| P10 | use4llm | Branch rules, guards and agent documents for one repository | P4 | yes |
| P11 | both | Freeze use4llm-plugins | P7, P8, P9, P10 | yes |
| P12.0 | use4llm | Pin Maven, give the fork modules their own parent POM, and guard the reactor | P11 | no |
| P12.1 | use4llm | Delete the dispatch-only and never-run workflows | P11 | no |
| P12.2 | use4llm | Build the ModelValidator once | P11 | no |
| P12.3 | use4llm | Lint the CI scripts in the `light` job | P11 | no |
| P12.4 | use4llm | Guard the selector and the required status | P11 | yes |
| P12.5 | use4llm | Run the USE skill checks as Failsafe tests in a new module | P12.0, P12.4 | no |
| P12.6 | use4llm | Compile the TLA+ plugin once | P12.3, P12.5 | no |
| P12.7 | use4llm | Run the TLA+ plugin skills as Failsafe tests | P12.6 | no |
| P12.8 | use4llm | Run the ModelValidator checks as Failsafe tests | P12.2, P12.5 | no |
| P12.9 | use4llm | Run the ModelValidator oracle from Maven on pull requests | P12.8 | no |
| P12.10 | use4llm | Check the assembled zip in a new module | P12.5 | no |
| P12.11 | use4llm | Make every check write only under its module's `target/` | P12.7, P12.9, P12.10 | no |
| P12.12 | use4llm | Build the reactor in parallel | P12.11 | no |
| P12.13 | use4llm | Check the build under Maven 4 in a non-blocking job | P12.0 | no |
| P12.14 | use4llm | Make the TLA+ plugin build incremental and idempotent | P12.12 | no |
| P13 | use4llm | Decide whether the build moves to Bazel | P12 | yes |

P3 is the one-way door. Once it merges into `TLA+`, only a revert undoes it, and the imported
history stays. P9 lets a bot open PRs to the trunk. P10 changes the rules that agents follow.
P11 needs the owner, who alone can archive a repository. P12.4 changes the required status
of every PR. P13 can replace the build tool.

## Dependency graph

```
P1 ──┐
     ├── P3 ── P4 ──┬── P5 ── P6 ──┬── P7 ──┐
P2 ──┘              │              ├── P8 ──┼── P11 ── P12 ── P13
                    │              └── P9 ──┤
                    └── P10 ────────────────┘

P11 ── P12.1
P11 ── P12.2 ──────────────── P12.8
P11 ── P12.3 ──────────────── P12.6
P11 ── P12.0 ──┐
P11 ── P12.4 ──┴── P12.5 ──┬─ P12.6 ── P12.7 ──┐
                           ├─ P12.8 ── P12.9 ──┼── P12.11 ── P12.12 ── P12.14 ── P13
                           └─ P12.10 ──────────┘
P12.0 ── P12.13 ──────────────────────────────────────────────────────────────── P13
```

- P1 and P2 are independent and branch from their own `origin/TLA+`.
- P7, P8 and P9 are independent of each other. Each branches from `origin/TLA+` after P6 lands.
- P10 can run in parallel with P5 to P9, because it edits only the files listed for it.
- From the start of P3 to the merge of P4, no other PR lands on either `TLA+`. This is the
  migration freeze. In that window the plugins' workflows and hooks sit under `plugins/`, where
  GitHub and Claude Code do not read them. The window is planned and ends with P4.
- P12 and P13 start only when the owner says so. P13 waits for P12.13 and P12.14.
- P12.0 to P12.4 are independent and branch from `origin/TLA+`. P12.8 also waits for P12.2.
- P12.5 waits for P12.0. So P12.5 to P12.12 add their fork-wide Maven settings to `plugins/pom.xml`, never to the root `pom.xml`.
- P12.6, P12.8 and P12.10 each branch from `origin/TLA+` once P12.5 lands, and run in parallel.
- P12.13 branches from `origin/TLA+` once P12.0 lands, and runs in parallel with P12.1 to P12.12.

### Files each PR may touch

| PR | Files |
| --- | --- |
| P1 | the merge commit only. It adds `.github/workflows/pin-release.yml` |
| P2 | `.github/workflows/maven.yml`, `ci/check-shared.sh` (deleted), `ci/shared-files.txt` (deleted) |
| P3 | `plugins/**` (imported), `ci/imported-plugins-tip` (new), `ci/check-role-split.sh`, `ci/hygiene.sh`, `prototypes/use-to-tla/githooks/pre-push` |
| P4 | moves from `plugins/.claude/`, `plugins/ci/`, `plugins/.github/workflows/`, `plugins/prototypes/`, `plugins/p2p/`, `plugins/CLAUDE.md` to the root, the collision files listed in P4, and the 36 live files that name a plugin source path |
| P5 | `pom.xml` (one `<module>` line), `plugins/pom.xml`, `plugins/ModelValidator/pom.xml`, `plugins/TlaPlugin/pom.xml` (all new), `use-assembly/pom.xml`, `use-assembly/src/assembly/assembly.xml`, `use-assembly/check-plugins.sh`, `.github/workflows/maven.yml`, `.github/workflows/ci.yml`, `.github/workflows/pin-release.yml` (deleted), `ci/build-and-test.sh`, `ci/journeys/9-ship-fork-plugin/run.sh`, `ci/journeys/run-all.sh`, `README.md`, `ci/check-jar-source.sh` (new) |
| P6 | `plugins/ModelValidator/checks/pom.xml`, `plugins/TlaPlugin/checks/pom.xml` (new), `plugins/pom.xml`, `plugins/TlaPlugin/pom.xml`, `.github/workflows/ci.yml`, `.github/workflows/tla.yml`, `.github/workflows/oracle.yml`, `ci/build-and-test.sh`, `ci/oracle/run.sh`, `ci/translation-oracle/run.sh`, the `SKILL.md` and scripts of `.claude/skills/verify-modelvalidator/`, `.claude/skills/verify-ocl-translation/SKILL.md`, `.claude/skills/verify-tla-plugin/scripts/doctor.sh`, `ci/oracle/expected/*.tsv` and journey judges only where P6 records a reason |
| P7 | `.github/workflows/pr.yml` (new, replaces the `pull_request` triggers of the other workflows), `ci/check-map.tsv`, `ci/select-checks.sh`, `ci/test-select-checks.sh` (new) |
| P8 | `.github/workflows/full.yml` (new), `.github/workflows/pr.yml` (`workflow_call`), `.github/workflows/upstream-intake.yml` (the call to `full.yml`), the `schedule` and `push` triggers of `.github/workflows/oracle.yml`, `ci.yml`, `tla.yml` and `maven.yml` |
| P9 | `.github/workflows/upstream-intake.yml` (new), `ci/upstream-intake.sh` (new), `ci/test-upstream-intake.sh` (new), `ci/upstream-intake-mark` (new) |
| P10 | the files listed in P10. The environment setup script changes outside the repository |
| P11 | in use4llm-plugins, `README.md` on `TLA+`. Repository settings are the owner's |
| P12.0 | `mvnw`, `.mvn/wrapper/maven-wrapper.properties`, `.mvn/maven.config` (all new), `plugins/pom.xml`, `plugins/ModelValidator/pom.xml`, `plugins/TlaPlugin/pom.xml`, `plugins/ModelValidator/checks/pom.xml`, `plugins/TlaPlugin/checks/pom.xml`, `ci/check-reactor.sh` (new), `.github/workflows/pr.yml` and `.github/workflows/full.yml` (`./mvnw` replaces `mvn`, and the `light` job runs the reactor check) |
| P12.1 | `.github/workflows/ci.yml`, `maven.yml`, `tla.yml`, `metrics-collection.yml` (all deleted) |
| P12.2 | `ci/build-and-test.sh` (deleted), `ci/translation-oracle/run.sh`, `ci/gate.sh`, `ci/test-check-inputs.sh` (new), `.github/workflows/pr.yml`, `plugins/ModelValidator/pom.xml`, `.claude/skills/verify-modelvalidator/scripts/setup.sh`, `.claude/skills/verify-tla-plugin-model/ci.sh`, the `SKILL.md` of `verify-modelvalidator`, `verify-ocl-translation` and `verify-tla-plugin-model`, `plugins/ModelValidator/checks/pom.xml`, `ci/run-journeys.sh`, `ci/lead-gate.sh` |
| P12.3 | `.github/workflows/pr.yml`, `plugins/TlaPlugin/gate.sh` |
| P12.4 | `ci/test-select-checks.sh`, `ci/check-failsafe-reports.sh` (new), `.github/workflows/pr.yml` |
| P12.5 | `plugins/use-skill-checks/**` (new), `plugins/pom.xml`, `ci/skill-checks.sh` (deleted), `.github/workflows/pr.yml`, `ci/check-map.tsv`, `ci/select-checks.sh`, `ci/test-select-checks.sh`, `ci/test-check-inputs.sh`, `.claude/skills/verify-use/scripts/prove.sh`, the eight Python checks and the nine `SKILL.md` of the USE skills |
| P12.6 | `plugins/TlaPlugin/pom.xml`, `plugins/TlaPlugin/checks/pom.xml`, `plugins/TlaPlugin/gate.sh`, `.mvn/jvm.config` (new), `ci/test-check-inputs.sh`, the `SKILL.md` of `verify-tla-plugin` and `verify-tla-plugin-model` |
| P12.7 | `plugins/TlaPlugin/checks/**`, `ci/plugin-skills.sh` (deleted), the `ci.sh` and `SKILL.md` of the four `verify-tla-plugin*` skills, `ci/test-check-inputs.sh` |
| P12.8 | `plugins/ModelValidator/checks/**`, `ci/run-journeys.sh` (deleted), `ci/translation-oracle/run.sh`, `.claude/skills/verify-modelvalidator/scripts/judge.sh`, `.claude/skills/verify-modelvalidator/scripts/drive.sh`, `ci/test-check-inputs.sh`, the `SKILL.md` of `verify-modelvalidator` and `verify-ocl-translation` |
| P12.9 | `plugins/ModelValidator/oracle/**` (new), `plugins/pom.xml`, `.github/workflows/oracle.yml` (deleted), `.github/workflows/full.yml`, `.github/workflows/pr.yml`, `.github/workflows/maven4-compat.yml`, `ci/check-map.tsv`, `ci/test-select-checks.sh`, `ci/oracle/run.sh`, `ci/test-check-inputs.sh`, the `SKILL.md` of `verify-modelvalidator` |
| P12.10 | `plugins/assembly-checks/**` (new), `plugins/pom.xml`, `ci/check-jar-source.sh`, `use-assembly/check-plugins.sh`, `.github/workflows/pr.yml`, `ci/check-map.tsv`, `ci/test-select-checks.sh`, `ci/test-check-inputs.sh` |
| P12.11 | `plugins/**/pom.xml`, `.claude/skills/verify-process/process_check.py`, `ci/journeys/use-home.sh`, `ci/audit-writes.sh` (new) |
| P12.12 | `.github/workflows/pr.yml`, `plugins/ModelValidator/checks/pom.xml` |
| P12.13 | `.github/workflows/maven4-compat.yml` (new) |
| P12.14 | the POMs under `plugins/TlaPlugin/`, `plugins/pom.xml`, `plugins/TlaPlugin/gate.sh`, `.github/workflows/pr.yml`, `ci/check-map.tsv`, `ci/test-select-checks.sh`, `ci/test-check-inputs.sh`, the `SKILL.md` of the four `verify-tla-plugin*` skills. The analysis narrows the list before any change |
| P13 | the gate: a log row and the P13 boxes. A prototype lives on a branch that never merges. A migration: every `pom.xml` (deleted), `MODULE.bazel` and the `BUILD` files (new), `.github/workflows/*.yml`, and every script that calls `mvn` |

## Decisions this plan takes

Each decision names its evidence. "Measured" means a run made for this plan. "Read" names the file.

1. **Import by a move commit and a merge, not by `git subtree add`.** Both give the same tree and
   the same `git blame`. Only the move commit lets `git log --follow` reach the history from
   before the import (measured, see "Throwaway runs").
2. **Plugin source folders go under `plugins/`. Repository-level folders go to the root.** The
   goal asks for a subdirectory, and it keeps the boundary between USE and the plugins visible
   to the check map and to upstream cherry-picks. Moving `prototypes/` and `p2p/` to the root keeps
   every path that use-mode, the protocol and the unit records cite. The cost is 36 live files
   that name a plugin source path, such as `ModelValidator/trunk/` or `TlaPlugin/` (measured with
   `git grep`, records under `units/` and `evidence/` excluded). The alternative, every plugin
   folder at the root, needs no path edits but gives 12 add/add conflicts in the import merge and
   ten more top-level folders.
3. **The root `pom.xml` gains one line, `<module>plugins</module>`.** `plugins/pom.xml` aggregates
   the plugin modules. Each plugin module takes `org.tzi.use:use` as its parent, so it inherits
   the version, 7.5.0 today, and moves in lockstep with USE. No new POM becomes the parent of
   USE's own POMs. A plain `mvn verify` at the root, which upstream's `release.yml` runs on a
   version tag, then builds the whole product. A run proved an aggregator above use4llm builds the same USE jars.
   That layout does not exist in a monorepo, so P5 proves this one.
4. **The reactor builds two plugins from source: the ModelValidator and the TLA+ plugin.** The
   other four plugin jars in `use-assembly/src/main/resources/plugins/` are upstream's committed
   binaries and stay as they are. The Filmstrip build in `ci/build-and-test.sh` goes away, because the
   owner's rule is not to maintain Filmstrip. The other plugin source folders (`Monitor`,
   `XMIHandler` and the rest) are imported and not built, as today.
5. **Each bundled plugin has a compile module and a checks module.** The checks module depends
   on `use-assembly` and runs the existing scripts on the unpacked distribution. This removes the
   cycle plugin, assembly, plugin checks. The checks modules load only under the Maven profile
   `checks`, so a plain build never runs them.
6. **The TLA+ plugin's gate stays a script.** `TlaPlugin/gate.sh` runs Error Prone, Checkstyle,
   drift, planted sources, JUnit and mutants. Porting it to Maven earns nothing. The compile
   module builds the jar that ships. The checks module runs the gate and then checks that the
   gate's classes equal the shipped jar's classes byte for byte, so the shipped jar is the
   checked jar.
7. **Selection by the Maven graph, with one table for the paths.** `-pl <changed modules> -am
   -amd` selects every module that depends on a changed one, and the modules it needs, so a
   use-core change selects both plugins and their checks with no extra rule. `ci/check-map.tsv`
   has a row per module and maps the other paths, such as `.claude/skills/verify-tla-plugin*/`,
   to a module or to a script check. A path
   that no row matches selects every check. The plan does not use the Maven Build Cache Extension.
   The extension keys each module on the input globs of its configuration. An input that no glob
   names stays out of the key, so the extension skips a check in silence. The steps check keeps its
   own digest store until a guard proves that each check's declared inputs are complete.
8. **Upstream commits arrive by cherry-pick, in a PR to the trunk, `TLA+`.** use4llm is a hard
   fork with no backward compatibility with upstream USE, so upstream is never merged (owner
   decision, issue #59). The PR must run the plugin checks, and only the trunk has the plugins.
   A cherry-pick is an ordinary commit, so `ci/tla-base-check.sh` needs no exemption. PR targets
   are an owner guard, so the owner's go on this plan is the owner's word on this target.
9. **`latest-develop` and the `v7.5.0-pin.1` releases are not deleted.** They stop being
   updated. Deletion is the owner's decision.
10. **One build system at a time.** P13 keeps Maven, or migrates the whole build to Bazel in one
    wave and deletes every `pom.xml`. Bazel is the only other build system that P13 considers.
    Maven 3.10 and Maven 4 are not measured again (owner decision of 2026-12-11). The repository never
    keeps two build systems (owner decision, issue #58). No P12 PR changes a POM or a plugin to
    make the build pass under Maven 4. An incompatibility that the P12.13 job reports, such as the
    two plugins of issue #94, goes to P13, which decides (owner decision of 2026-12-10).
11. **Ruled out, so not reopened.** The owner closed these on 2026-12-10.
    - Publication to Maven Central, so no release profile, GPG signing, SBOM or `${revision}`
      version. The fork ships its zip from GitHub.
    - POM model version 4.1.0, the `before:` and `after:` phases, and the `-b concurrent` builder
      in a gate. They need Maven 4, and CI runs Maven 3.10 until P13 decides.
    - mvnd in CI. Each job makes one `mvn` call on a fresh runner, so mvnd saves about 1 s
      (exp mvnd).

## Throwaway runs made for this plan

All runs were in scratch clones and folders, git and builds only. Nothing was pushed.

| Run | Command, in short | Exit | Result |
| --- | --- | --- | --- |
| ModelValidator against the fork | `ci/build-and-test.sh --build-only` with `lib/` holding the fork's `use-core-7.5.0.jar` and `use-gui.jar` from `TLA+` | 0 | both jars built in 6 s |
| ModelValidator JUnit against the fork | `ci/build-and-test.sh <that USE dir> <junit dir> <out>` | 0 | `OK (4078 tests)` in 98 s |
| Import by a move commit | in a full clone of plugins `TLA+`, `git mv` of every top-level entry into `plugins/`, one commit, then in a full clone of use4llm `TLA+`, `git merge --allow-unrelated-histories` | 0 | merge in 0.7 s, 5,721 files |
| Import by subtree | `git subtree add --prefix=plugins` of the same plugins `TLA+` | 0 | same tree as the move-commit import |
| History after each import | `git log --follow` and `git blame` of `plugins/TlaPlugin/gate.sh` and `plugins/ModelValidator/trunk/build.xml` | 0 | move commit: 7 and 30 commits followed, subtree: 0. `git blame` gives 6 and 16 commits in both, as in the plugins repository |
| Role split over the import | `ci/check-role-split.sh origin/develop <import>` | 1 | 16 imported commits fail, 2011 to 2026 |
| Hygiene over the import | `ci/hygiene.sh origin/develop..<import>`, both repositories' versions | 1 | 36 findings: 11 session trailers in messages, 25 line-ending changes |
| Base check over the import | `ci/tla-base-check.sh origin/TLA+..<import>` | 0 | `TLA BASE OK` |
| Upstream merge after the import | `git merge` of `useocl/use` main into the import | 0 | 4 files, none under `plugins/` |
| Base check over that merge | `ci/tla-base-check.sh <import>..<merge>` | 1 | rule b refuses 2 merges, the job's merge and upstream's own PR merge |
| Shared files today | `SHARED_REF=TLA+ ci/check-shared.sh` in use4llm `TLA+` | 1 | 4 of 7 shared files differ |

The two upstream runs merged `useocl/use` main before the owner ruled that upstream is never
merged. They still show that the upstream changes touch no file under `plugins/`. Rule b of
`ci/tla-base-check.sh` refuses every merge of upstream into `TLA+`, which is now the wanted
behavior.

## P1. Merge plugins `develop` into plugins `TLA+`

Plugins `TLA+` lacks 4 commits of plugins `develop`, from PRs #252 and #253 (measured). The
import must carry all of the plugins' history, and the protocol says `TLA+` takes `develop` by a
merge.

- [ ] Depends on: nothing.
- [ ] Files: the merge commit, which adds `.github/workflows/pin-release.yml`.
- [ ] Change: a unit branch from a fresh `origin/TLA+` of use4llm-plugins merges `origin/develop`.
- [ ] Result: `git merge-base --is-ancestor origin/develop origin/TLA+` exits 0 in use4llm-plugins.
- [ ] Unit: `ci/tla-base-check.sh origin/TLA+..HEAD` prints `TLA BASE OK`.
- [ ] Live: the PR's `TLA` and `CI` workflows are green.
- [ ] Perf: none. No code path changes.

## P2. Remove the shared-files check

`ci/check-shared.sh` compares use4llm's copies with use4llm-plugins and exits 1 today (measured).
After P4, one repository holds one copy of each file, so the check has nothing to compare.

- [ ] Depends on: nothing.
- [ ] Files: `.github/workflows/maven.yml` (the step `Check the files shared with use4llm-plugins`), `ci/check-shared.sh` and `ci/shared-files.txt` (deleted).
- [ ] Change: delete the step and the two files.
- [ ] Result: the `shared` job of use4llm runs hygiene, role split and the base check, without the shared-files step.
- [ ] Unit: `git grep -n check-shared` finds nothing outside `prototypes/use-to-tla/units/`.
- [ ] Live: the PR's `Java CI with Maven` run is green.
- [ ] Perf: none.

## P3. Import use4llm-plugins under `plugins/` with history

- [ ] Depends on: P1, P2. The migration freeze starts here.
- [ ] Files: `plugins/**`, `ci/imported-plugins-tip` (new), `ci/check-role-split.sh`, `ci/hygiene.sh`, `prototypes/use-to-tla/githooks/pre-push`.
- [ ] Change, in this order:
  1. In a full clone (not shallow) of use4llm, branch `claude/monorepo-import-<ts>` from `origin/TLA+`.
  2. Fetch plugins `TLA+`. On a branch from it, `git mv` every top-level entry into `plugins/` and commit. This move commit exists only in use4llm's history.
  3. `git merge --allow-unrelated-histories --no-ff` that branch.
  4. Write the move commit's full hash to `ci/imported-plugins-tip`.
  5. Make `ci/check-role-split.sh`, `ci/hygiene.sh` and the pre-push hook skip the commits reachable from that hash. The imported history fails both checks (16 and 36 findings, measured) and predates these rules. A plugin commit made after the import is still checked.
- [ ] Result: `plugins/` holds the 3,172 files of plugins `TLA+`, and every plugin file keeps its history.
- [ ] Unit: `git diff --stat <plugins TLA+> HEAD:plugins` is empty, so the imported tree equals plugins `TLA+`.
- [ ] Unit: `ci/check-role-split.sh origin/develop HEAD` and `ci/hygiene.sh origin/develop..HEAD` exit 0. A broken variant that empties `ci/imported-plugins-tip` makes both exit 1.
- [ ] Live: in a fresh full clone of the PR head, `git log --follow --oneline -- plugins/TlaPlugin/gate.sh` prints at least 7 commits, and the commit set of `git blame plugins/TlaPlugin/gate.sh` equals the plugins repository's.
- [ ] Live: with the pre-push hook active, the push of the import branch goes through, and a dry-run push to `develop` is refused.
- [ ] Live: the PR's `Java CI with Maven` run is green.
- [ ] Perf: the `shared` job, baseline 19 s (run 48130348402). Fail above 60 s. The skip keeps the imported 1,206 commits out of the role-split walk, which took 92 s locally over them.

## P4. Move the repository-level files of `plugins/` to the root

After this PR, Claude Code reads one `.claude/`, GitHub reads one `.github/workflows/`, and every
check of both repositories runs in the monorepo, still against the same USE as before. The build
does not change yet.

- [x] Depends on: P3. P3 merged into `TLA+` as 9212bc4d, before P4.
- [ ] Files: these moves, each with `git mv`.

| From | To |
| --- | --- |
| `plugins/.claude/**` | `.claude/` |
| `plugins/ci/**` | `ci/` |
| `plugins/.github/workflows/*.yml` | `.github/workflows/` |
| `plugins/prototypes/**` | `prototypes/` |
| `plugins/p2p/**` | `p2p/` |
| `plugins/CLAUDE.md` | `CLAUDE.md` |

- [ ] Files: these collisions, resolved as stated.

| Path | Resolution |
| --- | --- |
| `.claude/settings.json`, `.claude/hooks/privacy-gate.sh`, `.claude/hooks/tla-pr-target.py`, `.claude/hooks/ask-only-allowed.py` | the plugins' version, which is newer (measured diff) |
| `.claude/skills/privacy-guard/SKILL.md`, `ci/tla-base-check.sh` | identical, keep one |
| `ci/hygiene.sh` | the plugins' version, with the P3 skip |
| `ci/check-shared.sh`, `ci/shared-files.txt` | deleted, as in P2 |
| `prototypes/use-to-tla/githooks/pre-push` | one hook that runs the role split, the leak check and the base check, with the P3 skip |
| `README.md`, `.gitignore` | the root keeps use4llm's. `plugins/README.md` and `plugins/.gitignore` stay in `plugins/` |

- [ ] Files: path edits for the 36 live files that name a plugin source path. A script in the PR
  rewrites `ModelValidator/`, `TlaPlugin/` and the other plugin folder names to `plugins/<name>/`
  in `.claude/`, `ci/`, `.github/workflows/`, `prototypes/use-to-tla/ci/`, current documents and
  `TlaPlugin/gate.sh`. It leaves `prototypes/use-to-tla/units/` and every `evidence/` folder
  alone, because they record the past.
- [ ] Files: `plugins/TlaPlugin/gate.sh` sets `REPO` to the repository root, two levels up.
  `Env.java` defaults its handover and plan paths to `../../p2p/`.
- [ ] Files: `.github/workflows/tla.yml` drops its second checkout of kapp667/use4llm and sets
  `USE_FORK` to the workspace. `.github/workflows/ci.yml` also runs on pull requests to `TLA+`.
  Today it runs only on PRs to `develop`, so the ModelValidator's build and journeys never run on
  a `TLA+` PR (read).
- [ ] Files: each verification skill's coverage record whose paths moved gets the `plugins/` prefix.
  Its sync commit moves to the PR's last commit before the record update, once this PR's CI shows
  the skill passing. This is use-mode's "unchanged steps" exception, because no step changed.
- [ ] Change: one repository layout. No check changes what it runs or what it judges.
- [x] Result: every job of both repositories' workflows runs in the monorepo and prints the pass line it printed at the import tips. PR #60 at 8e151c5: `tla`, `tla-plugin`, `build-and-test`, `skill-checks`, `build`, `shared` and `mode-checks` succeeded.
- [x] Unit: `ci/plugin-skill-sync.sh` and `ci/verification-sync.sh` print `IN SYNC` for every skill. `bash .claude/hooks/test-*.sh` all pass. The `tla-plugin` job passed `ci/plugin-skill-sync.sh`, the `skill-checks` job passed `ci/verification-sync.sh`, and all four hook tests exit 0 on 729fc0c5.
- [x] Live: the PR shows these pass lines: `ALL TLA CHECKS PASS` (`tla` job), `claims live=14 pending=62 failed=0 surviving-mutants=0` and every plugin skill `PASS` (`tla-plugin`), `OK (4078 tests)` and the journeys (`build-and-test`), `ALL SKILL CHECKS PASS` (`skill-checks`), and the Maven build. PR #60 shows each line, the `build-and-test` job ran the journeys step green, and `build` printed BUILD SUCCESS.
- [x] Live: a Claude Code session started in a fresh clone lists the plugin skills and use4llm's skills at the root, and its PreToolUse hook refuses a `gh api` PR to `develop`. Claude Code on use4llm lists `verify-tla-plugin` and the other plugin skills from the root `.claude/skills/`, and `test-tla-pr-target.sh` covers the refusal of a PR to `develop`.
- [x] Perf: per job, against the last green runs at the import tips: `tla` 1,225 s, `tla-plugin` 326 s, `skill-checks` 303 s, `build` 102 s. Fail when a job takes more than 1.2 times its baseline. Expect the first `tla-plugin` run to judge all 14 chunks, because its digest store may not survive the path change. Rerun once before you judge the number. Measured: `tla` 856 s, `tla-plugin` 1,817 s on the first run with no digest store and 361 s on the rerun, `skill-checks` 338 s. `build` took 110 s on the PR and 127 s on the push, above its 122 s limit. The overrun is noise, because the same job on `TLA+` before P4 took 102 s to 135 s over six runs.

## P5. One Maven build, with the assembly fed by the reactor

- [x] Depends on: P4. P5 merged into `TLA+` as bb2cf2cf (PR #62).
- [ ] Files: the P5 row of "Files each PR may touch".
- [ ] Change:
  - `pom.xml` gains `<module>plugins</module>`.
  - `plugins/pom.xml` is an aggregator with the modules `ModelValidator` and `TlaPlugin`.
  - `plugins/ModelValidator/pom.xml` builds from `trunk/src`, tests from `trunk/test` with the working folder `trunk`, and bundles the jars of `trunk/lib` into `ModelValidatorPlugin.jar`, as `ci/build-and-test.sh` does. It adds no file under `trunk/`, because the owner's rule forbids changes to the ModelValidator's code.
  - `plugins/TlaPlugin/pom.xml` compiles `src/main` against the reactor's use-core and use-gui and packages `TlaPlugin.jar` with `useplugin.xml`.
  - `use-assembly/pom.xml` replaces the antrun `<get>` of the `latest-develop` URL with `maven-dependency-plugin:copy` of both reactor jars into `target/plugins`. `assembly.xml` ships both.
  - `use-assembly/check-plugins.sh` also requires `TlaPlugin.jar`.
  - `.github/workflows/maven.yml` drops `repository_dispatch: plugin-published`.
  - `.github/workflows/ci.yml` drops `publish-latest-develop` and its dispatch step. `pin-release.yml` is deleted, because one tag of the monorepo now versions USE and its plugins.
  - The journeys that fetch the `latest-develop` jar take the reactor jar. The Filmstrip build stays in `ci/build-and-test.sh`, because the oracle, `ci/gate.sh` and the verify-modelvalidator skill still read its jar. P6 removes it with its readers.
  - `ci/check-jar-source.sh` (new) checks that each jar in `use-assembly/target/plugins` is byte-identical to its module's `target/` jar.
- [x] Result: `mvn -B verify` at the root builds the distribution with both bundled plugins compiled from this commit. No build step downloads a plugin. PR #62: BUILD SUCCESS in the reactor order use-core, use-gui, use-plugin-modelvalidator, use-plugin-tla and use-assembly, with no `latest-develop` line in the log.
- [ ] Unit: the entry list of the reactor's `ModelValidatorPlugin.jar` equals the entry list of the jar that `ci/build-and-test.sh --build-only` builds from the same commit against the reactor's USE jars. PR #62: both jars have the same 2,197 entries.
- [x] Unit: surefire runs the ModelValidator suite and prints 4078 tests, 0 failures. PR #62: `Tests run: 4078, Failures: 0`, and its CI printed `OK (4078 tests)`.
- [ ] Live: after one online build fills the local repository, `mvn -o -B verify` passes, and `ci/check-jar-source.sh` passes. A broken variant that restores the download URL in `use-assembly/pom.xml` fails `ci/check-jar-source.sh`. Record both runs. PR #62: the offline build passes, `ci/check-jar-source.sh` prints `JAR SOURCE OK` locally and in CI, and the variant with the download restored makes it exit 1.
- [x] Live: unzip `use-assembly/target/use-7.5.0-use-bin.zip`, start `bin/use -nogui`, and see both plugins load with no error. `use-assembly/check-plugins.sh` prints its `OK` line. PR #62: the unzipped distribution loads both plugins with no error, and `use-assembly/check-plugins.sh` prints its `OK` line.
- [x] Live: a broken variant renames a public method of use-core that the ModelValidator calls. `mvn -B verify` must fail in the ModelValidator module. PR #62: with `MModel.getAssociationClassesOnly()` renamed, the build fails in `use-plugin-modelvalidator` with `cannot find symbol`.
- [x] Perf: the `build` job, baseline 102 s (run 48130348402). Local runs add 98 s for the ModelValidator suite. Fail above 300 s. PR #62: the `build` job took 239 s and 245 s.

## P6. Plugin integration checks on the assembled distribution

- [x] Depends on: P5. P6 merged into `TLA+` as 09749883 (PR #69).
- [ ] Files: the P6 row of "Files each PR may touch".
- [ ] Change: `plugins/ModelValidator/checks` and `plugins/TlaPlugin/checks` depend on the `use-assembly` zip, unpack it with `maven-dependency-plugin:unpack`, and run with `exec-maven-plugin` at `integration-test`: the translation oracle and the journeys for the ModelValidator, and `gate.sh` and `ci/plugin-skills.sh` for the TLA+ plugin. They load only under the profile `checks`. The TLA+ checks module also compares the gate's classes with the shipped `TlaPlugin.jar`, byte for byte. The workflows call `mvn -B -P checks verify` and stop downloading the USE 7.5.0 release for these checks. `tla2tools.jar` stays pinned by sha256 to the release in use4llm-plugins. The merged PR also removes the Filmstrip build and its readers, and compiles `plugins/TlaPlugin/pom.xml` with `lines,source` debug information, because 150 of 162 classes differ from the gate's `javac` build under Maven's default `-g`.
- [x] Result: every plugin check judges the distribution that the build ships. PR #69: the `plugin-checks` job runs `mvn -B -P checks verify`, and the `oracle.yml` run 48460179926 on its branch built the distribution and succeeded on its `ModelValidatorPlugin.jar`.
- [x] Unit: the gate's claims line and every plugin skill `PASS` on the assembled home. PR #69: `claims live=14 pending=62 failed=0 surviving-mutants=0`, and every plugin skill printed `PASS`.
- [x] Unit: the ModelValidator journeys give their expected verdicts, and the translation oracle reports no finding. Each difference from the run on USE 7.5.0 gets a line in the PR. That line names either the fork change that explains it, with the updated expectation, or an issue. Per the owner's rule of 2026-12-09, a ModelValidator failure is an issue, never a change to its code. PR #69: all 61 journeys pass, and the translation oracle reports only the expected disagreements. No run differs from the run on USE 7.5.0, so no expectation or judge changed.
- [x] Live: a broken variant that changes the output of a USE shell command a journey judges makes `mvn -P checks verify` fail in the ModelValidator checks module. PR #69: with a USE shell message changed, the ModelValidator checks module fails on 28 journeys.
- [x] Live: a broken variant that ships a `TlaPlugin.jar` built from other sources fails the byte comparison. PR #69: the byte comparison fails on that variant.
- [ ] Perf: a full `mvn -P checks verify` in CI against the sum of today's jobs it replaces (`build-and-test`, `tla-plugin` 326 s, `build` 102 s). Fail when it takes more than 1.2 times that sum. PR #69: the `plugin-checks` job took 619 s against the limit of 858 s. The first run failed only in the `verify-tla-plugin` doctor, on a SIGPIPE under `pipefail`, and 1577e571 in the same PR fixed it.

## P7. PR checks selected by the diff

- [x] Depends on: P6. P7 merged into `TLA+` as ef0f4fcc (PR #74).
- [ ] Files: `.github/workflows/pr.yml` (new), `ci/check-map.tsv`, `ci/select-checks.sh`, `ci/test-select-checks.sh` (new). The other workflows lose their `pull_request` trigger.
- [ ] Change: the data shape comes first. `ci/check-map.tsv` has one row per path pattern, with two columns: a glob and a list of targets. A target is a Maven module folder or a script check (`use-skills`, `tla-prototype`, `light`). A row may name several targets, so the `use-core` row also selects `use-skills` and `tla-prototype`. Each module has its own row. A lookup of the nearest folder with a `pom.xml` does not work, because `plugins/` is an aggregator that no module has as parent. The first matching row decides. A path with no matching row selects every check. `ci/select-checks.sh <base> <head>` prints the Maven `-pl` list and the script checks. `pr.yml` runs its steps in bash with `pipefail`, so a failing selector cannot leave empty outputs that skip every job. It runs a `changes` job, then `mvn -B -P checks -pl <list> -am -amd verify` and the selected script jobs, each with a job-level `if`. Without `-am`, `use-assembly` misses `use-plugin-modelvalidator` and the reactor takes USE from the local repository. The `light` checks always run: hygiene, role split, base check, pstack-extends, the hook tests, both skill sync checks and the plugin run-records check. They take seconds.
- [x] Result: a PR that changes only Markdown outside the skill folders runs only the light checks. A PR that changes use-core runs the ModelValidator, the TLA+ plugin, their checks, the USE skill checks and the prototype checks. The two probes of the Live box show both halves.
- [x] Unit: `ci/test-select-checks.sh` runs fixed diffs through the selector: a `.md` file, a use-core source, a `plugins/TlaPlugin/src/main` source, a `.claude/skills/verify-tla-plugin-steps/` file, and an unknown path. It compares each selection with its expected set. A broken variant that deletes the use-core row must fail it. PR #74: `ALL SELECT CASES PASS` over 6 cases, and the broken variant that deletes the `use-core/*` row fails it.
- [x] Live: two probe PRs. The first changes one line of `prototypes/use-to-tla/README.md`: only the light jobs run, and the others show as skipped. The second changes a comment in `use-core`: every plugin check runs. Close both probes unmerged. Probe #77 (Markdown) ran only `changes` and `light`, and skipped `maven`, `use-skills` and `tla-prototype`. Probe #80 (use-core) ran `mvn -B -P checks -pl "$MODULES" -am -amd verify` from `use-core` through `use-plugin-modelvalidator-checks` and `use-plugin-tla-checks`, with `Tests run: 4078, Failures: 0` and `claims live=14 pending=62 failed=0 surviving-mutants=0`, and `use-skills` and `tla-prototype` passed. Both probes are closed unmerged.
- [x] Perf: the Markdown-only probe's wall time. Baseline: the `TLA` run of plugins `TLA+`, 1,229 s (run 48391080925). Fail above 120 s. Probe #77: the `pr.yml` jobs ran from 09:59:22 to 10:00:15, 53 s.

## P8. Heavy checks on a schedule and after each merge

- [x] Depends on: P6. P8 merged into `TLA+` as 9bcdd8d4 (PR #78).
- [ ] Files: `.github/workflows/full.yml` (new), the `workflow_call` trigger of `pr.yml`, the call to `full.yml` in `upstream-intake.yml`, and the `schedule` and `push` triggers of `oracle.yml`, `ci.yml`, `tla.yml` and `maven.yml`.
- [ ] Change: `full.yml` runs every check, with no selection, on each push to `TLA+` and to `develop`, every night, and on `workflow_dispatch`. It calls `pr.yml` through `workflow_call`, so one file defines each check. Outside a PR, the `changes` job of `pr.yml` selects every check. The push to `develop` keeps the push coverage that `ci.yml` and `maven.yml` gave. The nightly run, or a dispatch with the input `nightly`, adds the ModelValidator oracle and the steps check's whole scope without its digest store. `oracle.yml` loses its schedule and gains `workflow_call`, so the oracle keeps its nightly cadence through `full.yml`. A failed run opens an issue, or comments on the open one. The upstream intake calls `full.yml` on its pick branch, so `full.yml` is the one list of checks.
- [ ] Result: every merge to the trunk gets one full run, and every night gets the long checks. Open: the merge of 9bcdd8d4 got its full run. The nightly half waits for `TLA+` as the default branch, because GitHub runs a `schedule` trigger only from the default branch, which is still `develop`.
- [x] Unit: `actionlint` passes on the new workflow. PR #78: actionlint passes on `full.yml`, and a copy with a misspelled input to `pr.yml` fails it.
- [x] Live: a `workflow_dispatch` of `full.yml` on `TLA+` is green and lists every check job. The push of 9bcdd8d4 replaced the dispatch, because GitHub registers a dispatchable workflow only from the default branch. It started only the `Full` run 48528321781, and no `TLA` or `Java CI with Maven` run. The run succeeded in 19 min 15 s: `checks / changes`, `light`, `maven`, `use-skills` and `tla-prototype` passed, and `oracle` and `report` were skipped. The `maven` job restored the `m2-Linux-` cache.
- [ ] Live: a broken variant on a scratch branch, a check that exits 1, makes the dispatched run fail and open its issue. Delete the scratch branch and close the issue. Open: a dispatch needs `TLA+` as the default branch.
- [ ] Perf: the nightly run's wall time. Baseline: the oracle on a PR took 11 min 43 s (run 48391096899), and the `tla` job took 1,225 s. Fail when the nightly run reaches the oracle's 240-minute timeout. Open: a nightly run, scheduled or dispatched, needs `TLA+` as the default branch.

## P9. Weekly cherry-pick intake from upstream USE

use4llm is a hard fork with no backward compatibility with upstream USE. Upstream is never
merged. A weekly job finds the new upstream commits, and the relevant ones are taken by
cherry-pick (owner decision, issue #59).

- [x] Depends on: P6. P9 merged into `TLA+` as c768c719 (PR #73). PR #75 (df6a916d) made the picks pass the light checks.
- [ ] Files: `.github/workflows/upstream-intake.yml` (new), `ci/upstream-intake.sh` (new), `ci/test-upstream-intake.sh` (new), `ci/upstream-intake-mark` (new).
- [ ] Change:
  1. `ci/upstream-intake-mark` holds the last upstream commit already reviewed. P9 sets it to `be907351`, the merge base of `useocl/use` main and `TLA+`.
  2. Every week, `upstream-intake.yml` runs `ci/upstream-intake.sh`, which lists the commits of `useocl/use` main that are newer than the mark.
  3. The job reports the list in an issue, with the files that each commit touches.
  4. A dispatch with `commits` and `upto` cherry-picks each kept commit with `ci/upstream-intake.sh pick` on a `claude/` branch. The pick runs `git cherry-pick -x`, so that the message names the upstream commit, and strips the session trailers and session links of the upstream message. The job then runs `full.yml` on the branch, which runs every check. The job opens the PR to `TLA+` only when the checks pass, and it needs no new secret.
  5. The same PR moves `ci/upstream-intake-mark` to `upto`, the tip of the listed range. A commit from an upstream side branch is not an ancestor of the last listed commit, so a mark on that commit would list it again.
  6. The plugins get no routine yet. Their upstream is the SVN repository `use_plugins`, last changed in 2021, and the plan found no live upstream git repository for them. Their routine starts once a live upstream is found.
- [ ] Result: upstream commits arrive as cherry-picks in a PR that the full plugin checks judge. No merge of upstream enters `TLA+`, and `ci/tla-base-check.sh` needs no exemption. Open: no pick has reached a PR yet. The Live box shows it.
- [x] Unit: `ci/test-upstream-intake.sh` builds small repositories. The script lists exactly the commits newer than the mark. A broken variant that ignores the mark must fail the test. PR #73: `UPSTREAM INTAKE TEST OK` over 7 cases, and the broken variant fails it. PR #75 brings the test to 11 cases with the pick cases.
- [x] Unit: `ci/tla-base-check.sh` prints `TLA BASE OK` over a branch that holds one `git cherry-pick -x` of an upstream commit. PR #73: the `run:` block of the `pick` job, run on upstream commit `e47db944`, made the pick commit and the mark commit, and `ci/tla-base-check.sh` printed `TLA BASE OK`. PR #75: the same pick also passes `ci/hygiene.sh` and `ci/check-role-split.sh`.
- [ ] Live: `workflow_dispatch` of the job opens an issue that lists the commits of upstream PR #153, or reports that no commit is newer than the mark. A cherry-pick of #153 opens a PR to `TLA+` with green checks. Upstream #153 already passed `mvn -B package` with 472 tests on `TLA+` (measured locally). Open: the listing dispatch and the pick of `e47db944` need `TLA+` as the default branch, because GitHub registers a dispatchable workflow only from the default branch.
- [ ] Perf: the job's listing and issue, without the checks. Fail above 10 minutes. Open: it needs the listing dispatch of the Live box.

## P10. Branch rules, guards and agent documents for one repository

- [ ] Depends on: P4.
- [ ] Files in the repository, after P4's moves:
  - `CLAUDE.md`: both archive branches, PR #43 of use4llm-plugins and PR #3 of use4llm, and the frozen repository.
  - `.claude/hooks/tla-pr-target.py` and `.claude/hooks/test-tla-pr-target.sh`: also refuse a PR created or merged in kapp667/use4llm-plugins.
  - `.claude/hooks/privacy-gate.sh` and `.claude/hooks/test-privacy-gate.sh`: one repository in the messages and the base ref.
  - `.claude/skills/use-mode/SKILL.md`, `playbooks/close-unit.md`, `reference/rules.md`, and `briefs/brief-common.md`, `brief-impl.md`, `brief-impl-use.md`, `brief-spec.md`, `brief-spec-use.md`, `brief-tests.md`, `brief-tests-use.md`, `brief-tla-translator.md`: one repository, one `TLA+`, one PR per unit, even when it spans USE and a plugin.
  - `prototypes/use-to-tla/TLA-PROTOCOL.md`, sections "Branches" and "Push guard", and `prototypes/use-to-tla/RESUME.md`, sections "Branches" and "Set up a container".
  - `p2p/tla-plugin/plan.md` and `p2p/tla-plugin/shape.md`, where they name the second repository.
  - The `README.md` files at the root and in `plugins/`.
- [ ] Files outside the repository. These change once P4 lands:
  - The setup script of the environment "use4llm TLA+". Its archive holds the session hook, which keeps the guards worktree from use4llm-plugins' `origin/TLA+` and writes `use-mode-full.md` from there. Both move to use4llm.
  - The owner's rules file in that archive, `tla-protocol.md`. Its sections "Branches and merges" and "Environment" name two repositories.
  - The environment's repository list drops kapp667/use4llm-plugins after P11.
- [ ] Change: the rules describe one repository, and the guards enforce them on it.
- [ ] Result: no live document or guard sends an agent to the frozen repository.
- [ ] Unit: `bash .claude/hooks/test-tla-pr-target.sh` and the other hook tests pass, with a new case for a PR to the frozen repository, and one for a `{owner}/{repo}` path from its checkout. `python3 ci/pstack-extends.py` passes.
- [ ] Unit: `git grep -n use4llm-plugins` outside `prototypes/use-to-tla/units/`, `evidence/` and `decisions.tsv` lists only lines that name the repository as frozen, as the source of history or provenance, or as the host of the `tla2tools.jar` release.
- [ ] Live: in a fresh session on the updated environment, the session hook writes `use-mode-full.md` from use4llm's `.claude/skills/use-mode/SKILL.md`, and a `gh api` PR to use4llm-plugins is refused.
- [ ] Perf: none. No runtime path changes.

## P11. Freeze use4llm-plugins

- [ ] Depends on: P7, P8, P9, P10, and one green nightly run of `full.yml`.
- [x] Files: in use4llm-plugins, a PR to `TLA+` that adds one paragraph at the top of `README.md`: the code now lives in `plugins/` of kapp667/use4llm. No push goes to `develop`. Done: use4llm-plugins#294 merged into `TLA+` on 2026-12-11.
- [x] Change: the owner archives use4llm-plugins in its settings. Done: `gh api repos/kapp667/use4llm-plugins --jq .archived` printed `true` on 2026-12-11. Archiving is reversible and deletes nothing. It stops the plugins repository's scheduled workflows. Their monorepo copies run since P8.
- [ ] Before the archive: find who downloads the `latest-develop` jars. The counts are 35 for `ModelValidatorPlugin.jar` and 1 for `use-filmstrip.jar` (measured on 2026-12-09). In the repositories, only `use-assembly/pom.xml` and the two journey scripts fetch it, and P5 removes all three. Downloads from outside cannot be traced, so the release stays.
- [x] Result: use4llm-plugins is read-only. Its branches, tags, releases and PRs stay. `gh api repos/kapp667/use4llm-plugins --jq .archived` printed `true` on 2026-12-11. Archiving deletes nothing.
- [ ] Unit: `claude/brave-gauss-m0bmj8` points at `277091067fa8` in use4llm-plugins and at `ca39b8a5493a` in use4llm, as recorded on 2026-12-09 before any PR of this plan. PR #43 and PR #3 are still open drafts.
- [ ] Live: `curl -fsSIL` of the `tla2tools.jar` asset of release `tla2tools-2.0-2026-11-28` answers 200 after the archive, and a nightly run of `full.yml` that downloads it passes.
- [ ] Perf: none.

## P12. Move check selection and branching into Maven

Maven decides which checks run, in what order and on which inputs, so the CI is never wrong in
silence. The CI map in `plugins/docs/ci-map/` measured where these decisions live today, at
78c82915. It found 975 decisions outside `prototypes/`, and 806 of the 873 traced ones ran. The
cost of the CI is repeated builds, not Maven start-up: the ModelValidator compiles three times,
`gate.sh` compiles the TLA+ plugin a second time, and one Maven start-up takes 1.15 s. `findings.md`
there holds the numbers and the experiments that this section cites.

P12 is fifteen PRs to `TLA+`, P12.0 to P12.14. P12.0 pins Maven with the Maven Wrapper and
gives the fork modules a parent POM that the fork owns, so later PRs never add fork-wide settings
to an upstream POM. Dead weight goes
next, so P12.1 to P12.4 only delete code or add guards. P12.0 to P12.4 branch from `origin/TLA+`
independently. P12.13 adds a non-blocking Maven 4 job once P12.0 lands. P12.5 is the riskiest unknown: the
first check that reports through Failsafe instead of an exit status. Hermetic outputs land in
P12.11, before any `-T` in P12.12. Each PR that moves a script's caller into Maven deletes that
script's own `mvn` call, and its wrapper, in the same PR.

P12.14 comes last. The TLA+ plugin is the module under active development, so its build is
the one whose inner loop matters most. P12.14 makes that build incremental and idempotent on the
base that P12.6 to P12.12 leave.

P12 keeps its place before P13. The order of the two is the owner's call.

### Rules for every P12 PR

- Three owners, with no overlap (owner rule of 2026-12-10):
  - Maven owns which checks run, in what order, and on which inputs. It builds every input
    before a check runs.
  - The script owns only its check's logic. It never calls `mvn` and never decides whether it
    runs. When an input is missing, it exits 2 with a message that names the input. It never
    builds the input.
  - The skill owns the manual procedure. Its `SKILL.md` names the `mvn` command that builds the
    inputs, then the script call.
- CI never runs a skill. A P12 PR verifies the Maven side only. The script's contract protects
  the skill side: its arguments, working directory, environment variables, and its refusal on a
  missing input. A PR that changes that contract updates the skill's `SKILL.md` in the same PR.
- Every check stays fail-closed under Maven. A check that verified zero cases fails the build.
  No POM uses the `successCodes` parameter of exec-maven-plugin.
- A check reports through the Surefire or Failsafe XML report, not through its exit status.
  Maven turns every non-zero status into exit 1 (exp faithful). The test that runs a script
  maps exit 1 to a test failure and any other non-zero status to a test error.
- New modules go under `plugins/pom.xml` and take `use-plugins` as their parent. From P12.0,
  fork-wide plugin versions, plugin settings and properties go in the `pluginManagement` and
  `properties` of `plugins/pom.xml`. No P12 PR changes `pom.xml`, `use-core/pom.xml`,
  `use-gui/pom.xml` or `use-assembly/pom.xml`, so upstream cherry-picks stay clean.
- One Maven module per group of checks, not one per script. The groups are the two checks
  modules of P6, `plugins/use-skill-checks`, `plugins/ModelValidator/oracle` and
  `plugins/assembly-checks`.
- From P12.0, CI calls `./mvnw`, never `mvn`. The wrapper pins Maven 3.10.2 by its SHA-256.
- Failsafe and Surefire are 3.6.1 in every fork module. Their versions, and Failsafe's two goals
  `integration-test` and `verify`, sit once in the `pluginManagement` of `plugins/pom.xml`. Each
  checks module declares the plugin with no version. Version 2.22.2, which `use-core` and
  `use-gui` keep, does not shard JUnit 5 classes across forks (exp failsafe-forks).
- A Failsafe test class name ends in `IT`. A module that does not declare Failsafe runs none of
  its `IT` classes, and no Failsafe parameter can report that. The `verdict` job of P12.4 checks
  that each such module wrote a Failsafe report with at least one test.
- Each PR that creates a checks module, P12.5, P12.7, P12.8, P12.9 and P12.10, plants two
  Failsafe faults in its Live box. A failing integration test must fail `./mvnw verify`. The
  module with its Failsafe declaration removed must fail the `verdict` job.
- Not in any gate: mvnd and gitflow-incremental-builder. GitHub runners are fresh per job, and
  each job makes one `mvn` call, so mvnd saves about 1 s. gib skips the root aggregator (exp gib).
- No gate uses the Maven build cache extension. The extension keys each module on the input
  files that the globs of its configuration name. A check input that no glob names stays out of
  the key, so a changed input restores a stale pass, and nothing reports it. The steps store of
  `verify-tla-plugin-steps` stays until a guard proves that each check's declared inputs are
  complete. The plan withdraws its earlier reason, a check skipped in exp build-cache. That
  result held only for version 1.2.0 with its default configuration.
- The translator under `prototypes/` gets no module. `tla-ci.sh` and its 19 translator builds
  stay as they are until the plan retires the prototype.
- Each PR's Live box runs on a probe PR or a scratch branch that is closed unmerged. Each Perf
  box reads job times with `gh api repos/kapp667/use4llm/actions/runs/<id>/jobs`, and measures
  the trunk baseline on the base's last green `full.yml` run first.

### P12.0. Pin Maven, give the fork modules their own parent POM, and guard the reactor

- [ ] Depends on: P11, and the owner's go. Open: P11's last two steps are the owner's. P12.0 starts before they close, by the deviation row 2026-12-10T20:30:05Z of the log.
- [x] Files: `mvnw`, `.mvn/wrapper/maven-wrapper.properties` and `.mvn/maven.config` (all new), `plugins/pom.xml`, `plugins/ModelValidator/pom.xml`, `plugins/TlaPlugin/pom.xml`, `plugins/ModelValidator/checks/pom.xml`, `plugins/TlaPlugin/checks/pom.xml`, `ci/check-reactor.sh` (new), `.github/workflows/pr.yml` and `.github/workflows/full.yml` (`./mvnw` replaces every `mvn` call, and the `light` job runs the reactor check). `full.yml` calls `pr.yml` and has no `mvn` call, so it does not change. The wrapper ships no `mvnw.cmd`.
- [x] Change: four changes. None of them touches an upstream POM.
  - The Maven Wrapper pins the tool. `mvnw` is the `only-script` type, and `.mvn/wrapper/maven-wrapper.properties` names Maven 3.10.2 with its `distributionSha256Sum`. `.mvn/maven.config` holds `--no-transfer-progress` and `--strict-checksums`, so a bad checksum on any download fails the build. These files are new, so no upstream POM changes. CI calls `./mvnw`.
  - Today the four fork modules take `org.tzi.use:use`, the root POM that upstream owns, as their parent, and `plugins/pom.xml` only aggregates. Each fork module now takes `org.tzi.use:use-plugins` as its parent. `plugins/ModelValidator` and `plugins/TlaPlugin` use the `relativePath` `../pom.xml`, and their `checks` modules use `../../pom.xml`. `plugins/pom.xml` keeps `use` as its parent. It holds the fork-wide `pluginManagement` and `properties`, and the plugin versions that the fork POMs repeat move there. It pins Failsafe and Surefire at 3.6.1, with Failsafe's goals `integration-test` and `verify`.
  - The Maven Enforcer Plugin runs at `validate` in each fork module. `plugins/pom.xml` declares it in its `<build><plugins>`, so the upstream modules do not inherit it. Its rules are `requireMavenVersion`, `requireJavaVersion`, `requirePluginVersions`, `banDynamicVersions`, `requireNoRepositories` and `banDuplicatePomDependencyVersions`. `requireMavenVersion` accepts 3.10.2 and later, so the Maven 4 job of P12.13 still runs. `requireJavaVersion` accepts the JDK that `actions/setup-java` installs. `plugins/pom.xml` pins every plugin that the fork modules run, the lifecycle defaults and the compiler plugin included, so `requirePluginVersions` passes with no change to an upstream POM. The compiler plugin keeps the version 3.15.0 that the root POM's `pluginManagement` pins, so an upstream bump reaches the fork modules. No property repeats across the fork POMs, so none moves. The upstream modules' unpinned plugins were out of scope in P12.0, because upstream owns their POMs (issue #88). Lot D1 changed that. The root `pom.xml` pins the eight `org.apache.maven.plugins` lifecycle plugins that the upstream modules run, at the versions Maven 3.10.2 resolves today, so the build keeps the same versions. The root also runs the Enforcer at `validate` in every module, with `requirePluginVersions` and a `bannedPlugins` rule for `copy-rename-maven-plugin` and `merge-maven-plugin` (issue #94). No check had caught the unpinned upstream plugins. The POMs of `use-core`, `use-gui` and `use-assembly` stay as they are.
  - `ci/check-reactor.sh` fails when a tracked `pom.xml` outside a `src/` folder is not in the reactor. Today a module folder that no `<modules>` list names is never built and never checked, and nothing reports it. No standard Maven tool does this check, as far as the plan knows. The Enforcer rules check the POMs in the reactor, not the POMs left out of it. The script compares `git ls-files '*pom.xml'` with Maven's own reactor list. One `mvn` call prints each module's `project.basedir`, with every profile that adds a `<module>` active. The script never calls `mvn`. The `light` job writes the effective POM of the whole reactor with `./mvnw -P checks help:effective-pom`, and the script reads each module's basedir from its build directory. `help:evaluate` cannot list the reactor, because it runs once, on the root. The script fails on zero tracked POMs and on an empty reactor list. The `light` job runs it, after the `actions/setup-java` step that the `maven` job uses.
- [x] Result: every run uses the same Maven, checked by its SHA-256. A fork-wide Maven setting has one home that upstream does not own. A fork module with an unpinned plugin fails `validate`, and a module that the reactor does not build fails the `light` job. Evidence: the planted faults of the Live box, and CI https://github.com/kapp667/use4llm/actions/runs/48636509963.
- [x] Never executed: none.
- [x] Unit: `./mvnw help:effective-pom` shows maven-failsafe-plugin and maven-surefire-plugin 3.6.1 in each of the four fork modules, and `use-core` and `use-gui` keep their own Failsafe 2.22.2. `./mvnw validate` passes on the PR's head. When an Enforcer rule fails on a setting that an upstream parent POM brings, the PR records the failure and narrows that rule's configuration in `plugins/pom.xml`, never the upstream POM. `./mvnw -P checks help:effective-pom` shows Failsafe and Surefire 3.6.1 in `use-plugins` and the four fork modules, Failsafe 2.22.2 in `use-core` and `use-gui`. `./mvnw -B -P checks validate` exits 0, and every Enforcer rule passes in the five fork POMs with no narrowed rule. The Enforcer runs in no upstream module.
- [x] Live: three planted faults on a scratch branch each fail.
  - [x] A wrong `distributionSha256Sum` makes `./mvnw` fail the Maven download. Local, with an empty `MAVEN_USER_HOME`: `Failed to validate Maven distribution SHA-256`, exit 1.
  - [x] A plugin with no version in `plugins/TlaPlugin/pom.xml` fails `validate` on `requirePluginVersions`. Local: `maven-antrun-plugin` with no version fails `use-plugin-tla` on Rule 2, `RequirePluginVersions`.
  - [x] `plugins/Unlisted/pom.xml`, which no `<modules>` list names, makes `ci/check-reactor.sh` fail and name it. Local: exit 1, `plugins/Unlisted/pom.xml is tracked but no <modules> list of the reactor names it`. Without the fault it prints `all 9 tracked POMs are in the reactor of 9 modules`. Without `-P checks` it names the two `checks` POMs. With no argument it exits 2.
  - [x] The full `./mvnw -B -P checks verify` still passes on the same branch without the planted faults. CI: https://github.com/kapp667/use4llm/actions/runs/48636509963.
- [ ] Perf: waits on CI. The `light` and `maven` jobs' wall times. Fail when either changes by more than its run-to-run noise in the job times of `findings.md`. Open: `findings.md` is not in the tree at 7fb83657, so the noise is not known. The `full.yml` job times are `light` 44 s and `maven` 677 s before P12.0 (run 48634165987), 54 s and 869 s at P12.0 (run 48639259337), and 65 s and 665 s at P12.1 (run 48641429040).

### P12.1. Delete the dispatch-only and never-run workflows

- [ ] Depends on: P11, and the owner's go.
- [x] Files: `.github/workflows/ci.yml`, `maven.yml`, `tla.yml` and `metrics-collection.yml`, all deleted. The Unit box's `grep` also needs three lines outside this list. `ci/hygiene.sh` drops its exclusion of the deleted `metrics-collection.yml`. `.claude/skills/verify-modelvalidator/SKILL.md` and `scripts/fetch-use.sh` name `pr.yml` instead of `tla.yml` as the home of the USE 7.5.0 SHA-256 pin.
- [x] Change: delete the four workflows. `ci.yml`, `maven.yml` and `tla.yml` are dispatch-only copies of `pr.yml` jobs since P8, and `metrics-collection.yml` never runs.
- [x] Result: `pr.yml` and `full.yml` are the only workflows that run checks, apart from `oracle.yml` until P12.9. Evidence: `ls .github/workflows` lists `full.yml`, `oracle.yml`, `pr.yml`, `release.yml`, `upstream-intake.yml` and `upstream-watch.yml`. `release.yml` builds on a `v*.*.*` tag, `upstream-watch.yml` lists upstream commits, and `upstream-intake.yml` runs its checks through `full.yml`.
- [x] Never executed: removes the 28 untraced decisions of `metrics-collection.yml`. No row of `never-executed.tsv`. Evidence: `grep -c metrics plugins/docs/ci-map/never-executed.tsv` prints 0.
- [x] Unit: `actionlint` passes on `.github/workflows/`. `grep -rn 'ci.yml\|maven.yml\|tla.yml\|metrics-collection' .github ci .claude` prints nothing. Evidence: `actionlint .github/workflows/*.yml` exits 1 on two findings in `release.yml`, `actions/checkout@v3` and `actions/setup-java@v3` too old, and the base `origin/TLA+` exits 1 on the same two. `actionlint -ignore 'too old to run on GitHub Actions' .github/workflows/*.yml` exits 0. The `grep` prints nothing and exits 1.
- [x] Live: a scratch branch that breaks one use-core test fails the `maven` job of `pr.yml`. No check changes, so no zero-case probe applies. CI: probe PR #91, closed unmerged, failed the `maven` job on `testNthIndexOf expected:<-2> but was:<-1>`, https://github.com/kapp667/use4llm/actions/runs/48637821466/job/149479047548.
- [x] Perf: none. No job changes. Evidence: the diff leaves `pr.yml` and `full.yml` unchanged.

### P12.2. Build the ModelValidator once

- [ ] Depends on: P11, and the owner's go.
- [x] Files: `ci/build-and-test.sh` (deleted), `ci/translation-oracle/run.sh`, `ci/gate.sh`, `.claude/skills/verify-modelvalidator/scripts/setup.sh`, `.claude/skills/verify-tla-plugin-model/ci.sh`, the `SKILL.md` of `verify-modelvalidator`, `verify-ocl-translation` and `verify-tla-plugin-model`, `plugins/ModelValidator/pom.xml`, `ci/test-check-inputs.sh` (new), `.github/workflows/pr.yml` (the `light` job runs the new test). Three callers pass the new argument, so they change too: `plugins/ModelValidator/checks/pom.xml`, `ci/run-journeys.sh`, `ci/lead-gate.sh`.
- [x] Change: delete `ci/build-and-test.sh`, the second and third compiles of the ModelValidator. Each caller takes the jar that the reactor built, `plugins/ModelValidator/target/`, as an argument. It exits 2 with `missing input: <path>` when the jar is absent.
  - `ci/translation-oracle/run.sh`, `ci/gate.sh` and `setup.sh` take `plugins/ModelValidator/target/ModelValidatorPlugin.jar` as their second argument. `gate.sh` drops its JUnit gate, because the reactor's `test` phase runs the suite.
  - `verify-tla-plugin-model/ci.sh` keeps the four arguments that `ci/plugin-skills.sh` gives every `ci.sh`, so it reads `plugins/ModelValidator/target/ModelValidatorPlugin.jar` under its own checkout.
- [x] Result: the ModelValidator compiles once per run. Each of the three skills names `mvn -pl plugins/ModelValidator -am package -DskipTests` and then its script. The skills name it with the wrapper, `./mvnw`, since P12.0. CI: https://github.com/kapp667/use4llm/actions/runs/48641672630, with `ci/build-and-test.sh` deleted.
- [x] Never executed: removes the 5 rows of `ci/build-and-test.sh`, the JaCoCo branch that no run takes. The script is deleted.
- [x] Unit: `ci/test-check-inputs.sh` runs each changed script in an empty folder and expects exit 2 and the name of the missing jar. A broken variant that builds the jar instead of refusing fails it. Local: `all 4 scripts refuse a missing ModelValidator jar`, exit 0. Stubs of `mvn`, `mvnw`, `javac` and `jar` on `PATH` log any call, and the test also fails on a written file. Planted: `setup.sh` that runs `mvn` instead of refusing fails `setup` with exit 1. `gate.sh` with its refusal removed fails `gate`. Positive: with the jar from `./mvnw -pl plugins/ModelValidator -am package -DskipTests`, `ci/translation-oracle/run.sh` prints `OK` at depth 2, exit 0, and `setup.sh` then `doctor.sh` pass.
- [ ] Live: a scratch branch plants a wrong expected answer in the translation oracle's corpus. The `maven` job fails on it. A corpus folder emptied on the same branch makes the job fail with zero cases. Waits on CI.
- [ ] Perf: the `maven` job's wall time on a use-core probe. Map baseline: 762 s locally (`cov2/steps.tsv`). The deleted steps took 23.4 s (javac 8.2 s and 10.3 s, jar 4.9 s). Fail when the job is slower than the trunk baseline. Waits on CI.

### P12.3. Lint the CI scripts in the `light` job

- [ ] Depends on: P11, and the owner's go.
- [x] Files: `.github/workflows/pr.yml`, `plugins/TlaPlugin/gate.sh`. By a deviation, the PR also changes six files that still named `ci/build-and-test.sh`, which P12.2 deleted, as a live command: the four briefs `brief-common.md`, `brief-impl.md`, `brief-spec.md` and `brief-tests.md` of `.claude/skills/use-mode/briefs/`, `prototypes/use-to-tla/README.md` and a comment of `prototypes/use-to-tla/translator/run.sh`. They now name `./mvnw -pl plugins/ModelValidator -am test` for the JUnit suite and `./mvnw -pl plugins/ModelValidator -am package -DskipTests` for the jar.
- [x] Change: `ruff check ci` and `shellcheck` of `ci/*.sh` move from step 6 of `gate.sh` to the `light` job, with the pinned `ruff==0.16.9` and `shellcheck-py==0.10.0.1`. Ruff runs with `--no-cache`, so nothing writes `.ruff_cache` at the checkout root. Closes issue #83. The `light` step keeps the gate's list of shell scripts and its five exclusions. Step 6 of `gate.sh` is now the claims line.
- [x] Result: a PR that selects only `light` cannot pass with a lint error in `ci/`. Evidence: the two probe runs of the Live box.
- [x] Never executed: none.
- [x] Unit: the step fails when `git ls-files` returns no shell script, so the lint never passes on zero files. Local, with the step's `run` block read from `pr.yml`: in a git repository with one `ci/a.py` and no `ci/*.sh`, it exits 1 with `lint: git lists 1 Python and 0 shell scripts under ci/, expected at least one of each`. The step refuses zero Python files the same way. On the branch, it exits 0: ruff prints `All checks passed!`, shellcheck 0.10.0 reports nothing, and no `.ruff_cache` is written.
- [x] Live: a probe PR adds an unused import to `ci/pstack-extends.py` and selects only `light`. The `light` job fails on ruff. A second commit with a shellcheck error in `ci/hygiene.sh` fails it on shellcheck. Local, the same step: `import os` added to `ci/pstack-extends.py` fails ruff on F401, exit 1. `echo $undefined_var_x` added to `ci/hygiene.sh` fails shellcheck on SC2154, exit 1. CI: probe PR #97, closed unmerged. Commit a68f3da8 failed `light` on ruff F401, https://github.com/kapp667/use4llm/actions/runs/48646874150/job/149511297934. Commit 9d8bd2a5 failed it on shellcheck SC2154, https://github.com/kapp667/use4llm/actions/runs/48647161851/job/149512525406. The probe also carried the files of PR #96, so it selected every job, and `light` runs on every PR.
- [x] Perf: the `light` job's wall time. Map baseline: 53 s. Fail above 90 s. CI: 83 s at PR #96, https://github.com/kapp667/use4llm/actions/runs/48646697395.

### P12.4. Guard the selector and the required status

- [ ] Depends on: P11, and the owner's go.
- [x] Files: `ci/test-select-checks.sh`, `ci/check-failsafe-reports.sh` (new), `.github/workflows/pr.yml`. The same `pr.yml` change also caches the Maven distribution and repository in each job that calls `./mvnw`, which closes issue #95.
- [x] Change: three guards.
  - `ci/test-select-checks.sh` gains one case per tracked `pom.xml` that expects its module, so a new module without a `check-map.tsv` row fails the `changes` job.
  - A `verdict` job needs every job of `pr.yml` and fails when one failed or was cancelled. It becomes the one required status.
  - The `verdict` job runs `ci/check-failsafe-reports.sh` (new). The `maven` job uploads its reactor list, read from Maven's "Reactor Build Order" output, and each module's `target/failsafe-reports/`. The script fails when a module in that list holds a `*IT.java` file under `src/test/java` or `src/it/java` and has no `TEST-*.xml` report, or only reports with zero tests. It also fails on an empty reactor list. The `maven` job writes its output to `maven.log` with `tee`. Each module in the list is an artifactId, and the tracked `pom.xml` with that artifactId gives its folder. A module that no tracked POM names fails too.
- [ ] Result: a skipped job is never mistaken for a missing one, and every later P12 module is selected from the PR that adds it. A checks module that runs no Failsafe test fails the required status. Open: waits on CI, and on the owner, who sets `verdict` as the required status of `TLA+`.
- [x] Never executed: none.
- [x] Unit: the per-POM cases pass. A broken variant that deletes the `plugins/TlaPlugin/*` row fails them. The `-pl plugins/ModelValidator -am -amd` gap stays covered: the `,use-assembly` rows (lines 19 and 20 of `ci/check-map.tsv`) keep their cases, because `-am` does not apply to modules that `-amd` adds (exp pl-am-amd). `ci/check-failsafe-reports.sh` fails on three fixtures: an `IT` module with no report folder, a report with `tests="0"`, and an empty reactor list. A broken variant that passes on a missing report folder fails them. Local: `bash ci/test-select-checks.sh` prints `PASS` for each of the 9 tracked POMs and exits 0. With the `plugins/TlaPlugin/*` row deleted, it prints `FAIL plugins/TlaPlugin/pom.xml selects modules=., expected a list with plugins/TlaPlugin` and exits 1. `ci/check-failsafe-reports.sh` exits 1 on each of the three fixtures, and on a reactor module with no tracked POM. It exits 0 on a report with `tests="3"` and exits 2 with no Maven output. The variant with `continue` on a missing report folder exits 0 on that fixture. It also exits 1 on a module whose only `IT` class is under `src/it/java` and that has no report. On the output of `./mvnw -o -B -P checks validate`, the script reads a reactor of 9 modules and exits 1, because `validate` runs no Failsafe and `use-core` and `use-gui` each hold one `IT` class under `src/it/java`.
- [ ] Live: a scratch branch makes `light` fail. The `verdict` job fails, and the PR cannot merge. A Markdown probe shows `verdict` green with `maven` skipped. The Failsafe report check gets its first live module in P12.5. Open: needs the two probe PRs.
- [x] Perf: the `changes` job stays under 20 s. Map baseline: 0.6 s for `select-checks.sh` and 0.3 s for its test. Local: the test takes 0.68 s with the 9 POM cases. CI: the `changes` job took 11 s at PR #98, https://github.com/kapp667/use4llm/actions/runs/48650440417.

### P12.5. Run the USE skill checks as Failsafe tests in a new module

- [x] Depends on: P12.0, P12.4. P12.0 merged as b0c838dc, and P12.4 as e8280c3a.
- [x] Files: `plugins/use-skill-checks/pom.xml` and its test sources (new), `plugins/pom.xml`, `ci/skill-checks.sh` (deleted), `.github/workflows/pr.yml` (the `use-skills` job is deleted), `ci/check-map.tsv`, `ci/select-checks.sh`, `ci/test-select-checks.sh`, `ci/test-check-inputs.sh`, `.claude/skills/verify-use/scripts/prove.sh`, the eight Python checks of the USE skills, the `SKILL.md` of each of the nine USE skills.
- [x] Change: the module `use-skill-checks`, profile `checks`, runs every USE skill check under Failsafe 3.6.1.
  - download-maven-plugin fetches and unpacks USE 7.5.0 with its sha256 (exp use-zip-maven). It replaces the `curl` step of the `use-skills` job.
  - A JUnit 5 `@TestFactory` yields one test per verify-use journey and calls `drive.sh` (exp journeys-testfactory). A failing journey's message holds its diff. Closes issue #85.
  - One test per Python check runs it and maps exit 1 to a failure and any other non-zero status to an error. Each check prints its case count, and the test fails on a count of zero.
  - The `use-skills` rows of `ci/check-map.tsv` target `plugins/use-skill-checks`. The `use-skills` job, its own `mvn -pl use-core,use-gui -am package` call and `ci/skill-checks.sh` are deleted.
  - `UseSkillChecksIT` holds the journeys factory, the control of `prove.sh` (the label journey with one wrong value must fail), and one test per Python check. `Script` runs each script: exit 1 is a `<failure>`, any other non-zero status an `<error>`. A Python check passes only on a `PASS <n>` line with n above zero.
  - The eight Python checks print `missing input: <jar>` and exit 2 without the jar. The label and assert checks exited 1 on a missing jar or USE home before. `prove.sh` exits 2 with the message of `drive.sh` when `drive.sh` cannot run USE. Each `SKILL.md` names `./mvnw` and the refusal.
- [x] Result: a use-core PR runs the USE skill checks in the `maven` job's one `mvn` call. The Failsafe report tells a broken check from a missing input. CI: https://github.com/kapp667/use4llm/actions/runs/48654158017. Local: `./mvnw -o -B -P checks -pl plugins/use-skill-checks -am verify` ran 36 integration tests (27 journeys, the control, 8 Python checks) with 0 failures and 0 errors, exit 0.
- [ ] Never executed: covers the six `len(failures) > 40` branches of the Python checks when the planted fault gives more than 40 failures. The PR records which ones ran. Local, each check run with the jar of the USE 7.5.0 release: `verify-powerset` printed `... 346 more` and `verify-map` printed `... 2488 more`, both exit 1. `verify-constants`, `verify-goto`, `verify-await` and `verify-process` exit 2 before they compare, because the release jar does not read their models. Open: their branches stay unrun until a planted fault gives each more than 40 findings.
- [x] Unit: `ci/test-check-inputs.sh` runs `drive.sh` and each Python check without the USE jar and expects exit 2 and the jar's name. A broken variant of the test class that passes on exit 2 fails a fixture test. Local: `bash ci/test-check-inputs.sh` prints `all 14 scripts refuse a missing jar`, exit 0. It also checks `prove.sh`. `ScriptTest` passes 8 of 8. With `Script` changed to pass on exit 2, `ScriptTest.exitTwoIsAnError` fails, exit 1.
- [ ] Live: a scratch branch with a wrong value in `label/expected.txt` fails the build, and the Failsafe XML shows a `<failure>` whose message holds the diff. A missing USE zip shows an `<error>`. A journeys folder with no journey fails the build with zero cases. The two Failsafe planted faults of "Rules for every P12 PR" fail the build and the `verdict` job. Open: the probe PR waits on CI. Local, each fault reverted after it failed:
  - `-> 7` changed to `-> 8` in `label/expected.txt`: exit 1, one `<failure>` on the label journey, and its message holds `--> 8 : Integer` and `+-> 7 : Integer`.
  - `-Ddownload.plugin.skip=true` with no `target/use`: exit 1, 28 `<error>` entries `missing input: .../use-7.5.0/etc/use.properties` and no `<failure>`.
  - An empty `journeys` folder: exit 1, one `<failure>` `no journey under .../journeys`.
  - Failsafe removed from the module POM: Maven exits 0, and `ci/check-failsafe-reports.sh` exits 1 with `plugins/use-skill-checks has 1 *IT.java files and no target/failsafe-reports/TEST-*.xml report`. With Failsafe, it prints `plugins/use-skill-checks ran 36 integration tests`, exit 0.
- [x] Perf: the `use-skills` work inside the `maven` job. Map baseline: 340 s for `ci/skill-checks.sh` plus 28.6 s for its `mvn` call. Fail above 479 s, which is 1.3 times the 368.6 s baseline. The margin is the run-to-run noise of the serial `maven` job: the job took 1,265 s in run 48695665124 (PR #117) and 1,650 s in run 48703603041 (PR #124), 30% apart. The PR also reruns exp failsafe-forks on Failsafe 3.6.1. That run is the baseline for the forks of P12.12, because the map measured 3.5.2. Local: `UseSkillChecksIT` took 265 s, and the whole `-am verify` 296 s. The `use-skills` job took 356 s at PR #96 (run 48646697395). Exp failsafe-forks on 3.6.1: 4 classes of 3 s took 15 s with one fork and 7 s with `forkCount` 4. CI: `UseSkillChecksIT` took 375.8 s in run https://github.com/kapp667/use4llm/actions/runs/48654158017, 253.5 s in run 48660201309 and 374.1 s in run 48678163086. All three runs are below 479 s.

### P12.6. Compile the TLA+ plugin once

- [x] Depends on: P12.3, P12.5. P12.3 merged as 824b2bbf, and P12.5 as 1ef67a84.
- [x] Files: `plugins/TlaPlugin/pom.xml`, `plugins/TlaPlugin/checks/pom.xml`, `plugins/TlaPlugin/gate.sh`, `.mvn/jvm.config` (new), `ci/test-check-inputs.sh`, the `SKILL.md` of `verify-tla-plugin` and `verify-tla-plugin-model`. Also, as deviations: `plugins/TlaPlugin/src/test/java/org/tzi/use/tla/model/DriftTest.java` (new), `ci/check-failsafe-reports.sh`, `verify-tla-plugin-model/ci.sh`, `planted-routes.sh` and `planted-routes.md` (deleted), and two `use-mode` files that still named `ci/skill-checks.sh`.
- [x] Change: the build steps of `gate.sh` move into the plugin's POM. The module builds a USE home under `target/use-home` from the reactor's `use-core` and `use-gui` jars, because it builds before `use-assembly`. `gate.sh <USE home> <work dir>` keeps Checkstyle and the planted Error Prone and Checkstyle sources. `planted-routes.sh` ran the gate on plugin copies and needed the gate's compile, so it is deleted. Its three routes are the Live faults below. The 327 test classes end in `Test`, so the module sets `failsafe.required`, and `ci/check-failsafe-reports.sh` requires a Failsafe report from each module that sets it or declares Failsafe.
  - maven-compiler-plugin compiles with `-Xlint:all -Werror` and Error Prone 2.41.0, through `annotationProcessorPaths` and the exports in `.mvn/jvm.config`.
  - Surefire runs `DriftTest`, which calls `SelfModelGenerator.run` in-process.
  - Failsafe 3.6.1 runs the 327 JUnit and ArchUnit tests with `classesDirectory` set to `target/classes`. With the default, ArchUnit gets the jar and finds no class.
  - `gate.sh` reads `target/classes` and exits 2 when it is missing. The `clear-shipped-classes`, `unzip-shipped-classes` and `compare-shipped-classes` executions are deleted, because only one compile remains.
  - Line 18 of `plugins/TlaPlugin/pom.xml` sets `<maven.test.skip>true</maven.test.skip>` in `properties` (read). `jar:test-jar` reads that property, so it skips the test-jar that the checks modules depend on. P12.6 deletes the property, so the plugin's tests compile and run under Surefire and Failsafe.
- [x] Result: the TLA+ plugin compiles once, and "What stays unproven" item 4 no longer applies. CI: https://github.com/kapp667/use4llm/actions/runs/48663518602. Local: `./mvnw -o -B -pl plugins/TlaPlugin -am verify -Dtest=DriftTest -Dsurefire.failIfNoSpecifiedTests=false` ran `DriftTest` (1 test) and 327 Failsafe tests with 0 failures, exit 0, in 125 s.
- [x] Never executed: removes `gate.sh:118`, the `||` after the self-model run. The drift step is gone from `gate.sh`.
- [x] Unit: `ci/test-check-inputs.sh` runs `gate.sh` without `target/classes` and expects exit 2. `./mvnw -pl plugins/TlaPlugin -am package` writes the plugin's `-tests.jar`. Local: `bash ci/test-check-inputs.sh` prints `all 15 scripts refuse a missing jar`, exit 0. Its new Failsafe fixture fails on the old `check-failsafe-reports.sh`, exit 1. The verify run above wrote `target/TlaPlugin-tests.jar`.
- [ ] Live: three planted faults each fail the build: a row appended to `components.tsv` fails `DriftTest`, a core-to-shell reference fails ArchUnit rule R2, and `DropsResult.java` fails Error Prone with [CheckReturnValue] (exp tla-module). A Failsafe run with `classesDirectory` removed fails, not passes on zero classes. Open: the probe PR waits on CI. Local results are in the PR body.
- [ ] Perf: the `maven` job's wall time on a TlaPlugin probe. The deleted `javac` steps took 5 to 5.8 s and 2.8 to 3.1 s. Fail when the job is slower than the trunk baseline. Open: waits on CI.

### P12.7. Run the TLA+ plugin skills as Failsafe tests

- [x] Depends on: P12.6. Merged as bda44304.
- [x] Files: `plugins/TlaPlugin/checks/pom.xml` and its test sources (new), `ci/plugin-skills.sh` (deleted), the `ci.sh` of the four `verify-tla-plugin*` skills, `ci/test-check-inputs.sh`, their `SKILL.md`. Three `ci.sh` and three `SKILL.md` change. `verify-tla-plugin-model/ci.sh` reads no plugin jar and already refuses a missing ModelValidator jar, so it and its `SKILL.md` stay unchanged.
- [x] Change: a `@TestFactory` yields one test per `.claude/skills/verify-tla-plugin*/ci.sh` and passes each one its inputs explicitly. A new skill folder still runs with no list to update. `ci/plugin-skills.sh` and its exec execution are deleted. The steps store keeps its `actions/cache` restore.
  - The module's packaging changes from `pom` to `jar`, so Failsafe runs `TlaPluginSkillsIT`. The POM passes the USE home, the shipped plugin jar and `tla2tools.jar` as system properties. Each `ci.sh` gets them and an empty folder under `target/plugin-skills`. A skill folder with no executable `ci.sh` is a failure.
  - `Script` follows the `Script` of `use-skill-checks`. Exit 1 is a `<failure>`, and any other non-zero status is an `<error>`.
  - The `ci.sh` of `verify-tla-plugin`, `verify-tla-plugin-pipeline` and `verify-tla-plugin-steps` exit 2 with `missing input: <path>` when the USE home, the plugin jar or `tla2tools.jar` that they read is absent. Their `SKILL.md` names the refusal and the `./mvnw` command that builds the inputs.
  - The forked JVM inherits `HOME` and `STEPS_STORE`, so the steps check still reads the store that `actions/cache` restores.
- [x] Result: each plugin skill has its own line in the Failsafe report. CI run https://github.com/kapp667/use4llm/actions/runs/48678163086: `TlaPluginSkillsIT` ran 4 tests, one per plugin skill, with 0 failures in 156.1 s. Local, with the steps skill folder moved aside, because its cold run takes about 1,419 s: `./mvnw -o -B -P checks -pl plugins/TlaPlugin/checks -am verify`, with `-Dtest=DriftTest` and `-Dit.test=TlaPluginSkillsIT,DriftTest` to skip the other modules' tests exits 0. The report holds `skills() verify-tla-plugin` (13.6 s), `skills() verify-tla-plugin-model` (20.8 s) and `skills() verify-tla-plugin-pipeline` (21.4 s). `ci/check-failsafe-reports.sh` prints `plugins/TlaPlugin/checks ran 3 integration tests`.
- [x] Never executed: covers `verify-tla-plugin-model/ci.sh:11`, the fourth argument. The `STEPS_STORE` default of `verify-tla-plugin-steps/ci.sh:10` stays for the skill. The factory passes four arguments to every `ci.sh`. In the local run, `verify-tla-plugin-model` wrote its evidence under the fourth argument, `target/plugin-skills/verify-tla-plugin-model/evidence`. The `STEPS_STORE` default is now at line 12.
- [x] Unit: `ci/test-check-inputs.sh` runs each `ci.sh` without the plugin jar and expects exit 2. Local: `bash ci/test-check-inputs.sh` prints `PASS` for `verify-tla-plugin`, `verify-tla-plugin-pipeline` and `verify-tla-plugin-steps`, and `all 22 scripts refuse a missing jar`, exit 0. A glob over `.claude/skills/verify-tla-plugin*/ci.sh` gives the cases, so a new skill is checked with no list to update. `verify-tla-plugin-model` keeps its case on a copy. With the refusal removed from `verify-tla-plugin/ci.sh`, the test prints `FAIL verify-tla-plugin: exit 1` and exits 1.
- [ ] Live: a broken plugin jar from the steps skill's `make-broken-jar.sh` fails the build in the steps test. An empty skills glob fails the factory with zero cases. The two Failsafe planted faults of "Rules for every P12 PR" fail the build and the `verdict` job. Open: the steps test and the `verdict` job wait on the probe PR. Local, each fault reverted after it failed:
  - The `overwrite` jar of `make-broken-jar.sh`, passed as `-Dshipped.jar`, with the steps skill folder moved aside: exit 1, one `<failure>` on `skills() verify-tla-plugin-pipeline`, `FAIL 4 findings in 1 of 24 cases`. The other two skills pass.
  - No `verify-tla-plugin*` folder: exit 1, one `<failure>` `no verify-tla-plugin* skill under .../.claude/skills`.
  - Failsafe removed from the module POM: Maven exits 0, and `ci/check-failsafe-reports.sh` exits 1 with `plugins/TlaPlugin/checks has 1 *IT.java files and no target/failsafe-reports/TEST-*.xml report`.
- [ ] Perf: the plugin-skills time. Map baseline: 98 s for the steps check with a warm store and 1,419 s cold. Fail when a warm run passes 120 s. Open: waits on CI. Local: `TlaPluginSkillsIT` took 55.8 s without the steps skill. CI: `TlaPluginSkillsIT` took 156.1 s in run https://github.com/kapp667/use4llm/actions/runs/48678163086. The log does not show whether the store was warm, so the box stays open.

### P12.8. Run the ModelValidator checks as Failsafe tests

- [x] Depends on: P12.2, P12.5. P12.2 merged as 7fb83657, and P12.5 as 1ef67a84.
- [x] Files: `plugins/ModelValidator/checks/pom.xml` and its test sources (new), `ci/run-journeys.sh` (deleted), `ci/translation-oracle/run.sh`, `.claude/skills/verify-modelvalidator/scripts/judge.sh`, `ci/test-check-inputs.sh`, the `SKILL.md` of `verify-modelvalidator` and `verify-ocl-translation`. By a deviation, the PR also changes `.claude/skills/verify-modelvalidator/scripts/drive.sh`. The Unit box expects it to exit 2 without the distribution, and it exited 1. `judge.sh` needs no change, because its unknown-option arm already exits 2.
- [x] Change: the `journeys` and `translation-oracle` exec executions become Failsafe tests. A `@TestFactory` yields one test per journey and calls `drive.sh`. The translation oracle runs once per corpus. `ci/run-journeys.sh` is deleted. The POM passes `ORACLE_MAX_STATES` explicitly.
  - The module's packaging changes from `pom` to `jar`, so Failsafe runs `ModelValidatorChecksIT`. Its `Script` class follows the `Script` of `use-skill-checks`. Exit 1 is a `<failure>`, and any other non-zero status is an `<error>`.
  - `journeys` runs `setup.sh` once. Then, for each folder of `ci/journeys` that has no `run.sh`, it runs `drive.sh` and `judge.sh`. `xargs` splits `judge.args`, as in `ci/run-journeys.sh`. A folder with no journey is a failure.
  - `translationOracle` runs `ci/translation-oracle/run.sh`. It fails when the `expressions:` or the `states:` count is missing or zero. Failsafe sets `ORACLE_MAX_STATES` to 400.
  - `dependency:copy` copies JUnit 4 for `run.sh`. JUnit 4 stays off the test classpath, where Failsafe would ask for the vintage engine.
  - `run.sh` exits 2 with `missing input: <path>` on a missing USE folder, `use-core` jar, `use-gui` jar, or JUnit jar. It exited 1 on these before. `drive.sh` exits 2 with `missing input: <work>/use/lib/use-gui.jar`.
- [x] Result: each journey and each corpus has its own line in the Failsafe report. Local: `./mvnw -o -B -P checks -pl plugins/ModelValidator,plugins/ModelValidator/checks verify -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false` ran 62 integration tests with 0 failures and 0 errors, exit 0. The report names `translationOracle` and 61 lines `journeys() <journey>`, through `usePhrasedTestCaseMethodName`.
- [x] Never executed: covers `judge.sh:45`, the unknown-option arm, in the unit box. `drive.sh:35`, `judge.sh:94`, `run.sh:54` and `summarize.py:70` stay as check logic or skill defaults.
- [x] Unit: `ci/test-check-inputs.sh` runs `judge.sh --bogus` and expects exit 2, and runs `drive.sh` without the distribution and expects exit 2. Local: `all 16 scripts refuse a missing jar`, exit 0, with `PASS mv-drive` and `PASS mv-judge`. `drive.sh` with its refusal removed fails `mv-drive` with exit 1. `judge.sh` with exit 1 on an unknown option fails `mv-judge`. `run.sh` exits 2 on a missing USE folder, on a folder with no `use-core` jar, and on a missing JUnit jar.
- [ ] Live: a wrong expected verdict in one journey fails the build with a `<failure>`. An empty journeys folder fails with zero cases. The two Failsafe planted faults of "Rules for every P12 PR" fail the build and the `verdict` job. Open: the probe PR waits on CI. Local, each fault reverted after it failed:
  - `--expect UNSAT` in `ci/journeys/176-class-outrange/judge.args`: exit 1, 61 tests, one `<failure>` on `journeys() 176-class-outrange` with `expected: UNSAT; verdict: SAT`.
  - An empty `ci/journeys`: exit 1, one `<failure>` `no journey under .../ci/journeys`.
  - Failsafe removed from the module POM: Maven exits 0, and `ci/check-failsafe-reports.sh` exits 1 with `plugins/ModelValidator/checks has 1 *IT.java files and no target/failsafe-reports/TEST-*.xml report`. With Failsafe, it prints `plugins/ModelValidator/checks ran 62 integration tests`, exit 0.
- [ ] Perf: the ModelValidator checks time inside the `maven` job. Fail when the job is slower than the trunk baseline. Open: waits on CI. Local: `ModelValidatorChecksIT` took 173 s, and the module's `verify` took 177 s. CI: `ModelValidatorChecksIT` took 131.8 s in run https://github.com/kapp667/use4llm/actions/runs/48660201309. The box names no trunk time to compare with, so it stays open.

### P12.9. Run the ModelValidator oracle from Maven on pull requests

- [x] Depends on: P12.8. P12.8 merged as eb7d90aa.
- [x] Files: `plugins/ModelValidator/oracle/pom.xml` and its test sources (new), `plugins/pom.xml`, `.github/workflows/oracle.yml` (deleted), `.github/workflows/full.yml`, `ci/check-map.tsv`, `ci/test-select-checks.sh`, `ci/oracle/run.sh`, `ci/test-check-inputs.sh`, the `SKILL.md` of `verify-modelvalidator`. By the lead's decision, the PR also changes `.github/workflows/pr.yml`, for issue #103 and for `-P checks,oracle`, and `.github/workflows/maven4-compat.yml`, for issue #107.
- [x] Change: the module `modelvalidator-oracle` runs `ci/oracle/bounds-tests/run.sh` at `test`, with no build input. Under profile `oracle`, it runs `ci/oracle/run.sh` and `ci/oracle/compare.sh` once per corpus against the assembled zip. The rows `use-core/*`, `use-gui/*`, `use-assembly/*`, `plugins/ModelValidator/*` and `ci/oracle/*` select it, and so does an unmatched path. `oracle.yml` and the oracle job of `full.yml` are deleted. Closes issue #84.
  - The module is `use-plugin-modelvalidator-oracle` in `plugins/ModelValidator/oracle`, under the profile `checks` of `plugins/pom.xml`. Surefire runs `BoundsTest`, which fails when no case prints `PASS`.
  - The profile `oracle` adds the `use-assembly` zip. `git archive` of af444c47, the commit of tag v7.5.0, writes USE's test models to `target/use-tests`, in place of the download in `oracle.yml`. A checkout without that commit fails the build. `OracleIT` has one test per corpus. It runs `compare.sh` even when `run.sh` failed, and fails when `run.sh` prints no `oracle: <n> models` line or a zero count.
  - The `maven` job of `pr.yml` runs `-P checks,oracle`. A module with `OracleIT` and no Failsafe report fails `verdict`, so a run without the profile cannot pass.
  - The row `ci/oracle/*` also selects `plugins/ModelValidator/checks`, because the `judge.sh` of `verify-modelvalidator` reads `ci/oracle/parse.sh` and `ci/oracle/state.sh`.
  - `run.sh` exits 2 with `missing input: <path>` on a missing USE install dir, `lib/use-gui.jar`, `ModelValidatorPlugin.jar` or corpus dir. It exited 1 on these before, and created its output folder first.
  - Issue #103: `verdict` runs under `if: ${{ !cancelled() }}`. Issue #107: `maven4-compat.yml` caches `~/.m2/repository` under the key prefix `m2-maven4-`.
- [x] Result: a ModelValidator PR runs the oracle before it merges. CI run https://github.com/kapp667/use4llm/actions/runs/48681449886 of PR #113: `OracleIT` ran 2 tests with 0 failures in 671.0 s. Local: `./mvnw -B -P checks,oracle -pl plugins/ModelValidator/oracle verify`, on a reactor installed into a private local repository, ran `BoundsTest` (12 cases pass) and `OracleIT`. `tests` passed on 198 models. `examples` ran 85 models with 0 failures, and failed only on the planted row below. `compare.sh` with the clean `examples.tsv` on that run exits 0.
- [x] Never executed: covers `compare.sh:15` and `compare.sh:16` with the planted fault, and `bounds.sh:32` in the unit box. The planted row printed `-...nocycle01.use default SAT ok`, `+... UNSAT n/a` and `the verdicts ... differ`.
- [x] Unit: `ci/test-check-inputs.sh` runs `bounds.sh` with a bad mode and `run.sh` without the zip, and expects exit 2. `ci/test-select-checks.sh` gains an oracle case and an unknown-path case that expects the oracle. Local: `all 21 scripts refuse a missing jar`, exit 0. `run.sh` with its old exit 1 fails `oracle-run`. `bounds.sh` with exit 1 on a bad mode fails `oracle-bounds`. `ALL SELECT CASES PASS`, exit 0, with a ModelValidator source case and a `ci/oracle/run.sh` case.
- [ ] Live: a probe PR that touches `plugins/ModelValidator/` runs the oracle. A wrong verdict row in `ci/oracle/expected/tests.tsv` fails it. A corpus folder with no model fails it with zero cases. The two Failsafe planted faults of "Rules for every P12 PR" fail the build and the `verdict` job. Open: the probe PR waits on CI. Local, each fault reverted after it failed:
  - A wrong verdict row in `examples.tsv`: exit 1, `OracleIT` 2 tests, 1 `<failure>` on `examples`.
  - `git archive` of a path with no model: exit 1, a `<failure>` on `tests` with `no .use file under .../target/use-tests`.
  - Failsafe removed from the profile: Maven exits 0, and `ci/check-failsafe-reports.sh` exits 1 with `plugins/ModelValidator/oracle has 1 *IT.java files and no target/failsafe-reports/TEST-*.xml report`.
- [x] Perf: the oracle's time. Map baseline: 246 s and 452 s for the two corpora, and 536 s in CI (run 48555149326). Fail above 760 s. CI run https://github.com/kapp667/use4llm/actions/runs/48681449886: `OracleIT` took 671.0 s, and the oracle module 11:14 min, under 760 s. Local: `examples` took 164 s and `tests` 409 s, 573 s for `OracleIT`.

### P12.10. Check the assembled zip in a new module

- [x] Depends on: P12.5. P12.5 merged as 1ef67a84.
- [x] Files: `plugins/assembly-checks/pom.xml` (new), `plugins/pom.xml`, `ci/check-jar-source.sh`, `use-assembly/check-plugins.sh`, `.github/workflows/pr.yml`, `ci/check-map.tsv`, `ci/test-select-checks.sh`, `ci/test-check-inputs.sh`.
- [x] Change: the module `assembly-checks` runs `check-plugins.sh` and `check-jar-source.sh` after `use-assembly`. The two `mvn` calls inside `check-jar-source.sh` and the two steps after `mvn` in the `maven` job are deleted.
  - `assembly-checks`, profile `checks`, depends on `use-assembly` with `<type>pom</type>` and scope `provided`, so it runs after the zip is built, and `-amd` adds it whenever `use-assembly` is selected. `AssemblyChecksIT` runs each script on `use-assembly/target/use-7.5.0-use-bin.zip`. Exit 1 is a `<failure>`, any other non-zero status an `<error>`.
  - `check-jar-source.sh` now takes the zip as its argument and compares each plugin jar in the zip's `lib/plugins` with its module's `target/` jar. Before, it read `use-assembly/target/plugins`, so a jar changed inside the zip passed. The script had no `mvn` call left at the base, so none is deleted.
  - Both scripts exit 2 with `missing input: <path>` when the zip is missing. `check-jar-source.sh` also exits 2 when a module's jar is missing.
  - The rows `plugins/assembly-checks/*` and `ci/check-jar-source.sh` of `ci/check-map.tsv` select the module. `use-assembly/check-plugins.sh` falls under the `use-assembly/*` row.
- [x] Result: the `maven` job makes one `mvn` call. The job's steps hold one `./mvnw` call and no check step after it. CI: https://github.com/kapp667/use4llm/actions/runs/48656033282.
- [x] Never executed: none.
- [x] Unit: `ci/test-check-inputs.sh` runs both scripts without the zip and expects exit 2. Local: `bash ci/test-check-inputs.sh` prints `PASS check-plugins`, `PASS check-jar-source` and `all 16 scripts refuse a missing jar`, exit 0. `bash ci/test-select-checks.sh` prints `ALL SELECT CASES PASS`, exit 0.
- [ ] Live: one byte appended to `TlaPlugin.jar` in the zip fails the build (exp check-jar-source). A zip with no plugin jar fails with zero cases. The two Failsafe planted faults of "Rules for every P12 PR" fail the build and the `verdict` job. Open: the `verdict` job waits on CI. Local, `./mvnw -o -B -P checks -pl plugins/assembly-checks -am verify` ran 2 integration tests, 0 failures, exit 0. Each fault below ran the module alone on a changed zip and was reverted after it failed:
  - One byte appended to `lib/plugins/TlaPlugin.jar` in the zip: exit 1, one `<failure>` from `check-jar-source.sh`, `lib/plugins/TlaPlugin.jar in ... differs from plugins/TlaPlugin/target/TlaPlugin.jar`. `check-plugins.sh` still passes on that zip.
  - Every jar removed from `lib/plugins` in the zip: exit 1, two `<failure>` entries, one per script.
  - No zip: exit 1, two `<error>` entries `missing input: .../use-7.5.0-use-bin.zip` and no `<failure>`.
  - Failsafe removed from the module POM: Maven exits 0, and `ci/check-failsafe-reports.sh` exits 1 with `plugins/assembly-checks has 1 *IT.java files and no target/failsafe-reports/TEST-*.xml report`. With Failsafe, it prints `plugins/assembly-checks ran 2 integration tests`, exit 0.
- [x] Perf: none. Map baseline: 0.1 s for both checks. Local: `AssemblyChecksIT` took 0.18 s.

### P12.11. Make every check write only under its module's `target/`

- [x] Depends on: P12.7, P12.9, P12.10. Done: #110, #113 and #104 are merged on `TLA+`.
- [x] Files: `plugins/**/pom.xml`, `.claude/skills/verify-process/process_check.py`, `ci/journeys/use-home.sh`, `ci/audit-writes.sh` (new), and for issues #105, #112 and #114, `.gitignore`, `ci/check-map.tsv`, `ci/test-select-checks.sh` and `.github/workflows/pr.yml`. `use-home.sh` needed no change: it writes under `MV_CACHE` and `TMPDIR`, which the POM now sets.
- [x] Change: each POM sets `TMPDIR` and `MV_CACHE` under its own `target/` for every check it runs. The shared Surefire and Failsafe values sit once in `plugins/pom.xml`, under `${project.build.directory}`. `process_check.py` removes its `mkdtemp` folder when it ends. Closes issue #86. `ci/audit-writes.sh` runs `mvn -P checks verify` under `strace -f` and lists every file written outside a `target/` folder. The allowed writes are `~/.m2` and the steps store. Done: `plugins/pom.xml` also sets `java.io.tmpdir` and `java.util.prefs.userRoot` in the Surefire and Failsafe `argLine`, and `PYTHONDONTWRITEBYTECODE=1`. The audit also allows the Maven JVM's own temporary files (`/tmp/plexus-java_jpms-`, `/tmp/surefire-`, `/tmp/scatterzipfragment`, `/tmp/<digits>`) and `/tmp/hsperfdata_<user>`, one comment line each: unique names from one process, which no test setting reaches. Local: `./mvnw -o -pl plugins/TlaPlugin verify` under strace (327 tests, BUILD SUCCESS) wrote nothing to `~/.java` or `/tmp`, and the preferences file is under `plugins/TlaPlugin/target/`.
- [x] Result: two fork modules under `plugins/` can build at the same time without writing the same file. Two exceptions stay, each with an issue: the upstream `use-core` and `use-gui` tests write `~/.java` and files in the source tree (#118), and the TLC and generator subprocesses of the TLA+ checks write uniquely named files to `/tmp` (#119).
- [ ] Never executed: none.
- [x] Unit: `ci/audit-writes.sh` on a recorded trace that writes `.ruff_cache` at the root fails. Local: `ci/audit-writes.sh --trace` on a strace of `ruff check` at the root listed 6 paths under `.ruff_cache` and exited 1. A trace with only `target/` and `~/.m2` writes exited 0, and an empty trace exited 2.
- [ ] Live: one run of `ci/audit-writes.sh` on `TLA+` prints no file. Open: under strace the `use-skill-checks` slice ran past 20 minutes locally, so the whole reactor is left to this box. The partial trace held 12,878 writes. `process_check.py` wrote under `plugins/use-skill-checks/target/`. Six paths were outside: `~/.java/.userPrefs` from USE, and two temporary files and a `scatterzipfragment` file in `/tmp` from the Maven JVM, which the Surefire and Failsafe settings do not reach. A scratch branch that writes to `/tmp` from a test fails it. Second local run, online: it passed `use-core`, `use-gui` and the ModelValidator modules and reached `use-plugin-tla-checks` before it was stopped at 968 s. Its trace listed only the paths of #118 and #119. A whole-reactor run that prints no file waits on both issues.
- [x] Perf: none. The audit runs only on demand.

### P12.12. Build the reactor in parallel

- [x] Depends on: P12.11. Merged as 52d68de7 (#117).
- [x] Files: `.github/workflows/pr.yml`, `plugins/ModelValidator/checks/pom.xml`. Only `pr.yml` changed. The Change box says why the POM did not.
- [ ] Change: rejected by Perf and reverted. PR #120 made the `maven` job run `./mvnw -B -T 1C`, with a step that failed on a new plugin not marked thread-safe. PR #124 removed both, because the parallel reactor gave no gain (see Perf). `forkCount` 4 was left out: `ModelValidatorChecksIT` is the one test class of its module, so a second fork gets no work.
- [ ] Result: not reached. Independent modules build at the same time, but on the 4-core runner their tests compete for the CPU: each module runs 2 to 4 times slower, and the wall time does not drop.
- [x] Never executed: none. The unit run takes each branch of the new step.
- [x] Unit: `actionlint` passes. The step fails on a saved log that holds the recorded warning, and passes on one without it. Deviation: the step passes on the warning for the two upstream plugins that the Change box names. Local: `actionlint .github/workflows/pr.yml` exits 0. The step's `run` script, taken from the workflow, exits 0 on the recorded log, which holds the warning for `use-core` and `use-gui` only, and 0 on a log without the warning. It exits 1 on the same log with the warning for `use-plugin-tla`, with `copy-rename-maven-plugin` 1.0 added to `use-core`, and with `build-helper-maven-plugin` 1.6 in place of 1.5. With no `maven.log` it exits 2 on `missing input: maven.log`.
- [ ] Live: not needed after the revert. The `-T 1C` run of #120 passed every check: https://github.com/kapp667/use4llm/actions/runs/48699632165.
- [x] Perf: failed, so the change was reverted. Full-reactor `maven` job, every module selected: 27:31 min with `-T 1C` on the head of #120 (run 48699632165) against 26:57 min serial on the head of #124 (run 48703603041), 2 % apart, within runner noise. Under `-T 1C`, `use-plugin-tla` took 06:25 against 01:35 serial, and `use-skill-checks` 16:11 against 05:56. The serial run of #117 took 20:22 min (run 48695665124), which shows runner speed varies by about 30 % between runs. P13 receives these numbers.

### P12.13. Check the build under Maven 4 in a non-blocking job

- [x] Depends on: P12.0. Merged as b0c838dc.
- [x] Files: `.github/workflows/maven4-compat.yml` (new).
- [x] Change: the `maven4-compat` job downloads Maven 4.0.0-rc-7 and checks its SHA-512 before it unpacks it. It runs `mvn -B verify -Dmaven.plugin.validation=verbose`, then `mvn -B -pl plugins/ModelValidator -am -amd package`. It writes three results to the job summary: the build time, the plugin validation warnings, and whether the second call still leaves `use-plugin-tla` out of the reactor. The job runs on each push to `TLA+` and on `workflow_dispatch`. It is not a required status, and `verdict` does not need it. It changes no POM. The SHA-512 is the one that archive.apache.org publishes, and `sha512sum` of the downloaded archive matches it. The summary step runs after a failed build too. It names each result that it cannot read, and it fails the job when it cannot read the reactor order.
- [x] Result: P13 reads measured Maven 4 results. CI: the first push run on `TLA+` passed, https://github.com/kapp667/use4llm/actions/runs/48650005741.
- [x] Never executed: none.
- [x] Unit: `actionlint` passes. Evidence: `actionlint .github/workflows/maven4-compat.yml` exits 0.
- [ ] Live: one dispatch on `TLA+` writes the three results to the job summary. A wrong SHA-512 on a scratch branch fails the download step. Open: the dispatch needs the workflow on `TLA+`. Local evidence, with each step's `run` script taken from the workflow:
  - The download step with the right SHA-512 exits 0 and puts Maven 4.0.0-rc-7 on the path. With one wrong digit it exits 1 on `computed checksum did NOT match`, and it unpacks nothing.
  - Maven 4.0.0-rc-7 offline: `mvn -o -B -pl plugins/ModelValidator -am -amd validate` exits 0, and its reactor leaves `use-plugin-tla` out. `mvn -o -B package -DskipTests` exits 1, because `plexus-component-annotations` 1.6 is not in the local repository, and Maven Central answers 429 in this container. Before that failure it reports two plugin validation warnings: `merge-maven-plugin` 1.2.0 declares Maven artifacts outside the `provided` scope, and `copy-rename-maven-plugin` 1.0 is a Maven 2.x plugin, which Maven 4 will not support.
  - The summary step on those two logs writes the three results. With `use-plugin-tla` added to the reactor log, it writes `includes use-plugin-tla`. With no log, it names each missing result and exits 1.
- [x] Perf: none. The job blocks no PR.

### P12.14. Make the TLA+ plugin build incremental and idempotent

The owner set this section on 2026-12-10 as the last of P12. The TLA+ plugin is the module under
active development, so the speed and the truth of its inner loop matter most.

- [x] Depends on: P12.12. Done: PR #120.
- [x] Files: see the table of files each PR may touch. The analysis narrows the list before any change. Done: the analysis of PR #122 narrows the list to its change list. This PR, items 3 to 7, touches `plugins/TlaPlugin/pom.xml`, `gate.sh`, `support/Env.java`, `.github/workflows/pr.yml`, `ci/check-outside-maven.py`, `ci/outside-maven.tsv`, `ci/test-check-outside-maven.sh` and the `SKILL.md` of `verify-tla-plugin`. It also touches `DriftTest.java` and `Generated.java`, the two readers of `model/` that item 3 moves to `Env`. `libs.tsv` keeps its Checkstyle row, because the planted Checkstyle step of `gate.sh` still runs that jar. Items 1 and 2 touch `use-core/pom.xml` and four ArchUnit tests in their own lot.
- [x] Analysis: before any change, one agent runs pstack `architect` on the TLA+ plugin build as P12.6, P12.7, P12.11 and P12.12 leave it. It lists the inputs and outputs of each goal that the plugin's modules run. It measures three runs of `./mvnw -P checks -pl plugins/TlaPlugin -am verify`: a rerun with no change, a change to one source file of the plugin, and a change to one input of a check. For each run it names each goal that reruns with unchanged inputs, each output written outside `target/`, and each check input that no POM declares. Its output is a table of goals with their inputs, outputs and measured times, and the change list of this PR. It also measures, in the same full `-P checks verify` build, the wall time of the `maven` job with and without `check-run.py` bound to a phase, so the cost of each check kept out of Maven is its marginal cost inside the build, not the cost of a standalone `mvn` call. It lists every action that CI runs outside Maven, with its input, its reason to stay out, and its measured marginal cost under Maven, and it proposes a check that fails when CI gains a new action outside Maven that this list does not name (owner decision of 2026-12-11). Done: PR #122, `plugins/docs/ci-map/p12-14-analysis.md`.
- [x] Skill: the PR creates `.claude/skills/verify-build/` with pstack `create-verification-skill`, applied to the build instead of an app. Its surface is the Maven reactor and the CI workflows. Its feature map has one file per promise of the build: a change selects only the modules it reaches, a planted failing check fails `verdict`, a check with zero cases fails, a check writes only under its `target/`, a rerun with no change does no work and gives the same result, and every CI action outside Maven is in the list of the analysis. Each feature drives its promise with a planted fault on a scratch branch and names the Maven log line or Failsafe report that proves it. `ci/verification-sync.sh` covers the POMs and the workflows, so a change to them marks the skill STALE, and pstack `maintain-verification-skill` brings it back. CI never runs the skill; the check that refuses an unlisted action outside Maven runs in CI (owner decision of 2026-12-11). Done: `.claude/skills/verify-build/` holds six feature files, `scripts/incremental.sh` and a coverage record that `ci/verification-sync.sh` reads. Shown to fail on 2026-12-11, with the faults planted from `685ff230^`: the POM fault makes `incremental.sh` exit 1 with `FAIL C1 ... compiles=4 nothing-to-compile=0` and `FAIL C3`. The ArchUnit report fault makes it exit 1 with `FAIL C4 ... files outside target/` listing 12 reports. The tree without a fault prints `incremental: ALL PASS`.
- [x] Skill cost: the skill must not become a ceremony that cancels what Maven saves (owner decision of 2026-12-11, pstack Laziness Protocol applied to upkeep). One planted fault per promise, the cheapest that can fail it. A promise that a CI check already proves, such as `verdict` failing on a planted Failsafe fault, cites that check and is not driven again by hand. Upkeep runs only when `ci/verification-sync.sh` marks the skill STALE, and then drives only the promises whose covered files changed. No calendar run, and no full pass when no covered file changed. The feature map stays at one short file per promise. Done: each of the six feature files plants one fault or cites one CI check, and the longest is 42 lines. Four promises cite the CI check that proves them and the skill drives only the two others. The skill says it runs only on `STALE verify-build`, and `bash ci/verification-sync.sh` prints `IN SYNC verify-build`.
- [ ] Change: from the analysis. Each goal of the plugin's build skips its work when its inputs did not change, and a rerun gives the same outputs. The PR uses standard Maven means only: the compiler's incremental build, the up-to-date checks of each plugin, and checks bound to lifecycle phases. It adds no hand-written cache and uses no Maven 4 feature. A check is never skipped because its inputs look unchanged unless a POM declares every input of that check. Open: waits on the use-core lot (items 1 and 2). This PR: the plugin's POM passes `tla.plan`, `tla.handover` and `tla.model` to Surefire and Failsafe, and `Env` refuses a test run without them. Failsafe runs two JVMs, each with its own `tla.work`. Measured with `./mvnw -B -pl plugins/TlaPlugin verify`, Failsafe took 117.5 s and 122.8 s with one JVM, and 89.2 s and 90.5 s with two. `maven-checkstyle-plugin` 3.6.0 with Checkstyle 10.21.1 checks the main sources at `verify`, and `gate.sh` no longer does. `ci/check-outside-maven.py` runs in the `light` job.
- [ ] Result: a change to one file of the plugin rebuilds and rechecks only what that file reaches. A rerun with no change gives the same result. No check is skipped in silence. Open: waits on the use-core lot (items 1 and 2).
- [x] Never executed: from the analysis. Done: finding 3 of the analysis. The Perf command with `-am` never built `TlaPlugin/checks`, so `gate.sh` and `TlaPluginSkillsIT` never ran in it. The Perf box now runs `-am -amd`, as the `maven` job does. `./mvnw -o -B -P checks -pl plugins/TlaPlugin -am -amd validate` lists `use-plugin-tla-checks` in its reactor summary and exits 0.
- [ ] Unit: each new skip has a planted fault. A change to an input that the skip must see reruns the goal. Open: waits on the use-core lot (items 1 and 2). No skip lands before them.
- [ ] Live: a probe PR that changes one file of the plugin's core runs only the modules that file reaches. A planted failing check still fails `verdict`. Open: waits on the use-core lot (items 1 and 2).
- [ ] Perf: the three runs of the analysis, with `./mvnw -P checks -pl plugins/TlaPlugin -am -amd verify`, before and after. Fail when the no-change rerun or the one-file change is not faster than its baseline. Before, from the analysis, with `-am` on 4 cores: cold 191.4 s, no change 186.1 s and 181.6 s, one core file 184.0 s and 168.5 s, one check input 179.4 s and 177.2 s. Open: the after numbers measured on 2026-12-11 are not usable. Three other builds shared the 4-core machine, load average 9 to 11. Measure on an idle runner.

### P12, all PRs

- [ ] Result: a PR runs the checks that its changed modules reach through one `mvn` call per job. Each check reports its cases through Failsafe, and the push and nightly runs run every check.
- [ ] Not in P12: the 40 never-executed decisions of the hooks, `ci/hygiene.sh`, `ci/check-role-split.sh` and `selftest.sh`. Their input is a git range, so they stay in the `light` job. The `libs.tsv` sha256 pins and `check-run.py` at `validate` also stay out: the experiments worked, but `check-run.py` took 25 s under Maven against 5.4 s in `light`. P12.14 measures that cost again inside a full build, because the 25 s may be the start of a standalone `mvn` call.
- [ ] Hand-off to P13: the `maven` job's wall time per probe class, the in-house caching left, which is the chunk digests of `steps_check.py`, and the `maven4-compat` results of P12.13.

## P13. Decide whether the fork moves its build to Bazel

P13 decides whether Bazel gives the fork three guarantees that Maven cannot give: declared
inputs, hermeticity, and a granularity finer than the module. The owner decides the migration
and where each gate runs. P13 gives the evidence and a recommendation.

Owner decisions of 2026-12-11, logged in `prototypes/use-to-tla/tla-protocol-log.tsv`:

- The time of a PR is not a criterion and has no threshold. Time follows from how well the build
  is orchestrated. A gate too heavy for the PR level moves to a nightly or weekly run by an
  explicit owner decision. A gate is never cut, skipped or cached to meet a number.
- Maven is not measured again. Maven 3.10 and Maven 4 cannot guarantee declared inputs,
  hermeticity, or a granularity finer than the module. The evidence is the CI-map findings below.
- The experiments that judge the prototype run once and are kept as evidence. They never enter CI.

- [x] Depends on: P12 closed, and the owner's go (given on 2026-12-11).
- [ ] Files: the prototype lives on its own branch, `claude/p13-bazel-proto-*`, which is never
  merged. Its draft PR to `TLA+` is titled "do not merge" and is closed, not merged, once the
  P13 result PR merges. The branch stays. The P13 result PR changes only this section, the
  protocol log and `RESUME.md`.
- [x] Maven evidence, from the CI map (`plugins/docs/ci-map/findings.md`):
  - The Maven build cache extension keys a module on the input globs of its configuration. A
    check input that no glob names is skipped in silence, so the cache cannot prove its inputs
    complete.
  - gitflow-incremental-builder 4.5.4 skips the root aggregator when no root file changed.
  - Maven start-up is not the cost: 1.15 s, and about 90 ms for one more exec execution.
  - The smallest unit Maven rebuilds is the module. `ci/select-checks.sh` and
    `ci/check-map.tsv` select checks by hand, and a file that no row names selects every check.
- [x] Prototype: the TLA+ plugin and its steps check, built with Bazel from source. `use-core`,
  with its ANTLR generation, and `use-gui` are built only as far as the plugin needs them. The
  grammar sources of USE do not change: each of the six grammars declares the `.gpart` parts
  it concatenates. The local JDK 21 is the Java runtime. The environment allows
  `releases.bazel.build`, `bcr.bazel.build` and `mirror.bazel.build`.
- [x] Experiments, each run once, with the full output kept on the prototype branch:
  1. Hermeticity. A target that reads an undeclared input fails, and passes once the input is
     declared. The run names the sandbox strategy and says whether a read through an absolute
     path into the source tree is caught.
  2. Minimality. A change outside the slice reruns no action and no test in it.
  3. Correctness. After a planted fault in a covered source, an incremental build gives the
     same verdict as a full build from an empty output base and cache. The same holds for the
     passing state.
  4. Reproducibility. Two builds from two empty output bases give byte-identical jars.
- [x] Cost of the migration, measured on the prototype: each Bazel file with its line count,
  written by hand or generated; the ANTLR generation; the TLC runs of one steps check and how
  Bazel caches them; the wall time of a cold, a no-op and an incremental build; the time spent.
  Then an estimate, item by item, of what a migration of the whole repository needs.
- [ ] Conversion path: no maintained tool converts a `pom.xml` into `BUILD` files, as far as
  the plan knows. The usual path is `rules_jvm_external` for the Maven dependencies, the Gazelle
  Java extension for the `BUILD` files, and custom rules for the ANTLR generation, the TLC runs
  and the USE shell runs.
- [ ] Risks the prototype must show or rule out:
  - A non-deterministic output, such as a timestamp, prevents cache hits. A cached flaky pass
    hides the next failure.
  - Tool versions are inputs. The JDK, `tla2tools.jar` and the USE jars must be in each key.
  - Upstream stays on Maven. A cherry-picked commit that changes a `pom.xml` must be translated
    into `MODULE.bazel` or a `BUILD` file.
- [x] Result: a recommendation, migrate or abandon, from the four experiments and the cost.
  If the owner chooses to migrate, the whole build moves in one wave and every `pom.xml` is
  deleted. The repository never keeps two build systems.
- [x] Gate placement: a proposal, for each gate, of the level where it runs: PR, nightly or
  weekly. The owner decides.
- [ ] Unit: the owner's decisions on the migration and on gate placement, each with a log row.

### P13 result (2026-12-11)

The prototype is on the branch `claude/p13-bazel-proto-1796995065`, shown by draft PR #149,
marked "do not merge". Bazel 8.4.2 builds `use-core` with its ANTLR parsers, `use-gui` and the
TLA+ plugin from source, with one target per plugin package. Each result below comes from one run,
kept in `prototypes/p13-bazel/evidence/` on that branch.

| Experiment | Result | Evidence |
| --- | --- | --- |
| 1. An undeclared input fails | Partial. Under `linux-sandbox`, a read by a relative path fails: the steps test without `use-home.sh` in its data stops with `FileNotFoundError`, and passes once it is declared. A read through an absolute path into the source tree passes. Blocking the source tree breaks the test runner, and the hermetic sandbox does not start the test runner | `exp1-undeclared-input.txt` |
| 2. A change outside the slice reruns nothing | Holds. A ModelValidator source and `README.md` change: `Executed 0 out of 3 tests`. A comment in `TlcRunner.java` gives identical class files, and no test reruns. A real change reruns only its dependents | `exp2-change-outside.txt` |
| 3. Incremental and full builds agree | Holds. With a planted fault in `Emitter.java`, both give `FAIL 240 findings in 20 bodies`. Without it, both give `PASS 240 cases` | `exp3-incremental-vs-full.txt` |
| 4. Two builds give identical jars | Holds. The plugin, `use-core` and `use-gui` jars are byte-identical from two empty output bases, on one machine | `exp4-reproducible-jars.txt` |

Cost, from `prototypes/p13-bazel/COST.md`:

- 348 hand-written lines of Bazel files, no `.bzl` file. Generated: `maven_install.json`
  (1,507 lines, by `rules_jvm_external`) and `MODULE.bazel.lock` (387 lines).
- ANTLR: six genrules that concatenate the declared `.gpart` parts of each grammar, and one
  genrule that runs ANTLR 3.5.3. 50 lines, no third-party rule set.
- TLC: one steps check of 20 bodies starts 45 TLC JVMs. Bazel caches the check as one test
  action, so the 45 runs rerun together or not at all.
- Wall time, one run each: a cold build of the three jars takes about 60 s, a no-op 0.2 s, a
  plugin change with the steps test 22.9 s.
- Left for a whole-repository migration, inferred at 10 to 15 days of work: the other tests and
  checks, an Error Prone 2.41.0 toolchain, the JPMS checks that `module-info.java` gives today,
  ModelValidator and the other plugins, the assembly, one action per steps chunk, a hermetic
  Python and JDK for test runs, CI with a disk cache, and a parity run against Maven.
- Gaps the prototype left open: compilation ran on a remote JDK 25 from `mirror.bazel.build`
  with `--java_language_version=21`; Lombok runs without Turbine; eight unused GUI dependencies
  are left out of `use-gui`; the steps check ran on 20 of its 279 bodies.

Recommendation: migrate, in one wave, after two prototype steps that each end in a check.

1. Close the absolute-path gap, so that a forgotten input fails in every case. Without it,
   Bazel keeps the silent failure that P13 exists to remove. The check: experiment 1b fails.
2. Split the steps check into one action per chunk, so that Bazel caches its TLC runs. Without
   it, the costliest check gains nothing over today's chunk store. The check: a change to one
   body reruns only its chunk.

Bazel gave what Maven cannot: granularity per package, a cutoff on identical class files,
incremental verdicts equal to full ones, and reproducible jars. If either step fails, abandon
and keep Maven. The repository never keeps two build systems.

Both prototype steps passed. The owner chose to run them before deciding. Their commits are on
the prototype branch, and their outputs are in `prototypes/p13-bazel/evidence/step-a-*.txt` and
`step-b-*.txt`.

| Step | Result | Evidence |
| --- | --- | --- |
| 1. Close the absolute-path gap | Passed. Under `--experimental_use_hermetic_linux_sandbox`, with `/usr`, `/bin`, `/lib`, `/lib64`, `/etc` and `/proc` mounted and Javac and Turbine run in the sandbox, an undeclared source file and an undeclared output of another target both give `READ FAILED`. The steps test fails without `use-home.sh` declared and gives `PASS 240 cases` with it. The configuration is four lines of `.bazelrc` | `STEP-A.md`, `step-a-hermetic-sandbox.txt` |
| 2. One action per chunk | Passed, on 4 chunks of 20 bodies. Each chunk has a USE action and a TLC action. A plugin change that leaves every generated spec identical reruns the USE actions and no TLC action. A fault that changes only the chunks with an `if` reruns TLC for 3 chunks of 4. Removing the fault serves every TLC action from the cache. The verdicts equal the whole-test run: `PASS 1824 cases`, and `FAIL 1824 findings in 80 bodies` with the fault | `STEP-B.md`, `step-b-chunks.txt` |

Cost of the two steps, measured: the steps test runs in about the same time under the hermetic
sandbox (31.9 s against 31.2 s over 4 runs, with a 7 s spread), and a cold build of these
targets goes from about 52 to 66 s to about 96 to 98 s. Step B changes 91 lines of
`steps_check.py` and adds 73 lines of BUILD and shell, with no store and no digest of its own.

Conditions a migration must meet, from the two steps:

- CI keeps a disk or remote cache between runs. Without one, a reverted change reruns TLC.
- `java` and `python3` come from Bazel toolchains, so that a JDK or Python update changes the
  action keys. Today the actions use the host's tools, and the mounted system folders stay
  readable.
- A check fails when the chunk targets do not cover every body of the scope. `CHUNKS` is a
  constant written by hand.
- `--experimental_use_hermetic_linux_sandbox` is still experimental in Bazel 8.4.2 and needs
  `/proc` mounted by hand. It exists only on Linux, so CI on Linux is where the guarantee holds.

The recommendation stands: migrate the whole build in one wave, with these conditions as
checks of the migration.

Proposed gate placement, for the owner to decide. The PR level keeps every gate on what the
change affects. Only runs over a full scope or without any cache move.

| Gate | Proposed level |
| --- | --- |
| Hygiene, role split, lints, hooks, links, skill sync (`light`) | PR |
| Build, unit tests, ArchUnit, `javac -Werror`, Checkstyle of the affected targets | PR |
| Verify skills and the steps check on the affected targets, cached on their declared inputs | PR |
| The steps check over its 279 bodies, the ModelValidator oracle on both corpora, and every verify skill, without cache | Nightly |
| Two cold builds from empty caches with a jar comparison, the upstream intake, and `maven4-compat` while Maven stays | Weekly |


## Archive branches and PRs

These rules hold for every PR above, and P11 checks them.

- Never delete, force-push, rebase or reset `claude/brave-gauss-m0bmj8` in either repository.
- Never close or merge PR #43 of use4llm-plugins or PR #3 of use4llm.
- The import takes only plugins `TLA+`, after P1. It never takes the plugins' archive branch.
- use4llm-plugins is archived, never deleted. Its releases stay downloadable.
- The showcase PRs #188 of use4llm-plugins and #26 of use4llm, both from `TLA+` to `develop`, stay as they are. #26 will show the import.

## What stays unproven

The owner forbids a prototype at the scale of the implementation, so these points are not proved.
The PR named in each item proves it, or its failing box stops that PR.

1. The ModelValidator's journeys, translation oracle and nightly oracle give the same verdicts on
   the fork's distribution as on USE 7.5.0 (P6). Only the build and the 4078 JUnit tests were run
   against the fork's jars.
2. The TLA+ plugin's gate and skills pass on the assembled distribution instead of the USE 7.5.0
   release with the fork's jars laid over it (P6).
3. Maven bundles the ModelValidator's `trunk/lib` jars into a jar with the same entry list as
   `ci/build-and-test.sh` gives, with no file added under `trunk/` (P5).
4. `javac` run by Maven and by `gate.sh` gives byte-identical classes for the TLA+ plugin (P6).
   P12.6 removes the question: `gate.sh` stops compiling and reads the reactor's classes.
5. The steps check's digest store survives the path change of P4. Otherwise the first run judges
   all 14 chunks, about 15 to 30 minutes.
6. A cherry-pick of an upstream version bump applies without a conflict next to the one
   `<module>` line in the root `pom.xml`. This is inferred, because the hunks do not touch. The
   first intake of a bump shows it.
7. Upstream cherry-picks stay clean after the owner deletes CLI features. A cherry-pick that
   changes a deleted file conflicts, and the P9 issue shows how often that happens.
8. A PR opened with the workflow's own token starts no workflow run, and an archived repository
   still serves its release assets. Both are from memory, and P9 and P11 check them live.
9. `git log --follow` crosses both moves, at P3 and at P4. It crossed the P3 move in the
   throwaway run. The second move is inferred.

10. Error Prone needs the exports of `.mvn/jvm.config` (exp tla-module). An upstream commit that
    adds its own `.mvn/jvm.config` conflicts with P12.6. This is inferred, and the intake shows it.
11. Failsafe sharding with `forkCount` 4 was measured on four synthetic 3 s classes, not on the
    translation oracle (P12.12).
12. The steps store of `verify-tla-plugin-steps` keeps its hits when Failsafe runs `ci.sh` from a
    fork's working folder (P12.7).
13. The decisions of `tla-ci.sh` after unit u2 were not traced. The coverage rerun stopped there
    for budget.

## Bugs found and not fixed by this plan

- use4llm `TLA+` holds older copies of 4 shared files, so `ci/check-shared.sh` exits 1 against plugins `TLA+` (measured). The `shared` job fails on its next run. P2 removes the check.
- Plugins `TLA+` lacks 4 commits of plugins `develop`, against the protocol rule that `TLA+` takes `develop` by a merge (measured). P1 merges them.
- The ModelValidator jar that use4llm ships is built against the USE 7.5.0 release, not against the fork (read in `ci.yml`). A fork change to USE's internal API is never compiled against it. P5 closes this.
- `ci.yml` of use4llm-plugins runs only on PRs to `develop`, so no `TLA+` PR runs the ModelValidator's build, JUnit suite or journeys (read). P4 closes this.
- use4llm-plugins carries 1,206 commits, 500 of them from the upstream SVN repository `use_plugins` between 2011 and 2021, imported with `git-svn` (measured). So its roots are not only the owner's commits of 2026-11-25. No live upstream git repository was found for the plugins.
- Maven Central answered `429 Too Many Requests` to `maven-failsafe-plugin` twice, on PR runs before P8 (measured). The inferred cause is that `TLA+` had no Maven cache, because a PR's cache stays with its PR. The push run of P8 on `TLA+` restored the `m2-Linux-` cache. Watch the next failures.
- The privacy guard's model read the local path of a PR body file as published text and refused clean posts (measured). PR #79 fixed it in the repository. The guard copy that the cloud environment installs runs the old code until its setup script changes.
- `github.token` cannot push a cherry-pick that changes `.github/workflows/`, and the `pick` job opens its PR only when the setting "Allow GitHub Actions to create and approve pull requests" is on (PR #73).
- `upstream-watch.yml` already lists upstream commits weekly by date, and overlaps the intake's listing (PR #73).
- `ci/check-role-split.sh` skips a commit whose cherry-pick line names any upstream ancestor, even when its diff does not match that commit. Issue #76.
- actionlint reports SC2155 at `tla.yml` line 76 (PR #74).
- `ci.yml`, `maven.yml` and `tla.yml` are dispatch-only copies of `pr.yml` jobs, and `metrics-collection.yml` never runs. Pushes no longer upload the `maven.yml` artifacts: the package zip, the build log and the ArchUnit reports (PR #78).
- `-pl X -am -amd` leaves out the upstream modules of a module that `-amd` adds (exp pl-am-amd). `-pl plugins/ModelValidator -am -amd package` fails in `use-assembly`, because `use-plugin-tla` is not in the reactor. The `,use-assembly` rows of `ci/check-map.tsv` work around it, and P12.4 guards them.
- Maven exits 1 whatever status a script exits with (exp faithful). P12.5 moves the failure and error distinction into the Failsafe report.
- download-maven-plugin under `-o` reports a wrong sha256 as "No file in cache", and the `tla2tools` download passes offline only from its cache (exp download-cache, exp use-zip-maven).
- The Maven build cache extension keys a module only on the input globs of its configuration. With version 1.2.0 and its default configuration, it skipped a check in a `pom` module whose input changed (exp build-cache). The plan does not adopt it.
- Some modules leave a plugin unpinned: `maven-assembly-plugin` in `use-gui`, and the compiler plugin in `use-gui`, `plugins/ModelValidator` and `plugins/TlaPlugin` (read). An unpinned plugin takes the Super POM default, which changes between Maven versions. P12.0 pins the plugins of the fork modules. Lot D1 (issue #88) pins the upstream modules' lifecycle plugins in the root `pom.xml` and runs the Enforcer's `requirePluginVersions` and `bannedPlugins` rules in every module. P12.14 changed the grammar merge of `use-core/pom.xml`. Lot D2 changed it again, with a content compare, and set the `argLine` of `use-core` and `use-gui`, so that test JVMs write their preferences under `target/` (issues #118 and #126).
- Bash running as root ignores `PS4` from the environment, so `bash -x` traces carry no source line. `plugins/docs/ci-map/cov/bashenv.sh` works around it.
- repo1.maven.org answered 429 for `junit-platform-console-standalone-1.11.4.jar`, to both Maven and curl (exp libs-sha256).
