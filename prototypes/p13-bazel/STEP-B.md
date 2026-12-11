# P13 step B: Bazel's cache in place of the chunk digest store

The question is whether Bazel's own cache can replace the digest store of `steps_check.py`, so that TLC reruns only for the chunks whose inputs changed. It can, as measured on 4 chunks (80 bodies), with one condition. The build must use `--disk_cache` or a remote cache. Bazel's local action cache keeps one record per output path, so a change that is reverted reruns TLC (case 5).

This prototype is throwaway, on a branch that is never merged. Experiments never enter CI.

## Data shape

- A chunk `k` holds bodies `20k` to `20k+19` of `bodies()`. Its bodies share one generated module `K<k>`.
- The USE stage is one action per chunk. Its inputs are the use-gui fat jar, the plugin jar, the USE home files, `steps_check.py`, `bazel_chunk.sh` and `use-home.sh`. Its output `chunks/K<k>.use` is the Python literal `(files, use, failure)`. `files` maps each file that the plugin wrote to `out/` (`K<k>.tla` and `K<k>.cfg`) to its text. `use` is the sorted list of parsed USE results `((op, state), result)`. `failure` is set only when the plugin wrote no module. These are the inputs that `chunk_digest` hashes, without the judge identity.
- The TLC stage is one action per chunk. Its inputs are `chunks/K<k>.use`, `tla2tools.jar`, `steps_check.py` and `bazel_chunk.sh`. Its output `chunks/K<k>.verdict` is the literal `(stats, findings)`.
- The gather test reads the 4 verdict files only. It sums them and prints the same `scope:`, `PASS` and `FAIL` lines as the whole run.

The TLC action does not read the plugin jar. A plugin change that leaves `K<k>.use` byte-identical leaves the key of the chunk's TLC action unchanged, and Bazel skips the action.

## Targets

The targets are in `.claude/skills/verify-tla-plugin-steps/BUILD.bazel`, with `CHUNKS = 4`.

| Target | Rule | Command |
| --- | --- | --- |
| `:use_k0` to `:use_k3` | `genrule` | `bazel_chunk.sh use <k>` builds a USE home in a temporary folder and runs `steps_check.py use` |
| `:tlc_k0` to `:tlc_k3` | `genrule` | `bazel_chunk.sh tlc <k>` runs `steps_check.py tlc`, which builds the AppCDS archive and runs TLC as the whole run does |
| `:steps_chunks_test` | `sh_test` | `bazel_chunk.sh gather <verdict files>` |

## Lines added or changed

| File | Change |
| --- | --- |
| `steps_check.py` | 91 lines added or changed. `check_chunk` is split into `use_stage` and `tlc_stage`, with the judging code unchanged. The summary moves into `report`. `stage_main` adds the modes `use`, `tlc` and `gather`. The whole-run mode keeps its store and its output. |
| `bazel_chunk.sh` | 32 lines, new |
| `BUILD.bazel` of the skill | 41 lines added |
| `experiments/step-b-chunks.sh` | The experiment, kept as evidence only |

The stage modes never call `chunk_digest`, `judge_identity` or the store. Bazel's cache is the only cache of the stage targets.

## Results

The script is `experiments/step-b-chunks.sh`. Its full output is `evidence/step-b-chunks.txt`. Each case ran once, on 4 cores. For each case, the output shows Bazel's process summary, the test summary and the runner of each chunk action's spawn, read from `--execution_log_json_file`. An action-cache hit spawns no process, so it does not appear in that log.

| Case | Change | Verdict | USE actions | TLC actions | Wall time |
| --- | --- | --- | --- | --- | --- |
| 1 | Cold: empty output root and empty disk cache | `PASS 1824 cases` | 4 ran | 4 ran | 231.3 s, with the build of the jars |
| 1r | Reference: `bazel_test.sh` on the same 80 bodies, outside Bazel | `PASS 1824 cases` | not applicable | not applicable | 170.3 s, TLC only |
| 1b | None | `(cached) PASSED` | 4 action-cache hits | 4 action-cache hits | 0.5 s |
| 2 | `public static final int P13_PROBE = 1;` in `TlcRunner` | `(cached) PASSED` | 4 ran | 4 action-cache hits | 4.3 s |
| 3 | The `unchanged` fault of `make-broken-jar.sh` in `Emitter.java` | `FAIL 1824 findings in 80 bodies` | 4 ran | 4 ran | 192.2 s |
| 3b | The `else` fault of `make-broken-jar.sh` in `Emitter.java` | `FAIL 260 findings in 36 bodies` | 4 ran | 3 ran, `tlc_k0` from the disk cache | 207.4 s |
| 4 | Fault removed | `(cached) PASSED` | 4 from the disk cache | 3 from the disk cache, `tlc_k0` an action-cache hit | 0.3 s |
| 5 | Case 3b and case 4 again, without `--disk_cache` | `FAILED`, then `PASSED` | 4 ran, then 4 ran | 3 ran, then 3 ran (`--explain`) | not timed |

