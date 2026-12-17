# U14 fix plan

## 3. Where the change goes

Components and files, by `shape.md`. No port signature changes. `port-signatures.tsv` names no record component.

| Commit | Component | File | Change |
| --- | --- | --- | --- |
| 2 | api | `api/NoError.java` | Rename the component `generated` to `initial`. One reader in main: `TlcRunner.check`, the `dumpGraph` path |
| 3 | self-model, api | `model/tla-plugin.use`, `api/RefusalCode.java` | One `Refusal` object `ONLY_INITIAL_STATES` with the template of section 2, the enum constant between `NO_MODEL` and `ORDERED_END`. `unit_DriftTest` checks the generated file |
| 5 | api | `api/LoweredModel.java` | `record LoweredModel(Ir.Model model, Settings settings, List<OpRef> leftAlone)`, copied in the compact constructor |
| 5 | read | `read/StateLowering.java`, `read/Lowering.java` | `StateLowering.lower` returns `LoweredModel`. `run()` collects each operation where `operation(cls, op)` gives no action, with no expression body and not `init`, then removes the procedures of each `Ir.Processes`. `Lowering` returns it when no refusal was noted |
| 5 | shell | `shell/Reporter.java` | `static List<String> actions(GeneratedSpec)` and `static void scope(NoError, List<String>, LoweredModel, GeneratedSpec)` |
| 5 | shell | `shell/TlaCommand.java` | `checkWith` takes the `LoweredModel` and `GeneratedSpec` of `run`. On `NoError`: scope line, then the `ONLY_INITIAL_STATES` refusal when `distinct == initial` |
| 7 | tlc | `tlc/TlcRunner.java` | `OUTPUT_MIXED` also when the main header digest differs from the SHA-256 of the bodies |
| 9 | read | `read/Target.java`, `read/SettingsParser.java` | Six new `Target.Kind` values with no key row, and a walk over attributes, pre and postconditions, associations, association ends and enumerations |
| 11 | core | `core/Emitter.java` | The `Ir.Quant` branch of `ex` guards an undefined collection |
| 13 | test harness | `harness/ClaimHarness.java`, `StepClaims.java`, `LivenessClaims.java`, `LivenessClaimsTest.java`, `StepClaimsTest.java`, `StepRun.java` | See section 4 |

Root causes, each with the file and line on the base and the evidence that ties it to the symptom:

- #256 and the missing scope: `TlaCommand.checkWith` (line 86) calls `Reporter.verdict`, and `Reporter.verdict` (lines 29 to 41) has no branch for `NoError`. So a pass prints nothing, and nothing compares `distinct` with the initial count. Evidence: `nostep` and `cars1` exit 0 with `Next == FALSE`.
- #239: `TlcRunner.parse` line 286 builds `NoError(distinct, initial, ...)`, and line 120 copies `done.generated()`. Both paths carry the initial count, so the name is the fault, not the value. Evidence: `distinct=17, generated=1` on `Locked`, where TLC reports more than 1 generated state.
- #233 item 1: `TlcRunner.check` lines 94 to 97 compare the digest of the main header with the digest of the cfg header. Nothing reads the bodies, and the atomic file is not read at all. Evidence: S7 and S8 on the base.
- #238: `SettingsParser.parse` lines 35 to 54 visit the model, classes, operations and class invariants only. A key on any other element is never read. Evidence: `a238attr` exits 0 with the spec written. The settings table already refuses a key on a known element of the wrong kind (`SettingsTable.apply` line 137), so the fix routes the other elements through it.
- #252 quantifier: `Emitter.ex`, the `Ir.Quant` branch (line 1275), writes `\A x \in set : ...` with no guard, while the `AnyOf` branch two blocks above guards `set = Undef`. TLC then evaluates `x \in Undef` and stops with message 2111. Evidence: S11 on the base.
- #213 item 3: `StepRun.verdict` returns empty on a refusal or a TLC failure, and the `catch (AssertionFailedError)` blocks of `StepClaims.apply` and `LivenessClaims.apply` return false for a mutant. `ClaimHarness.run` does not catch an exception of the mutant run. Read.

## 4. Smallest change

In plain words:

1. Rename `NoError.generated` to `initial` and drop the comment that explains the old name.
2. Add the refusal `ONLY_INITIAL_STATES` to the self-model and the generated enum.
3. `LoweredModel` carries the operations left alone, computed in `StateLowering.run`. `TlaCommand` prints the scope line after a `NoError` and refuses the run when TLC's distinct count equals its initial count. The action names come from the `Next ==` line of the generated module. Names never come from TLC's output.
4. `TlcRunner.check` recomputes the SHA-256 of the three bodies and refuses `OUTPUT_MIXED` when it differs from the header digest.
5. `SettingsParser` hands every `@tla` key on an attribute, a precondition, a postcondition, an association, an association end or an enumeration to `SettingsTable.apply`, with a `Target.Kind` that no row accepts. The table then refuses it with `SETTING_WRONG_ELEMENT` and the kinds that the key belongs on.
6. `Emitter` writes a quantifier over a collection that can be undefined as `(IF (set) = Undef THEN Undef ELSE (\A x \in set : ...))`, as `AnyOf` does.
7. `StepClaims` and `LivenessClaims` call `StepRun.checked`, lose their `catch` blocks, and `LivenessClaims.counter` takes its spec with `orElseThrow`. `StepRun.verdict` is deleted, `StepRun.tlc` stays (`CollectionClaims` uses it). `StepClaimsTest` moves its three calls to `checked`. `ClaimHarness.run` counts a mutant run that throws as `failed`.

## Gate line

`claims live=72 pending=4 failed=0 surviving-mutants=0`. It does not change.
