# Spec 275: a throwable that is not a `PluginError`

Goal: the TLA+ plugin is never wrong in silence. Every run of `tla` that names an output folder ends with one outcome of the outcome table, its exit status under `-q`, and a `tla-verdict.json`, or with an explicit refusal.

Base: `TLA+` at `6a44a418`. Labels: measured means run on the Bazel-built `use_home` of this base or of the tried diff; read means file and line at `6a44a418`.

## 1. Behavior today

The repro files are in `<evidence>/repro/`. Every model is the class `C` with one attribute `n : Integer init: 0`, one step `inc()` and one invariant `deep`. Only the invariant body differs.

| File | Invariant `deep` |
| --- | --- |
| `read-stack-overflow.use` | `0 + 0 + ... + 0 >= 0`, 1,501 literals |
| `core-out-of-memory.use` | `self.n + 0 + ... + 0 >= 0`, 24 terms `+ 0` |
| `tlc-runtime-exception.use` | `self.n >= 0` |
| `keep-generated.use` | `self.n + 0 + 0 + 0 >= 0` |

`generate.cmd` holds `tla out` and `exit`. `check.cmd` holds `tla -check -tlc TLC_JAR out` and `exit`, with `TLC_JAR` replaced by the pinned jar.

Command: `java <flag> -jar $USE_HOME/lib/use-gui.jar -H=$USE_HOME -nogui -nr -q <model> <cmd>`, run in a folder with an empty `out/`.

| Case | `<flag>` | Command file | Exit under `-q` | `out/` after the run | Console without `-q` |
| --- | --- | --- | --- | --- | --- |
| `read-stack-overflow` | `-Xss512k` | `generate.cmd` | 0 | empty, no verdict file | `StackOverflowError`, the shell thread ends |
| `core-out-of-memory` | `-Xmx256m` | `generate.cmd` | 0 | empty, no verdict file | `Exception in thread "Thread-1" java.lang.OutOfMemoryError: Java heap space` |
| `tlc-runtime-exception` | `-Djava.io.tmpdir=<a folder that does not exist>` | `check.cmd` | 0 | `Deep.cfg`, `Deep.tla`, no verdict file | `INTERNAL ERROR in Plugin 'TLA+ plugin'` and a stack trace of `UncheckedIOException` |
| `keep-generated` | none | `generate.cmd` | 0 | `Deep.cfg`, `Deep.tla`, `tla-verdict.json` with `"outcome":"generated"` | `tla: slice removed=none omitted=none` |

All four rows are measured. Each of the first three runs ends with no outcome, no verdict file and exit 0. The hidden check `<evidence>/hidden/live.sh` runs these four cases.

The trigger of #275, a `StackOverflowError` while `TlcRunner` reads TLC's graph, is gone (measured at `b362d040`). The three cases above are other real inputs that reach the same gap.

## 2. Behavior required

### The rule

`TlaCommand.performCommand` catches every `Throwable` that `run` throws, `Error` subclasses included, and does not rethrow it.

The reason, from what the JVM allows after each throwable:

- The catch site is the plugin's entry frame. When control reaches it, the JVM has unwound every frame of the component that threw.
- After a `StackOverflowError`, the stack is back to the depth of the entry frame, so the handler has the whole stack again. Measured: `read-stack-overflow` reports and writes its verdict.
- After an `OutOfMemoryError`, the objects that filled the heap belonged to the unwound frames, so the collector can free them. The handler allocates a few short strings and one small JSON line. Measured: `core-out-of-memory` reports and writes its verdict with a 256 MB heap.
- Other `VirtualMachineError` subclasses, such as `InternalError`, get the same treatment. The JVM may be damaged, but a report is still better than silence.
- A rethrow is the silent failure itself. USE's shell catches only `Exception` (read: `Shell.java:304` and `:503`). An `Error` that leaves the plugin ends the shell thread, and `use -q` exits 0 (measured on the base).
- If the handler throws again, for example a second `OutOfMemoryError`, the new throwable leaves the plugin as it does today. Nothing in the plugin can do better.

### What an internal error reports