- Case 1 judges the same 1824 cases as the reference, with the same split (USE ok 891, refused 456, assert 153, other error 324).
- Case 2 reruns each USE action, because the plugin jar changed. Each USE output is byte-identical, so no TLC action runs and the test result comes from the cache.
- Case 3 alters every chunk's module, because each chunk has an action that leaves a variable unchanged. Every TLC action reruns. All 1824 cases fail with `TLC did not run` and a parse error, as the whole-test run failed in `evidence/exp3-incremental-vs-full.txt` (240 of 240 cases on 20 bodies).
- Case 3b shows the selection. Chunk 0 holds bodies 0 to 19, which have no `if`, so its module is unchanged and its TLC action is skipped. Chunks 1 to 3 rerun.
- Case 4 runs no process. Every chunk action comes from a cache.
- Case 5 shows the condition. Without `--disk_cache`, the revert reruns the 3 TLC actions of the chunks that the fault changed.

## Design choices and their sources

- There is one action per chunk and stage, not one per TLC run. All TLC runs of a chunk read the same module and the same USE results, so they change together. A finer split adds actions and skips no more runs. The digest store also works per chunk (SKILL.md, "How the CI selects chunks").
- The stages are `genrule` targets, and no `.bzl` rule is needed. A `genrule` has declared `srcs`, predeclared `outs` and one command. Bazel caches and reuses every declared output (`site/en/extending/rules.md` of Bazel 8.4.2, "All declared outputs").
- The key of an action covers its command and its declared inputs. The remote cache docs describe the action cache as "a map of action hashes to action result metadata" (`site/en/remote/caching.md`). The TLC action does not depend on the plugin jar, so a byte-identical `K<k>.use` gives the same action hash (cases 2 and 3b).
- `--disk_cache` is "a path to a directory where Bazel can read and write actions and action outputs" (`bazel help test --long`). The docs call it "useful for sharing build artifacts when switching branches" (`site/en/remote/caching.md`, "Disk cache"). Without it, Bazel keeps only the local action cache under the output base (`site/en/remote/output-directories.md`, `action_cache/`). Case 5 measures the consequence.
- The script counts spawns with `--execution_log_json_file`, which logs "the executed spawns into this file as newline-delimited JSON representations of SpawnExec protos" (`bazel help test --long`). Each entry has a `runner`, such as `linux-sandbox` or `disk cache hit`, and a `targetLabel`.
- Ruled out: `--test_env=STEPS_LIMIT=80` to run the whole-test target on 80 bodies. The rule's `env` attribute sets `STEPS_LIMIT=20`, and a first run of the script judged 20 bodies with that flag. The reference run therefore calls `bazel_test.sh` outside the test runner, on the jars that Bazel built.
- Ruled out: one action that runs TLC for every chunk, which is the current `steps_test`. Bazel caches it as one test action, so all its TLC runs rerun together (COST.md, "How TLC runs").

## Problems left

- The build must keep a disk cache or a remote cache between runs. Without one, a reverted change reruns TLC (case 5). CI needs the disk cache folder in the GitHub Actions cache, as COST.md lists.
- Bazel's action key does not cover the `java` and `python3` that the stage actions find on `PATH`. The digest store hashed `java -version` and the Python version. A JDK or Python update would reuse stale verdicts until the actions use the toolchain JDK and a `rules_python` interpreter. This is inferred from `--incompatible_strict_action_env`, which fixes the `PATH` string and not the binaries.
- `CHUNKS = 4` is a constant in `BUILD.bazel`. Nothing checks that the chunks cover all 279 bodies (14 chunks). A gather test over too few chunks passes on part of the scope. The gather test must compare its body count with `len(bodies())`.
- The store's rule that the first 40 bodies always go to TLC is gone. A warm run judges 0 cases afresh and reports the cached verdicts. That is the intended replacement, and it puts all trust in the cache key.
- Each TLC action builds its own AppCDS archive, one extra TLC run per chunk. The cold chunked run took 231.3 s against 170.3 s for the reference plus the jar build. The split of that gap between the archive builds, the sandbox and the other prototype on the same 4 cores is not measured.
- Case 2 adds a public constant. A private unused constant would fail the plugin build on `UnusedVariable` as an error (inferred from the flags in `plugins/TlaPlugin/BUILD.bazel`, not run).
- `--test_env` does not override a rule's `env` attribute, so the whole-test target cannot change its scope from the command line.
