# P13 step A: make an undeclared read fail

The owner migrates to Bazel only if a forgotten input fails in every case. Experiment 1 showed one case that passed: under `linux-sandbox`, a test read an undeclared file through its absolute path into the source tree. Step A looks for a configuration under which that read fails while the steps check still passes.

**Verdict: closed for the cases tested.** Under Bazel 8.4.2's hermetic Linux sandbox, with six system folders mounted and Javac and Turbine moved out of persistent workers, the read fails. The steps check fails without `use-home.sh` declared and passes with it. The problems that remain are listed at the end.

Evidence: `evidence/step-a-hermetic-sandbox.txt`, written by `experiments/step-a-hermetic-sandbox.sh`. Every variant runs from its own rc file (`--noworkspace_rc --bazelrc=<tmp>/<variant>`). Each rc file is the first six lines of `.bazelrc` plus the lines that the variant adds. Run the script from the repository root with `BAZEL` and `OUT_ROOT` set.

## Variants

| Variant | Lines added to the base rc | Result | Source |
| --- | --- | --- | --- |
| V0 | none (`linux-sandbox`, as before step A) | `abs_read_test` passes: `READ OK` | experiment 1 |
| V1 | `--sandbox_tmpfs_path=<repo>` | Refused before the test runs. `linux-sandbox-pid1.cc:263` dies when the sandbox working directory string starts with a tmpfs path. `<out-root>` starts with the characters of `<repo>`, so the test is refused. | flag help: "mount an empty, writable directory at this absolute path"; `src/main/tools/linux-sandbox-pid1.cc` lines 258 to 263 |
| V1' | `--sandbox_tmpfs_path=<repo>/.claude` | `abs_read_test` fails (`READ FAILED`), and so does the steps check with every input declared: `test-setup.sh: line 330: : command not found` | `site/en/docs/sandboxing.md`: the sandbox "consisting of symlinks that point to the original source files" |
| V2 | `--sandbox_block_path=<repo>` | `abs_read_test` fails the same way as V1': the test script itself is a symlink into the blocked tree | flag help: "disallow access to this path"; same doc line |
| V3 | `--experimental_use_hermetic_linux_sandbox` | Refused: `execvp(external/bazel_tools/tools/test/test-setup.sh)`: no `/bin/bash` in an empty root | flag help: "do not mount root, only mount whats provided with sandbox_add_mount_pair" |
| V4 | V3 plus `--sandbox_add_mount_pair` for `/usr`, `/bin`, `/lib`, `/lib64` and `/etc` | `abs_read_test` fails (`READ FAILED`). `java` exits 127: `libjli.so: cannot open shared object file`. The sandbox root lists no `proc`. | `linux-sandbox-pid1.cc` lines 714 to 720 and 421: in hermetic mode, the new `/proc` is mounted at the host's `/proc` before `chroot`, so the new root never shows it. Without `/proc/self/exe`, the loader cannot resolve `$ORIGIN` in the JDK's run path. |
| V5, chosen | V4 plus `/proc`, plus `--strategy=Javac=linux-sandbox --strategy=Turbine=linux-sandbox` | All three checks hold. A clean build runs 113 actions in `linux-sandbox` and none in a worker. | `LinuxSandboxedSpawnRunner.java` line 358: hermetic mode returns a `HardlinkedSandboxedSpawn`. Inputs are hard links, not symlinks into the source tree. |

Two other routes were ruled out without a run:

- A Docker sandbox. `docker info` finds no daemon in this container, and the image would need a registry that the proxy does not allow.
- `--worker_sandboxing` and `--experimental_worker_sandbox_hardening`, to keep Javac in workers. The flag help says that `--worker_sandboxing` covers "singleplex workers", and the build log shows Javac in a `multiplex-worker`. Hardening applies "if the implementation allows it". Neither flag was tried, so whether a hardened worker hides the source tree is not known.

## The checks under V5

