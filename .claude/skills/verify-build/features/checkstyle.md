# The build keeps Checkstyle

`//plugins/TlaPlugin:policy` runs Checkstyle 10.21.1 with `plugins/TlaPlugin/checkstyle.xml` on the main sources, as the Maven build did. The jar comes from the `checkstyle_all` download in `MODULE.bazel`. The Checkstyle action is in the `_validation` output group, so `bazel build //...` runs it. `//plugins/TlaPlugin:gate_test` also runs Checkstyle on two planted sources.

## Sub-features

| Anchor | Fault | Expected | Claim | Journey |
| --- | --- | --- | --- | --- |
| <a id="planted-violation"></a>`planted-violation` | `Suppressed.java` copied into `src/main/java/org/tzi/use/tla/api/` | `bazel build --config=ci //plugins/TlaPlugin:policy` exits 1 with `Suppressed.java:8:27: The warning 'unchecked' cannot be suppressed at this location. [SuppressWarnings]` and `Checkstyle ends with 1 errors` | C4 | `scripts/checkstyle-planted-violation.sh` |
| <a id="gate-test-rule-removed"></a>`gate-test-rule-removed` | The `SuppressWarnings` lines deleted from `plugins/TlaPlugin/checkstyle.xml` | `bazel test --config=ci //plugins/TlaPlugin:gate_test` fails with `SuppressWarnings` in its output | C6 | `scripts/checkstyle-gate-test-rule-removed.sh` |

## How to get to it (user POV)

Run `bazel build --config=ci //plugins/TlaPlugin:policy`.

## Proof

A journey passes when it prints `PASS: <name>` and exits 0.
