# Step 1: the prototype verdict

Hypothesis: Bazel can carry the whole build of kapp667/use4llm with the guarantees the owner named.
Those guarantees are declared inputs, a hermetic sandbox, incremental results equal to full
results, reproducible jars, cached TLC chunks, and every check that Maven runs today.

Verdict: **partial**. Bazel carried every guarantee that the prototype and the four probes tested.
The probes covered the TLA+ plugin, use-core and use-gui. They did not cover the test parity of
use-core and use-gui, a build with two versions of one artifact, or a pin that does not read a
local Maven cache. The owner decided to migrate (log row `2026-12-11T15:40:00Z`) with this
verdict in hand. The unproven points below become checks of the handover, and W7 runs them.

## Evidence

All runs live on the throwaway branch `claude/p13-bazel-proto-1796995065`. Each folder holds a
`RESULT.md` with every command and exit code, and a `probe.diff` that recreates the probe on
`TLA+`. Every number is one measured run.

| Claim | Number | Rerun |
| --- | --- | --- |
| A read of an undeclared file fails, also through its absolute path, under the hermetic Linux sandbox | `READ FAILED`, exit 3, with the steps check passing | `prototypes/p13-bazel/experiments/step-a-hermetic-sandbox.sh` |
| An incremental build gives the same result as a full build | Steps check `PASS 240 cases` on both | `experiments/exp3-incremental-vs-full.sh` |
| A change outside a target's inputs reruns nothing | Warm no-op 0.2 s, 0 actions | `experiments/exp2-change-outside.sh` |
| Two cold builds give identical jars | 3 of 3 jars identical by sha256 | `experiments/exp4-reproducible-jars.sh` |
| Bazel's cache reruns TLC only for changed chunks | 3 TLC actions of 4 chunks after one chunk's spec changed; needs `--disk_cache` | `experiments/step-b-chunks.sh` |
| Module targets build use-core on Bazel 8.4.2 | `bazel build //use-core/...` exit 0; a second Gazelle run changes 0 files | `w1a/RESULT.md`, rows 9 to 12 |
| Package targets cannot build use-core | 19 dependency cycles over 15 of 45 targets | `w1a/RESULT.md`, row 8 |
| The JPMS check, Error Prone 2.41.0 and Lombok callers each have a Bazel mechanism | Each planted fault fails Bazel, each clean build passes | `w1b/RESULT.md`, rows 9 to 16 |
| The release zip builds on Linux | The published zip came from a Linux runner; the 516 zip entries outside `use-gui.jar` are byte-equal | `w1c/RESULT.md`, part B |
| A generator turns the effective POM into Bazel files with parity for the TLA+ plugin | `PARITY OK`, 331 of 331 test cases, 4 kept differences; one removed dependency gives `PARITY FAILED` | `w2/RESULT.md`, rows 1 to 11 |

## What stays unproven

| Point | Why it is open | Check of the handover |
| --- | --- | --- |
| Test parity of use-core and use-gui | W2 compared the TLA+ plugin only. use-core and use-gui test with JUnit 4 through the vintage engine and have `src/it` tests | `checks/test-parity.py` |
| The version skew | use-core and use-gui test with junit-jupiter 5.7.0, and the TLA+ plugin with 5.11.4. One `maven.install` holds one version | `checks/version-skew.py` |
| The provided-scope leak | Bazel put use-gui's provided Lombok and `org.eclipse.jdt.annotation` on the TLA+ plugin's classpath. Nothing measured the release zip | `checks/provided-leak.py`, a hidden check on the zip |
| A pin that does not read a local Maven cache | Maven Central answered HTTP 429. The pins passed only with `RJE_UNSAFE_CACHE=1`, and one pin exited 0 with an incomplete lock | `checks/lock-complete.py` |
| Error Prone 2.41.0 on every target that Maven checks | W1b pinned it for the TLA+ plugin. No check fails when a new library omits the plugin | `checks/ep-version.sh` |
| The other modules | The ModelValidator, its oracle, the check modules and `use-assembly` were never built with Bazel | `checks/test-parity.py`, `checks/entry-lists.py` |
| Bazel without host `java` and `python3` | The prototype ran both from `PATH` | `checks/toolchains-only.sh` |