- Console: one line `tla: INTERNAL_ERROR <stage>: <text>`, logged with `Log.error(String)` and no status.
- For a `PluginError`, `<text>` is `getMessage()` and `<stage>` is chosen as today (`core` when the message names `U3`, else `plugin`). Both stay unchanged.
- For any other throwable, `<text>` is `Throwable.toString()`, which gives the class name and the message. `<stage>` is the component of the first stack frame whose class is in `org.tzi.use.tla.read`, `org.tzi.use.tla.core`, `org.tzi.use.tla.store` or `org.tzi.use.tla.tlc`. The stage is `read`, `core`, `store` or `tlc`, and `plugin` when no frame matches.
- The lowering lives in the `read` component, and the graph reading lives in `tlc`. The five stages of the brief map onto these names: read and lower give `read`, emit gives `core`, run TLC and read the graph give `tlc`.
- Verdict file: `outcome` is `internal_error`, `exit_status` is 2, and `message` is `Throwable.toString()`. This holds for a `PluginError` too, so every internal error carries `message`.
- Files: the spec files of the loaded model are deleted, as after a refusal (`SpecWriter.clear`). The verdict file stays.
- Exit under `-q`: 2. USE needs no change. `Log.error(String)` sets the error flag, and `Log.quietExitStatus` returns 2 when that flag is set (read: `Log.java:222`). Measured: all three cases exit 2 on the tried diff.

### Claims

New test class `plugins/TlaPlugin/src/test/java/org/tzi/use/tla/shell/TlaCommandThrowableTest.java`, target `//plugins/TlaPlugin:it_TlaCommandThrowableTest`. Regenerate the BUILD files with `bazel run //tools/buildgen` to get the target.

The shell claims need a JVM flag on the USE process. `UseShell.run` takes none today. Add an overload in `src/test/java/org/tzi/use/tla/support/UseShell.java` that inserts flags after `Env.java`'s own options. A later `-Djava.io.tmpdir` overrides the earlier one that `Env.java` adds. This change is test code only.

The judge of C1 to C4 is the real USE shell with the plugin jar. The judge of C5 and C6 is the plugin's own verdict file and console, in process.

**C1 `read-stack-overflow`.** Model `read-stack-overflow.use`, flag `-Xss512k`, command `tla out`.
- Under `-q`: exit 2.
- `out/` holds only `tla-verdict.json`. Its fields are `"model":"Deep"`, `"outcome":"internal_error"`, `"exit_status":2`, and a `message` that starts with `java.lang.StackOverflowError`.
- Without `-q`: the transcript has the line `tla: INTERNAL_ERROR read: java.lang.StackOverflowError` and no line `INTERNAL ERROR in Plugin`.
- Measured on the tried diff.

**C2 `core-out-of-memory`.** Model `core-out-of-memory.use`, flag `-Xmx256m`, command `tla out`.
- Under `-q`: exit 2.
- `out/` holds only `tla-verdict.json`, with `"outcome":"internal_error"`, `"exit_status":2` and `"message":"java.lang.OutOfMemoryError: Java heap space"`.
- Without `-q`: the line `tla: INTERNAL_ERROR core: java.lang.OutOfMemoryError: Java heap space`.
- Measured on the tried diff. The run takes 4 seconds.

**C3 `tlc-runtime-exception`.** Model `tlc-runtime-exception.use`, flag `-Djava.io.tmpdir=<a folder that does not exist>`, command `tla -check -tlc <pinned jar> out`.
- Under `-q`: exit 2.
- `out/` holds only `tla-verdict.json`, with `"outcome":"internal_error"`, `"exit_status":2`, a `slice` with the four elements translated, and a `message` that starts with `java.io.UncheckedIOException: java.nio.file.NoSuchFileException: `.
- Without `-q`: the line `tla: INTERNAL_ERROR tlc: java.io.UncheckedIOException: ...`, then `tla: deleted out/Deep.cfg` and `tla: deleted out/Deep.tla`.
- Measured on the tried diff. The throw comes from `TlcRunner.tempDirectory`, which fails because the JVM's temporary folder does not exist.

**C4 `keep-generated`.** Model `keep-generated.use`, no flag, command `tla out`.
- Under `-q`: exit 0.
- `out/` holds `Deep.cfg`, `Deep.tla` and `tla-verdict.json`. The verdict has `"outcome":"generated"` and no `message` key.
- Measured on the base and on the tried diff.

