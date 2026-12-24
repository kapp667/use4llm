# Step 2: the prototype artifacts, by bin

Paths are on the throwaway branch `claude/p13-bazel-proto-1796995065`. No artifact is in
**stays**. Each one was written under the Prototype playbook's rules, with no review and no
tests of its own, so none was built through step 7.

| Artifact | Bin | Reason |
| --- | --- | --- |
| Hand-written `MODULE.bazel`, `.bazelrc`, `.bazelversion` and every `BUILD.bazel` of the P13 prototype | throwaway | Prototype code. The flags they hold cross as knowledge in `inventory.md` |
| `use-core` ANTLR genrules and the ANTLR tool wrapper | throwaway | Prototype code. The concat order and the LF rule cross as knowledge |
| `maven_install.json` and `MODULE.bazel.lock` of every probe | throwaway | Pinned with `RJE_UNSAFE_CACHE=1` from a local Maven cache. W6 pins again |
| `prototypes/p13-bazel/experiments/*.sh` | throwaway | Prototype code. Their verdicts are knowledge, and the independence verdicts are below |
| `steps_check.py` stage modes and `bazel_chunk.sh` of step B | throwaway | Prototype change to a skill script |
| W1a probe diff: Gazelle setup, overrides and directives | throwaway | Gazelle is not adopted. Module targets come from the POM |
| W1b probe diff: the JPMS genrule, the Error Prone toolchain and the delombok genrule | throwaway | Prototype code. The three mechanisms cross as knowledge |
| W1c `compare_zips.py` and the second `maven.install` | throwaway | Prototype code. The owner keeps no Windows task |
| W2 `gen_bazel.py`, `maven_baseline.sh`, `bazel/defs.bzl`, `bazel/in_dir.sh` and the JUnit 5 runner | throwaway | Prototype code. The generator's input list and the fixes that parity forced cross as knowledge |
| W2 `parity.py` and `parity-keep.tsv` | throwaway | A judge whose verdict is `restates the code`, below |
| W2 Maven baseline: test reports, `dependency:list` output, jar entry lists | knowledge | Maven's own output, not prototype output. Copied to `evidence/inputs/maven-base/` as input of the checks |
| W1c incomplete and complete locks, and the 7 requested `win` coordinates | knowledge | Real tool output. Inputs of `checks/lock-complete.py` |
| The generated single-version lock of W2 | knowledge | Real tool output. The broken variant of `checks/version-skew.py` |
| The verdicts, numbers and failures of P13, steps A and B, and W1a to W2 | knowledge | Written as `verdict.md`, `inventory.md` and the checks of step 3 |

## Judges that would cross

The playbook checks each judge by script first, then reads it next to the code it judges. The
script half has two parts. jscpd needs a spec that the prototype generated from the judge's
model. No judge here has one, because the prototype generated build files, not specs, so jscpd
does not apply. The rejection half is read from the probe evidence, which shows each judge on
its broken variant. No judge crosses as code. A judge with an `independent` verdict crosses as
the expected result that a step 3 check restates from the Maven base.

| Judge | Rejects its broken variant | Verdict | Line that shows it |
| --- | --- | --- | --- |
| The parity check, W2 `parity.py` | Yes. One removed dependency gives `PARITY FAILED: 2 differences` (W2 row 9) | restates the code | Line 14, `from gen_bazel import Gen`, and line 22, `gen = Gen(pom, top)`. The judge maps Bazel outputs to modules through the generator's own parse of the POM, so a parse bug of the generator is invisible to it. Its keep list was written from the prototype's output |
| The undeclared-read check, `experiments/abs_read.sh` | Yes. `READ OK` under `linux-sandbox`, `READ FAILED` under the hermetic sandbox (step A, V0 and V5) | independent | Line 5, `if head -c 64 "$ABS_FILE"`. The expected result is stated before the build: an undeclared absolute path must not be readable. The judge reads no build file |
| The reproducible-jar check, `experiments/exp4-reproducible-jars.sh` | No broken variant ran. Both builds were identical | independent, with no rejection shown | The line `if diff "$FRESH/c.sha" "$FRESH/d.sha"`. It compares two cold builds by sha256 and uses no prototype logic. `checks/reproducible.sh` restates it, and its broken variant runs at W7 |
| The chunk check, `experiments/step-b-chunks.sh` | Partly. It shows 3 TLC reruns after a change, but no run drops a body | restates the code | Line 55, "the reference: the whole-test script `bazel_test.sh` on the same 80 bodies". Both sides run the `steps_check.py` that the prototype split, so a bug in the split is on both sides. With 4 chunks it covered 80 of 279 bodies. `checks/chunk-coverage.py` rejects that list |

The parity check and the chunk
check go to throwaway. Their questions cross through `checks/test-parity.py`,
`checks/entry-lists.py` and `checks/chunk-coverage.py`. Those checks were written from the Maven
base and the steps check, not from prototype code.
