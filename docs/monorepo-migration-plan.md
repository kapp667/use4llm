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
- A weekly job opens a pull request that merges `upstream/main`.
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
| P9 | use4llm | Weekly merge of `upstream/main` | P6 | yes |
| P10 | use4llm | Branch rules, guards and agent documents for one repository | P4 | yes |
| P11 | both | Freeze use4llm-plugins | P7, P8, P9, P10 | yes |

P3 is the one-way door. Once it merges into `TLA+`, only a revert undoes it, and the imported
history stays. P9 lets a bot open PRs to the trunk. P10 changes the rules that agents follow.
P11 needs the owner, who alone can archive a repository.

## Dependency graph

```
P1 ──┐
     ├── P3 ── P4 ──┬── P5 ── P6 ──┬── P7 ──┐
P2 ──┘              │              ├── P8 ──┼── P11
                    │              └── P9 ──┤
                    └── P10 ────────────────┘
```

- P1 and P2 are independent and branch from their own `origin/TLA+`.
- P7, P8 and P9 are independent of each other. Each branches from `origin/TLA+` after P6 lands.
- P10 can run in parallel with P5 to P9, because it edits only the files listed for it.
- From the start of P3 to the merge of P4, no other PR lands on either `TLA+`. This is the
  migration freeze. In that window the plugins' workflows and hooks sit under `plugins/`, where
  GitHub and Claude Code do not read them. The window is planned and ends with P4.

### Files each PR may touch

| PR | Files |
| --- | --- |
| P1 | the merge commit only. It adds `.github/workflows/pin-release.yml` |
| P2 | `.github/workflows/maven.yml`, `ci/check-shared.sh` (deleted), `ci/shared-files.txt` (deleted) |
| P3 | `plugins/**` (imported), `ci/imported-plugins-tip` (new), `ci/check-role-split.sh`, `ci/hygiene.sh`, `prototypes/use-to-tla/githooks/pre-push` |
| P4 | moves from `plugins/.claude/`, `plugins/ci/`, `plugins/.github/workflows/`, `plugins/prototypes/`, `plugins/p2p/`, `plugins/CLAUDE.md` to the root, the collision files listed in P4, and the 36 live files that name a plugin source path |
| P5 | `pom.xml` (one `<module>` line), `plugins/pom.xml`, `plugins/ModelValidator/pom.xml`, `plugins/TlaPlugin/pom.xml` (all new), `use-assembly/pom.xml`, `use-assembly/src/assembly/assembly.xml`, `use-assembly/check-plugins.sh`, `.github/workflows/maven.yml`, `.github/workflows/ci.yml`, `.github/workflows/pin-release.yml` (deleted), `ci/build-and-test.sh`, `ci/journeys/9-ship-fork-plugin/run.sh`, `ci/journeys/run-all.sh`, `README.md`, `ci/check-jar-source.sh` (new) |
| P6 | `plugins/ModelValidator/checks/pom.xml`, `plugins/TlaPlugin/checks/pom.xml` (new), `plugins/pom.xml`, `.github/workflows/ci.yml`, `.github/workflows/tla.yml`, `.github/workflows/oracle.yml`, `ci/oracle/expected/*.tsv` and journey judges only where P6 records a reason, `prototypes/use-to-tla/ci/tla-ci.sh` |
| P7 | `.github/workflows/pr.yml` (new, replaces the `pull_request` triggers of the other workflows), `ci/check-map.tsv`, `ci/select-checks.sh`, `ci/test-select-checks.sh` (new) |
| P8 | `.github/workflows/full.yml` (new), the `schedule` and `push` triggers of `.github/workflows/oracle.yml`, `ci.yml`, `tla.yml` and `maven.yml` |
| P9 | `.github/workflows/upstream-merge.yml` (new), `ci/tla-base-check.sh`, `ci/test-tla-base-check.sh` (new) |
| P10 | the files listed in P10. The environment setup script changes outside the repository |
| P11 | in use4llm-plugins, `README.md` on `TLA+`. Repository settings are the owner's |

## Decisions this plan takes

Each decision names its evidence. "Measured" means a run made for this plan or by the lead in
the same session. "Read" names the file.