**C5 a `PluginError` keeps its outcome and its console line.** No real model reaches a `PluginError` through the command today (inferred: no test drives one, and `TlaCommandTest` line 118 asserts that no run prints `INTERNAL_ERROR`). Drive the command in process instead, as described below, with the model's read throwing `new PluginError("probe")`.
- The console line is `tla: INTERNAL_ERROR plugin: probe`, the same text as at the base.
- The verdict has `"outcome":"internal_error"`, `"exit_status":2` and `"message":"org.tzi.use.tla.api.PluginError: probe"`.
- `Log.quietExitStatus(true)` returns 2.
- Not run. Inferred from the tried diff.

**C6 a `RuntimeException` in the read stage, in process.** Same harness, the read throws `new IllegalStateException("probe")`.
- The console line is `tla: INTERNAL_ERROR read: java.lang.IllegalStateException: probe`.
- The verdict has `"outcome":"internal_error"` and `"message":"java.lang.IllegalStateException: probe"`.
- Not run. Inferred from the tried diff.

The in-process harness for C5 and C6 needs no test-only branch in production code. `MModel` has a protected constructor `MModel(String name)` (read: `MModel.java:119`).
1. Subclass `MModel` in the test package `org.tzi.use.tla.shell` and override the first accessor that `SessionReader` reads after the model's name, so that it throws the chosen throwable.
2. Wrap the model in an `MSystem` and give it to a `Session`.
3. Implement `IPluginShellCmd`, an interface, so that `getSession()` returns that session and `getCmdArgumentList()` returns `{"out"}` with an absolute folder.
4. Call `new TlaCommand().performCommand(cmd)` and read the console text through `Log`'s output stream.

Keep the subclass outside the four component packages. The stage is then taken from the plugin frames under it, not from the test frame. `ModelReader.modelName` reads only `name()`, so keep `name()` working.

Not claimed, because no real input reaches them and an injection would need a test-only branch: an `Error` thrown in the `tlc` stage, a `RuntimeException` thrown in the `core` stage, and any throw while reading TLC's graph. The tried diff has one catch site for all of them, so C1 to C3 and C6 cover the catch, and C1 to C3 cover three of the four stage names.

### Broken variants

| Variant of `TlaCommand` or `Reporter` | Claims that fail |
| --- | --- |
| The base: `catch (PluginError e)` | C1, C2, C3, C6 |
| `catch (RuntimeException e)` | C1, C2 |
| No `clear(name, outDir)` for a throwable that is not a `PluginError` | C3 (`Deep.cfg` and `Deep.tla` stay) |
| `message` not set on an internal error | C1, C2, C3, C5, C6 |
| `stageOf` returns `plugin` for every throwable | C1, C2, C3, C6 |
| `Reporter.internal` prints `toString()` for a `PluginError` too | C5 |
| The handler rethrows an `Error` after reporting | C1, C2 (the shell thread ends, exit 0) |
| `outcome = INTERNAL_ERROR` moved out of the `catch` block, so it also runs when nothing was thrown | C4 |

### Existing tests and the gate line

No existing test's output changes. Measured: `unit_DriftTest`, `gate_test`, `it_TlaCommandTest`, `it_TlaCommandIoFailureTest`, `it_VerdictFileTest`, `it_ArchitectureTest`, `it_ModelConformanceTest` and `it_ClaimHarnessTest` pass on the tried diff. The verdict file of a `PluginError` run gains `message`, but no test drives such a run through the command.

This fix adds no row to `coverage.tsv`, so the gate line of `it_ClaimHarnessTest` stays as it is at the base. Measured: the target passes on the tried diff.

`TlaCommand.java` and `Reporter.java` are covered by the plugin's verification skills. Run `ci/verification-sync.sh` after the change, and refresh the skills it marks STALE.

## 3. Where the change goes

