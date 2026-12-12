# Writes stay under target/

A build writes only under the `target/` folder of each module. A tracked or untracked file outside
`target/` never changes because a build ran.

## Sub-features

- `writes-archunit`: the four ArchUnit tests of use-core and use-gui write their reports under
  `target/archunit-results/`.
- `writes-plugin`: the `checks` build of the TLA+ plugin leaves `git status` as it found it.

## How to get to it (user POV)

- Run a build, then `git status --porcelain --ignored`.

## Driving it with incremental.sh

Preconditions: the baseline of [the map](README.md).

- **Pass.** Run `bash .claude/skills/verify-build/scripts/incremental.sh "$PWD"`. Claim C4 prints
  `PASS` with `files outside target/: []`.
- **Planted fault.** In a scratch worktree, restore the four tests of `685ff230^`.

  ```sh
	git checkout 685ff230^ -- \
		use-core/src/test/java/org/tzi/use/architecture/MavenCyclicDependenciesCoreTest.java \
		use-gui/src/test/java/org/tzi/use/architecture/AntCyclicDependenciesGUITest.java \
		use-gui/src/test/java/org/tzi/use/architecture/MavenCyclicDependenciesGUITest.java \
		use-gui/src/test/java/org/tzi/use/architecture/MavenLayeredArchitectureTest.java
  ```

  Run the script on that worktree. `C4` prints `FAIL` and lists the reports written outside
  `target/`.
- **Plugin build.** After `./mvnw -o -B -P checks -pl plugins/TlaPlugin -am -amd verify`, run
  `git status --porcelain --ignored`. Every line ends under a `target/` folder.
- **Proof.** The C4 line and the two file lists `files-before.txt` and `files-after.txt` in the
  log folder.

## Gotchas

- `ci/audit-writes.sh` traces every write of a build with strace. It is slow, so run it only when
  the `git status` check misses a write outside the checkout, such as one under `/tmp`.
