# W1c: the Windows release zip from a Linux build

## Question

The release job runs on `windows-latest` (`.github/workflows/release.yml:11`), and the JavaFX jars
in the `use-bin` zip carry the classifier of the build host. The Bazel sandbox is Linux only. Can a
Linux build give the zip that the Windows job gives?

## Verdicts

| Part | Verdict |
| --- | --- |
| A. The published zip is the Windows reference | NOT VERIFIED. The published zip is a Linux build, and the Windows job has never produced a zip. |
| B. Maven on Linux with the `win` classifier, compared with the published zip | VERIFIED. Every difference is explained. The platform changes only the inside of `lib/use-gui.jar`. |
| C. The Linux-built `win` zip is byte-equal to a Windows-built zip | INCONCLUSIVE. No Windows-built zip exists to compare. |
| D. rules_jvm_external 6.10 pins the `win` classifier on Linux next to `linux` | VERIFIED with `resolver = "coursier"`, with two caveats. `resolver = "maven"` gave an incomplete lock with exit 0. |

## Baseline

- The asset `use-7.5.0-use-bin.zip` of the release `latest-develop` has 107,184,248 bytes and was
  uploaded at 2026-12-09T00:54:38Z. Its release notes say "Built from
  be5c16625e72e34c970b4494ebcd07d966a105cf on develop" (measured, `gh api repos/kapp667/use4llm/releases`).
- The `repository_dispatch` run of "Java CI with Maven" on `develop` at `be5c166`, created at
  2026-12-09T00:52:53Z, built it (measured, `gh api .../actions/runs?created=2026-12-09`).
- That workflow builds on `ubuntu-latest` (read, `origin/develop:.github/workflows/maven.yml:20`).
  It uploads with `gh release upload latest-develop` (read, same file, lines 57-80).
- Its `lib/use-gui.jar` is a `jar-with-dependencies` (read, `use-gui/pom.xml:214-227`). The jar
  holds the Linux JavaFX natives `libglassgtk3.so`, `libprism_es2.so` and 8 more `.so`. It holds no
  JavaFX `.dll` (measured, `unzip -Z1 use-gui.jar`).
- The Windows job `release.yml` ran once, as run 48199438140 on tag `v7.5.0-pin.1`. It failed in
  the step "Build with Maven" with 29 errors in `ShellIT` (measured, `gh api .../runs/48199438140/jobs`).
  The first error is `java.io.IOException: Cannot run program "...\bin\java": \dev\null (The system
  cannot find the path specified)` at `ShellIT.java:339`.
- The proxy refused `https://github.com/useocl/use/releases/latest` with `HTTP/1.1 403 Forbidden`
  (measured). The GitHub API gives this session no access to `useocl/use`. No upstream Windows zip
  was compared.

## Part B: how JavaFX picks the classifier, and the Maven builds

- The parent POM `org.openjfx:javafx:21.0.5` sets `javafx.platform` in OS-activated profiles. The
  profile `javafx.platform.windows.x86_64` activates on `<family>windows</family>` and
  `<arch>amd64</arch>` when `javafx.monocle` is not `true`. It sets
  `<javafx.platform>win</javafx.platform>` (read, `javafx-21.0.5.pom:163-178`). On Linux amd64, the
  profile `javafx.platform.linux.x86_64` sets `linux` (read, lines 20-32).
- `javafx-graphics-21.0.5.pom:17` depends on its own artifact with
  `<classifier>${javafx.platform}</classifier>` (read). The other modules do the same.

The commands ran on a `git archive` export of `be5c166`, with Maven 3.9.11 and JDK 21.

| Command | Exit |
| --- | --- |
| `mvn -B -q -DskipTests package` | 0 |
| `mvn -B -q -DskipTests -Djavafx.platform=win package` | 0 |
| `python3 -I compare_zips.py <zip a> <zip b> <name a> <name b>`, three pairs | 0 |

`compare_zips.py` compares the name, size and CRC of every entry of the zip and of the
`use-gui.jar` inside it. Its output is in `evidence/cmp-*.txt`. All numbers below are measured.

| Pair | Zip entries | Zip entries that differ | `use-gui.jar` entries | Inner differences |
| --- | --- | --- | --- | --- |
| published and Maven `linux` | 518 and 518 | 2 jars | 28,544 and 28,544 | 0 |
| published and Maven `win` | 518 and 518 | 2 jars | 28,544 and 28,571 | 361 removed, 388 added, 15 changed |
| Maven `linux` and Maven `win` | 518 and 518 | 2 jars | 28,544 and 28,571 | 361 removed, 388 added, 15 changed |

Each difference has a cause.

1. `lib/use-gui.jar` of the published zip and of Maven `linux` have the same size and a different
   CRC. All 28,544 inner entries are equal. The jar's CRC changes with the entry timestamps (inferred).
2. `lib/use-core-7.5.0.jar` is 5 bytes larger in the published zip. Its only inner difference is
   `META-INF/MANIFEST.MF`. The published manifest says `Created-By: Maven JAR Plugin 3.5.0` and
   `Java-Version: 21`. The local manifest says `Maven JAR Plugin 3.4.1` and has no `Java-Version`
   (measured). At `be5c166`, no POM pins `maven-jar-plugin` (measured, `git grep`). The plugin
   version then follows the default bindings of the Maven install, and the CI runner has a newer
   Maven than 3.9.11 (inferred). This difference does not come from the platform. HEAD pins
   `maven-jar-plugin` 3.5.1 (measured).