- Component: shell. The files are `plugins/TlaPlugin/src/main/java/org/tzi/use/tla/shell/TlaCommand.java` and `Reporter.java`. No port signature changes. `Reporter.internal(String, PluginError)` becomes `Reporter.internal(String, Throwable)`. `Reporter` is package private and is not a port.
- Root cause (read): `TlaCommand.performCommand`, lines 78 to 84, catches only `PluginError`. Every other throwable from `ModelReader.read`, `TlaGenerator.generate`, `SpecWriter.write` or `TlcRunner.check` leaves the method before the verdict is written, at lines 88 to 92.
- Evidence that ties the symptom to it: on the base, the C2 trace starts in `Emitter.guarded` and `Emitter.ex`, and the C3 run prints USE's `INTERNAL ERROR in Plugin` banner (measured). The C3 throw site, `TlcRunner.tempDirectory`, is read. Catching `Throwable` at line 80 alone turns all three runs into `internal_error` with exit 2 (measured).
- Unchecked throws that the plugin's own code raises, all reachable only through `run` (read): `TlcRunner` lines 132, 394, 418, 431 and 441 throw `UncheckedIOException`. `TlcRunner` 409 and 433, `SpecWriter` 256 and `Emitter` 393 throw `IllegalStateException` on a missing SHA-256 algorithm, which the JDK always ships. `PoolSize`, `FiniteDomain` and `PropertyViolated` throw `IllegalArgumentException` from their constructors. Any JDK call can throw an `Error`.
- Paths out of `performCommand` that stay outside the `try`: `ModelReader.modelName` (line 58, two session getters), `Args.parse` (line 61, which catches only `IllegalArgumentException`), `SpecWriter.deleteVerdict` (line 73) and `SpecWriter.writeVerdict` (line 90). No input found reaches a throw in them. Moving them inside the `try` would need a verdict for a run whose output folder is unknown. The smallest change leaves them out.

### Sentences of `p2p/tla-plugin/shape.md` that change

No type changes. Four sentences change.
- Line 7: "An exception inside the plugin is a plugin bug and reaches the user as an internal error." becomes "A throwable inside the plugin, an `Error` included, is a plugin bug and reaches the user as an internal error."
- Line 21 and the pipeline block at line 666: "on a refusal or a PluginError: SpecWriter.clear" becomes "on a refusal or a throwable: SpecWriter.clear".
- The `internal_error` row of the outcome table, line 681. The "When" cell becomes "Any throwable out of a port, a `PluginError` or not (`INTERNAL_ERROR`), or an error with no status".
- The verdict file list, after "An evaluation error adds `message`.": "An internal error adds `message`, the throwable's class and message as `Throwable.toString()` gives them."

## 4. Smallest change

Tried on `6a44a418`. The diff is `<evidence>/fix-275.diff`, 19 lines added and 5 removed, under `plugins/TlaPlugin/src/main` only.

1. In `TlaCommand.performCommand`, change `catch (PluginError e)` to `catch (Throwable e)`. In the handler, set `message = Optional.of(e.toString())` before `clear`.
2. `stageOf` takes a `Throwable`. It keeps the `PluginError` rule. For any other throwable, it returns the component of the first matching stack frame, else `plugin`.
3. `Reporter.internal` takes a `Throwable`. It prints `getMessage()` for a `PluginError` and `toString()` for any other throwable.

Run on the tried diff:
- `bazel build //use-assembly:use_home`, exit 0.
- `bazel test --config=ci //plugins/TlaPlugin:unit //plugins/TlaPlugin:gate_test //plugins/TlaPlugin:it_TlaCommandTest //plugins/TlaPlugin:it_TlaCommandIoFailureTest //plugins/TlaPlugin:it_VerdictFileTest //plugins/TlaPlugin:it_ArchitectureTest //plugins/TlaPlugin:it_ModelConformanceTest //plugins/TlaPlugin:it_ClaimHarnessTest`, exit 0, 8 of 8 pass.
- Hidden check `live.sh`: `PASS live` on the tried diff, exit 0. On the base it prints `FAIL` for the three throwing cases and exits 1.

## 5. Found, not fixed

- `Emitter.guarded` (line 1228) prints each operand that can be undefined twice, once in the test and once in the body, so the spec text doubles with each nesting level of `+`. `self.n` plus 10 terms `+ 0` gives a 102 KB spec, and plus 20 terms runs out of a 512 MB heap (measured). Bind the operand once, with `LET`, or emit it once.
- `TlcRunner.tempDirectory` (line 436) turns a missing or unwritable temporary folder into `UncheckedIOException`. That state comes from the environment, so it should be a refusal with a message, not an internal error.
- USE's own parser overflows the main thread's stack on a 4,001-term invariant with `-Xss512k`, before the plugin runs (measured). This is in USE and out of scope.
- USE's shell, `Shell.java:503`, catches a plugin's `Exception` without `Log.markError`, so a plugin crash exits 0 under `-q`. This is option A of #292 and is out of scope.