1. **Import by a move commit and a merge, not by `git subtree add`.** Both give the same tree and
   the same `git blame`. Only the move commit lets `git log --follow` reach the history from
   before the import (measured, see "Throwaway runs").
2. **Plugin source folders go under `plugins/`. Repository-level folders go to the root.** The
   brief asks for a subdirectory, and it keeps the boundary between USE and the plugins visible
   to the check map and to upstream merges. Moving `prototypes/` and `p2p/` to the root keeps
   every path that use-mode, the protocol and the unit records cite. The cost is 36 live files
   that name a plugin source path, such as `ModelValidator/trunk/` or `TlaPlugin/` (measured with
   `git grep`, records under `units/` and `evidence/` excluded). The alternative, every plugin
   folder at the root, needs no path edits but gives 12 add/add conflicts in the import merge and
   ten more top-level folders.
3. **The root `pom.xml` gains one line, `<module>plugins</module>`.** `plugins/pom.xml` aggregates
   the plugin modules. Each plugin module takes `org.tzi.use:use` as its parent, so it inherits
   the version, 7.5.0 today, and moves in lockstep with USE. No new POM becomes the parent of
   USE's own POMs. A plain `mvn verify` at the root, which upstream's `release.yml` runs on a
   version tag, then builds the whole product. The lead proved an aggregator above use4llm.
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
7. **Selection by the Maven graph, with one table for the paths outside it.** `-pl <changed
   modules> -amd` selects every module that depends on a changed one, so a use-core change
   selects both plugins and their checks with no extra rule. `ci/check-map.tsv` maps the other
   paths, such as `.claude/skills/verify-tla-plugin*/`, to a module or to a script check. A path
   that no row matches selects every check. The plan does not use the Maven Build Cache Extension.
   The steps check already keeps its own digest store, and a second cache is a second thing to trust.
8. **The upstream merge PR targets the trunk, `TLA+`.** It must run the plugin checks, and only
   the trunk has the plugins. `ci/tla-base-check.sh` refuses such a merge today (measured), so P9
   adds an exemption for a merge whose second parent is in `upstream/main`. PR targets are an
   owner guard, so the owner's go on this plan is the owner's word on this target.
9. **`latest-develop` and the `v7.5.0-pin.1` releases are not deleted.** They stop being
   updated. Deletion is the owner's decision.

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

- [ ] Depends on: P3.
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
- [ ] Result: every job of both repositories' workflows runs in the monorepo and prints the pass line it printed at the import tips.
- [ ] Unit: `ci/plugin-skill-sync.sh` and `ci/verification-sync.sh` print `IN SYNC` for every skill. `bash .claude/hooks/test-*.sh` all pass.
- [ ] Live: the PR shows these pass lines: `ALL TLA CHECKS PASS` (`tla` job), `claims live=14 pending=62 failed=0 surviving-mutants=0` and every plugin skill `PASS` (`tla-plugin`), `OK (4078 tests)` and the journeys (`build-and-test`), `ALL SKILL CHECKS PASS` (`skill-checks`), and the Maven build.
- [ ] Live: a Claude Code session started in a fresh clone lists the plugin skills and use4llm's skills at the root, and its PreToolUse hook refuses a `gh api` PR to `develop`.
- [ ] Perf: per job, against the last green runs at the import tips: `tla` 1,225 s, `tla-plugin` 326 s, `skill-checks` 303 s, `build` 102 s. Fail when a job takes more than 1.2 times its baseline. Expect the first `tla-plugin` run to judge all 14 chunks, because its digest store may not survive the path change. Rerun once before you judge the number.

## P5. One Maven build, with the assembly fed by the reactor

- [ ] Depends on: P4.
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
  - `ci/build-and-test.sh` loses the Filmstrip build. The journeys that fetch the `latest-develop` jar take the reactor jar.
  - `ci/check-jar-source.sh` (new) checks that each jar in `use-assembly/target/plugins` is byte-identical to its module's `target/` jar.