| Check | Output |
| --- | --- |
| 1. `abs_read_test` reads `<repo>/.claude/skills/verify-tla-plugin/scripts/use-home.sh` | `READ FAILED: ... No such file or directory`, exit 3 |
| 1'. The same test reads `TlaPlugin_deploy.jar` in `<out-root>`, an output it does not declare | `READ FAILED: ... No such file or directory`, exit 3 |
| 2a. `steps_undeclared_test`, without `use-home.sh` in `data` | `FileNotFoundError: ... /verify-tla-plugin/scripts/use-home.sh`, exit 3 |
| 2b and 3. `steps_test`, with `use-home.sh` declared, 20 bodies | `PASS 240 cases`, exit 0 |
| 0. A clean build of `steps_test`, the experiment targets and `//plugins/TlaPlugin:all` | `180 processes: 67 internal, 113 linux-sandbox`, no worker |

`store_test` (9 tests) and `core_test` (40 tests) also pass under the hermetic sandbox. This was measured once, before the Javac lines were added, and is not in the evidence file.

## The configuration

```diff
 build --incompatible_strict_action_env
 test --test_output=errors
+# Step A: every sandboxed action sees only its declared inputs and these system folders. The source tree,
+# the output base and the home folder are not mounted, so a read of an undeclared file fails, also through
+# an absolute path. /proc is listed because the hermetic sandbox of Bazel 8.4.2 does not show its own.
+build --experimental_use_hermetic_linux_sandbox
+build --sandbox_add_mount_pair=/usr --sandbox_add_mount_pair=/bin --sandbox_add_mount_pair=/lib
+build --sandbox_add_mount_pair=/lib64 --sandbox_add_mount_pair=/etc --sandbox_add_mount_pair=/proc
+# Javac and Turbine run in persistent workers by default, outside the sandbox. These lines run them as
+# sandboxed actions too, so that no action of the build reads the source tree.
+build --strategy=Javac=linux-sandbox --strategy=Turbine=linux-sandbox
```

No BUILD file changes. The mounted folders form an allowlist of system folders, fixed by the host's layout. They name no folder of the repository.

## Cost

- Configuration: 4 flag lines and 5 comment lines in `.bazelrc`.
- Steps check, test time of `steps_test`: 31.6, 27.7, 33.5 and 34.7 s under V5, against 29.0, 33.8, 31.5 and 30.3 s under V0. The means are 31.9 s and 31.2 s, and the spread within one configuration is 7 s. Four runs each show no difference. Inferred: the test runs 45 TLC JVMs and one USE shell (`COST.md`), which outweigh the hard links of its few dozen inputs. Only the last pair is in the evidence file. The other runs were made during step A with the same test action.
- Clean build of the targets in check 0, all under the hermetic sandbox: 95.7 s and 98.3 s with Javac and Turbine sandboxed, against 51.8 s and 66.0 s with them in workers. The 66.0 s run also built one throwaway probe target. Each Javac and Turbine action then starts a cold JVM. Incremental builds pay the same per changed library, but this was not measured.

## Problems left

- The flag is `experimental_`. A later Bazel can rename it or drop it, and Bazel 8.4.2 needs the `/proc` mount to work around its own mount order.
- The flag is for the Linux sandbox only, by its name. A developer on another system was not tested and may keep the gap that V0 shows. CI on Linux would still catch it.
- A test can still read any undeclared file under `/usr`, `/etc` and the other mounted system folders, such as the host's `python3` and `java`. These are host tools, not repository inputs.
- Mounting the host's `/proc` exposes the sandbox's own PID namespace only. This is inferred from `linux-sandbox-pid1.cc` line 421 and was not tested by an escape attempt.
- Hermetic mode copies inputs instead of linking them when the output base is on another filesystem than the inputs (flag help). That cost was not measured.
- Moving Javac and Turbine out of workers costs 30 to 46 s on a clean build of these targets. Without those two strategy lines, 17 compile actions run outside the sandbox, and an annotation processor could read an undeclared file.
- Only the steps check, `abs_read_test`, `java_probe_test`, `store_test` and `core_test` ran under V5. The other TlaPlugin tests and the use-core and use-gui tests are not ported, as `COST.md` says.