3. The platform difference is inside `use-gui.jar` only. The `win` build drops 339 classes, such as
   `com/sun/glass/ui/gtk/*`, and 22 `.so`. It adds 329 classes and 59 `.dll`, such as `glass.dll`,
   `prism_d3d.dll` and `msvcp140.dll`. It changes 15 entries: 7 files under
   `META-INF/substrate/config/`, `com/sun/javafx/runtime/VersionInfo.class`, and the `.bss`
   stylesheets of `caspian` and `modena`. JavaFX ships those files per platform (measured).
4. The other 516 zip entries are byte-equal in all three zips. The JavaFX classifier changes no
   entry name of the zip.

## Part C: what a Windows build would change beyond the classifier

Nothing here is measured. Two risks are inferred.

- `be5c166` has no `.gitattributes` (measured). HEAD pins only `use-gui/src/main/resources/bin/use`
  to LF (read, `.gitattributes:1-3`). A Windows runner checks out text files with CRLF under
  `core.autocrlf=true` (from memory). The assembly sets no `lineEnding` (measured, `grep` on
  `use-assembly/src/assembly/assembly.xml`). Every text entry of the zip, the `examples/` files
  included, would then differ in size and CRC from a Linux build.
- Entry timestamps and entry order. Not checked.

The JavaFX jars that Maven fetched on Linux for `win` have the sha256 that Bazel pinned in part D
(measured, 14 of 14 hashes equal). The JavaFX content does not depend on the build host.

## Part D: rules_jvm_external 6.10 pins the `win` classifier on Linux

Facts read at the pinned version:

- Coordinates take the form `group:artifact:[packaging:[classifier:]]version` (`README.md` at tag
  6.10, line 507).
- Several `maven.install` calls with distinct `name` values give separate repositories (`README.md`,
  section "Multiple `maven_install` declarations for isolated artifact version trees", line 533).
- With `resolver = "maven"`, the lock file cannot be omitted. An empty lock file is read as an
  empty v3 lock (`private/extensions/maven.bzl:746-768` in the fetched module).

`MODULE.bazel` gains a second `maven.install`, named `use_maven_win`. It lists the 7 JavaFX modules
as `org.openjfx:javafx-<module>:jar:win:21.0.5`, with the lock `maven_install_win.json`. The first
install, `use_maven`, keeps its `linux` coordinates. `w1c/BUILD.bazel` has a `genrule` whose
sources are the 7 `win` targets of `@use_maven_win` and the 7 `linux` targets of `@use_maven`. The
`genrule` prints the sha256, size and name of each jar.

Every command used Bazel 8.4.2 with a probe-local `--output_user_root` and the shared
`--repository_cache`.

| Command | Exit | Result |
| --- | --- | --- |
| `bazel run @use_maven_win//:pin`, no `lock_file` | 48 | `module extension ... does not generate repository "use_maven_win"` |
| `REPIN=1 bazel run @use_maven_win//:pin`, `resolver = "maven"`, empty lock | 0 | The lock has 3 artifacts: `javafx-base:linux`, `javafx-base:win` and `javafx-graphics:linux`. It misses 5 of the 7 requested `win` jars. The log only warns `The POM for org.openjfx:javafx-controls:21.0.5 is missing`. See `evidence/maven_install_win.maven-resolver-run1.json`. |
| The same command, second run | 2 | `UriNotFoundException: Unable to download org.openjfx:javafx-graphics:jar:linux:21.0.5 from any of [https://repo1.maven.org/maven2]` |
| `REPIN=1 bazel run @use_maven_win//:pin`, `resolver = "coursier"` | 1 | `Server returned HTTP response code: 429` for `javafx-web-21.0.5.pom` |
| The same command, retried | 0 | The lock has all 7 modules, each with `jar`, `linux` and `win` hashes. |
| `bazel build //prototypes/p13-bazel/w1c:javafx_jars` | 0 | 14 jars, listed in `evidence/javafx_jars.txt`. `processed_javafx-graphics-21.0.5-win.jar` holds `glass.dll`, `prism_d3d.dll` and 53 more `.dll`. |

The coursier lock shows two caveats (measured).

1. Each `:win` target depends on its `:linux` sibling, for example
   `org.openjfx:javafx-graphics:jar:win -> org.openjfx:javafx-graphics:jar:linux`. The resolver
   evaluates the parent POM's profiles on the Linux host, so `${javafx.platform}` becomes `linux`.
   A `java_binary` that depends on `@use_maven_win//:org_openjfx_javafx_graphics_win` gets both
   sets of natives on its runtime classpath (inferred). The release target must take the `win` jar
   files alone, or exclude the `linux` siblings.
2. The lock also adds the unclassified `jar` of `base`, `controls`, `graphics` and `media`.

The `maven` resolver run that exited 0 without 5 requested artifacts is a silent failure. The
coursier run hit HTTP 429 from Maven Central in the same period, so rate limiting is the likely
cause (inferred). The migration must check each lock against its requested artifacts, or pin with
coursier.

## Open

- A byte comparison with a zip built on Windows. It needs a fix of `ShellIT` and one green run of
  `release.yml`.
- Whether the release zip carries `win`, `linux` or both. The published zip carries `linux` only.
- The CRLF risk of part C, measured on a Windows checkout.