- [ ] Result: `mvn -B verify` at the root builds the distribution with both bundled plugins compiled from this commit. No build step downloads a plugin.
- [ ] Unit: the entry list of the reactor's `ModelValidatorPlugin.jar` equals the entry list of the jar that `ci/build-and-test.sh --build-only` builds from the same commit against the reactor's USE jars.
- [ ] Unit: surefire runs the ModelValidator suite and prints 4078 tests, 0 failures.
- [ ] Live: after one online build fills the local repository, `mvn -o -B verify` passes, and `ci/check-jar-source.sh` passes. A broken variant that restores the download URL in `use-assembly/pom.xml` fails `ci/check-jar-source.sh`. Record both runs.
- [ ] Live: unzip `use-assembly/target/use-7.5.0-use-bin.zip`, start `bin/use -nogui`, and see both plugins load with no error. `use-assembly/check-plugins.sh` prints its `OK` line.
- [ ] Live: a broken variant renames a public method of use-core that the ModelValidator calls. `mvn -B verify` must fail in the ModelValidator module.
- [ ] Perf: the `build` job, baseline 102 s (run 48130348402). Local runs add 98 s for the ModelValidator suite. Fail above 300 s.

## P6. Plugin integration checks on the assembled distribution

- [ ] Depends on: P5.
- [ ] Files: the P6 row of "Files each PR may touch".
- [ ] Change: `plugins/ModelValidator/checks` and `plugins/TlaPlugin/checks` depend on the `use-assembly` zip, unpack it with `maven-dependency-plugin:unpack`, and run with `exec-maven-plugin` at `integration-test`: the translation oracle and the journeys for the ModelValidator, and `gate.sh` and `ci/plugin-skills.sh` for the TLA+ plugin. They load only under the profile `checks`. The TLA+ checks module also compares the gate's classes with the shipped `TlaPlugin.jar`, byte for byte. The workflows call `mvn -B -P checks verify` and stop downloading the USE 7.5.0 release for these checks. `tla2tools.jar` stays pinned by sha256 to the release in use4llm-plugins.
- [ ] Result: every plugin check judges the distribution that the build ships.
- [ ] Unit: the gate's claims line and every plugin skill `PASS` on the assembled home.
- [ ] Unit: the ModelValidator journeys give their expected verdicts, and the translation oracle reports no finding. Each difference from the run on USE 7.5.0 gets a line in the PR. That line names either the fork change that explains it, with the updated expectation, or an issue. Per the owner's rule of 2026-12-09, a ModelValidator failure is an issue, never a change to its code.
- [ ] Live: a broken variant that changes the output of a USE shell command a journey judges makes `mvn -P checks verify` fail in the ModelValidator checks module.
- [ ] Live: a broken variant that ships a `TlaPlugin.jar` built from other sources fails the byte comparison.
- [ ] Perf: a full `mvn -P checks verify` in CI against the sum of today's jobs it replaces (`build-and-test`, `tla-plugin` 326 s, `build` 102 s). Fail when it takes more than 1.2 times that sum.

## P7. PR checks selected by the diff

- [ ] Depends on: P6.
- [ ] Files: `.github/workflows/pr.yml` (new), `ci/check-map.tsv`, `ci/select-checks.sh`, `ci/test-select-checks.sh` (new). The other workflows lose their `pull_request` trigger.
- [ ] Change: the data shape comes first. `ci/check-map.tsv` has one row per path pattern, with two columns: a glob and a target, which is a Maven module or a script check (`use-skills`, `tla-prototype`, `light`). The first matching row decides. A path with no matching row selects every check. `ci/select-checks.sh <base> <head>` maps each changed file to its nearest folder with a `pom.xml`, else to its row. It prints the Maven `-pl` list and the script checks. `pr.yml` runs a `changes` job, then `mvn -B -P checks -pl <list> -amd verify` and the selected script jobs, each with a job-level `if`. The `light` checks always run: hygiene, role split, base check, pstack-extends, the hook tests and both skill sync checks. They take seconds.
- [ ] Result: a PR that changes only Markdown outside the skill folders runs only the light checks. A PR that changes use-core runs the ModelValidator, the TLA+ plugin, their checks, the USE skill checks and the prototype checks.
- [ ] Unit: `ci/test-select-checks.sh` runs fixed diffs through the selector: a `.md` file, a use-core source, a `plugins/TlaPlugin/src/main` source, a `.claude/skills/verify-tla-plugin-steps/` file, and an unknown path. It compares each selection with its expected set. A broken variant that deletes the use-core row must fail it.
- [ ] Live: two probe PRs. The first changes one line of `prototypes/use-to-tla/README.md`: only the light jobs run, and the others show as skipped. The second changes a comment in `use-core`: every plugin check runs. Close both probes unmerged.
- [ ] Perf: the Markdown-only probe's wall time. Baseline: the `TLA` run of plugins `TLA+`, 1,229 s (run 48391080925). Fail above 120 s.

