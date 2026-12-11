# Build verification map

This folder has one file per promise of the Maven build and the CI workflows. Read the file of a
promise before you drive it.

## Baseline preconditions

- A scratch git worktree of the commit under test, with a filled `~/.m2/repository`.
- `./mvnw -o -B -P checks -pl plugins/TlaPlugin -am -amd validate` exits 0.
- No other build runs on the machine. A second build changes every measured time.

## Proof and skip reporting

- Proof is the command, its exit code, and the log line or report file that the feature names.
- A promise that a CI check proves cites the check, its workflow step and a run. Do not drive it by
  hand.
- When you cannot drive a promise, report the command you tried and the unmet precondition.

## Features

- [Selection](selection.md). A change selects only the modules it reaches. CI proves it.
- [A failing check fails verdict](verdict-fails.md). CI proves it.
- [Zero cases fail](zero-cases.md). CI proves it.
- [Writes stay under target/](writes-under-target.md). You drive it.
- [A rerun does no work](rerun-does-no-work.md). You drive it.
- [Every action outside Maven is listed](outside-maven.md). CI proves it.
