# A rerun does no work

A rerun of the build with no change compiles nothing and regenerates no parser. A changed input
rebuilds what it reaches, and nothing else.

## Sub-features

- `rerun-nothing`: a rerun logs `Nothing to compile` for use-core and use-gui, compile and
  testCompile, and leaves every merged grammar and generated parser with its mtime.
- `rerun-grammar`: one byte in `OCLBase.gpart` regenerates the six parsers. One byte in `USE.gpart`
  regenerates only the USE parser.
- `rerun-merge`: each merged grammar equals its parts in POM order.

## How to get to it (user POV)

- Run `./mvnw -o -B -pl use-core,use-gui -am verify -DskipTests` twice.

## Driving it with incremental.sh

Preconditions: the baseline of [the map](README.md).

- **Pass.** Run `bash .claude/skills/verify-build/scripts/incremental.sh "$PWD"`. Claims C1, C2,
  C3 and C6 print `PASS`, and the last line is `incremental: ALL PASS`.
- **Planted fault.** In a scratch worktree, run `git checkout 685ff230^ -- use-core/pom.xml` to
  restore the POM that merged and copied every grammar on each build. Run the script on that
  worktree. `C1` prints `FAIL` with a nonzero `compiles=` count, and the script exits 1.
- **Proof.** The `PASS C1` or `FAIL C1` line, and `c1.log` in the log folder that the last line
  names.

## Gotchas

- The upstream tests and `assembly:single` of use-gui rerun on every build. No standard Maven
  means skips them, so they are outside this promise.
- `touch_part` waits two seconds before each change, because Ant compares mtimes to the second.