## P8. Heavy checks on a schedule and after each merge

- [ ] Depends on: P6.
- [ ] Files: `.github/workflows/full.yml` (new), and the `schedule` and `push` triggers of `oracle.yml`, `ci.yml`, `tla.yml` and `maven.yml`.
- [ ] Change: `full.yml` runs every check, with no selection, on each push to `TLA+` and on `workflow_dispatch`. Its nightly run adds the ModelValidator oracle and the steps check's whole scope without its digest store. The oracle keeps its current nightly cadence. A failed scheduled run opens an issue.
- [ ] Result: every merge to the trunk gets one full run, and every night gets the long checks.
- [ ] Unit: `actionlint` passes on the new workflow.
- [ ] Live: a `workflow_dispatch` of `full.yml` on `TLA+` is green and lists every check job.
- [ ] Live: a broken variant on a scratch branch, a check that exits 1, makes the dispatched run fail and open its issue. Delete the scratch branch and close the issue.
- [ ] Perf: the nightly run's wall time. Baseline: the oracle on a PR took 11 min 43 s (run 48391096899), and the `tla` job took 1,225 s. Fail when the nightly run reaches the oracle's 240-minute timeout.

## P9. Weekly merge of `upstream/main`

- [ ] Depends on: P6.
- [ ] Files: `.github/workflows/upstream-merge.yml` (new), `ci/tla-base-check.sh`, `ci/test-tla-base-check.sh` (new).
- [ ] Change: every week the job fetches `useocl/use` main. When it has new commits, the job merges them on a branch `upstream-merge/<date>` and opens a PR to `TLA+`. On a merge conflict, it opens an issue that lists the conflicting files instead. The owner plans to delete CLI features, which gives modify/delete conflicts. After two failures in a row, either conflicts or a red CI, the issue says to switch to sorted cherry-picks, as the intake policy decides. The job opens the PR with a fine-grained token stored as `UPSTREAM_MERGE_TOKEN`, because a PR opened with the workflow's own token starts no workflow run (from memory). The owner creates the token. `ci/tla-base-check.sh` fetches `useocl/use` main and exempts from rule b a merge whose second parent is an ancestor of it.
- [ ] Result: upstream changes arrive as a PR that the full plugin checks judge.
- [ ] Unit: `ci/test-tla-base-check.sh` builds small repositories. An upstream merge passes, a unit cut from `develop` is still refused, and a merge whose second parent only looks like upstream is refused.
- [ ] Live: `workflow_dispatch` of the job opens a PR that merges upstream PR #153, or reports that `TLA+` is up to date. The PR's checks are green. Upstream #153 already passed `mvn -B package` with 472 tests on `TLA+` (measured by the lead, locally).
- [ ] Perf: the job's own time, without the PR's checks. Fail above 10 minutes.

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
- [ ] Files outside the repository. The lead proposes these with `update_environment` once P4 lands:
  - The setup script of the environment "use4llm TLA+". Its archive holds the session hook, which keeps the guards worktree from use4llm-plugins' `origin/TLA+` and writes `use-mode-full.md` from there. Both move to use4llm.
  - The owner's rules file in that archive, `tla-protocol.md`. Its sections "Branches and merges" and "Environment" name two repositories.
  - The environment's repository list drops kapp667/use4llm-plugins after P11.
- [ ] Change: the rules describe one repository, and the guards enforce them on it.
- [ ] Result: no live document or guard sends an agent to the frozen repository.
- [ ] Unit: `bash .claude/hooks/test-tla-pr-target.sh` and the other hook tests pass, with a new case for a PR to the frozen repository. `python3 ci/pstack-extends.py` passes.
- [ ] Unit: `git grep -n use4llm-plugins` outside `prototypes/use-to-tla/units/`, `evidence/` and `decisions.tsv` lists only lines that name the repository as frozen.
- [ ] Live: in a fresh session on the updated environment, the session hook writes `use-mode-full.md` from use4llm's `.claude/skills/use-mode/SKILL.md`, and a `gh api` PR to use4llm-plugins is refused.
- [ ] Perf: none. No runtime path changes.

## P11. Freeze use4llm-plugins

- [ ] Depends on: P7, P8, P9, P10, and one green nightly run of `full.yml`.
- [ ] Files: in use4llm-plugins, a PR to `TLA+` that adds one paragraph at the top of `README.md`: the code now lives in `plugins/` of kapp667/use4llm. No push goes to `develop`.
- [ ] Change: the owner archives use4llm-plugins in its settings. Archiving is reversible and deletes nothing. It stops the plugins repository's scheduled workflows. Their monorepo copies run since P8.
- [ ] Before the archive: find who downloads the `latest-develop` jars. The counts are 35 for `ModelValidatorPlugin.jar` and 1 for `use-filmstrip.jar` (measured on 2026-12-09). In the repositories, only `use-assembly/pom.xml` and the two journey scripts fetch it, and P5 removes all three. Downloads from outside cannot be traced, so the release stays.
- [ ] Result: use4llm-plugins is read-only. Its branches, tags, releases and PRs stay.
- [ ] Unit: `claude/brave-gauss-m0bmj8` points at `277091067fa8` in use4llm-plugins and at `ca39b8a5493a` in use4llm, as recorded on 2026-12-09 before any PR of this plan. PR #43 and PR #3 are still open drafts.
- [ ] Live: `curl -fsSIL` of the `tla2tools.jar` asset of release `tla2tools-2.0-2026-11-28` answers 200 after the archive, and a nightly run of `full.yml` that downloads it passes.
- [ ] Perf: none.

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
   If it does not, the gate takes the reactor's jar as an input, which is a change to `gate.sh`.
5. The steps check's digest store survives the path change of P4. Otherwise the first run judges
   all 14 chunks, about 15 to 30 minutes.
6. One `<module>` line in the root `pom.xml` merges with upstream's version bumps without a
   conflict. This is inferred, because the hunks do not touch. The weekly job shows it on the first bump.
7. Upstream merges stay clean after the owner deletes CLI features. Modify/delete conflicts are
   expected, and P9 reports them.
8. A PR opened with the workflow's own token starts no workflow run, and an archived repository
   still serves its release assets. Both are from memory, and P9 and P11 check them live.
9. `git log --follow` crosses both moves, at P3 and at P4. It crossed the P3 move in the
   throwaway run. The second move is inferred.

## Bugs found and not fixed by this plan

- use4llm `TLA+` holds older copies of 4 shared files, so `ci/check-shared.sh` exits 1 against plugins `TLA+` (measured). The `shared` job fails on its next run. P2 removes the check.
- Plugins `TLA+` lacks 4 commits of plugins `develop`, against the protocol rule that `TLA+` takes `develop` by a merge (measured). P1 merges them.
- The ModelValidator jar that use4llm ships is built against the USE 7.5.0 release, not against the fork (read in `ci.yml`). A fork change to USE's internal API is never compiled against it. P5 closes this.
- `ci.yml` of use4llm-plugins runs only on PRs to `develop`, so no `TLA+` PR runs the ModelValidator's build, JUnit suite or journeys (read). P4 closes this.
- use4llm-plugins carries 1,206 commits, 500 of them from the upstream SVN repository `use_plugins` between 2011 and 2021, imported with `git-svn` (measured). So its roots are not only the owner's commits of 2026-11-25. No live upstream git repository was found for the plugins.
- `ci/tla-base-check.sh` rule b refuses every merge of upstream into `TLA+`, including upstream's own PR merges (measured). P9 adds the exemption.
