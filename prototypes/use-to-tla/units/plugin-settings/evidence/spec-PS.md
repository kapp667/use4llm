# Spec PS: no setting of the user is lost without a message

The TLA+ plugin is never wrong in silence. It gives the right answer, or it refuses with an explicit message. This unit applies the rule to the plugin's entry: the annotations of the model and the words of the `tla` line.

Labels: "measured" means run through the real USE shell on the base commit `8c08008`. "Read" means read in the source.

## 1. Behavior today

`counter.use`, the model of every case below unless a case says otherwise:

```
@tla(init="C::start")
model M
@tla(objects="1")
class C
attributes
  n : Integer init: 0
operations
  start()
  begin
    self.n := 0
  end
  @tla(property="always")
  done() : Boolean = self.n <= 2
  @tla(step="call")
  inc()
  begin
    self.n := self.n + 1
  end
  pre small: self.n < 2
end
constraints
context C
  inv ok: self.n >= 0
```

`script.cmd` holds `tla -check -tlc <jar> out` and `exit`. The run is `use -nogui -nr -q counter.use script.cmd`.

All rows are measured.

| Change to the model or the line | `-q` status | What the user learns |
| --- | --- | --- |
| `@tal(property="eventually")` in place of `@tla(property="always")` on `done` | 0, `pass` | Nothing. With `@tla` the run ends with 13, `property_violated` |
| The same with `@TLA`, `@Tla`, `@tlc`, `@atl`, `@tal()` | 0, `pass` | Nothing |
| `@tla()` | 0, `pass` | Nothing |
| `init="C::done"`, a query, or `init` naming an operation with no body | 0, `pass` | Nothing. The run starts from the attributes' `init` values |
| `@tla` on a data type, a signal or one of their members | 3, `partial_pass` | The element is a dead declaration. The setting is not named |
| `@tla` on an association class | as without it | Nothing. USE drops the annotation before the model exists |
| `-tlc rel.jar`, a file that exists | 4, `TLC_OUTPUT_UNKNOWN` | `unknown TLC message -1: no verdict message` |
| `tla -tlc -check out` | 0, `generated` | Nothing. The plugin takes `-check` as the jar and TLC never runs |
| `tla -chekc out`, or any other usage error | 4 | Nothing: no output and no verdict file. Without `-q`: `tla: TLA_USAGE -: usage: ...`, which does not name the word |
| `-check` with no `-tlc` | 4, `TLC_JAR_MISMATCH` | `TLC jar is missing or its sha256 is not ...`, with the site `-` |
| `constants K = 0` against `assume Pos: K > 0`, then `tla -check` | 2, verdict `refused`, `exit_status` 4 | `constants without values: K. Set them with the constants command first`, which the user just did |
| `property="eventually"` on a query of a class that the slice removes | 4 | `@tla setting Eventually[query=Account::funded] reads Account::funded, which the slice removed` |
| An attribute of type `Real` | 3 | In `tla-verdict.json`, `"code":"REAL_TYPE"` with no text |

A `-q` run prints nothing at all. `USEWriter.LoggingOutputStreamDecorator.write` drops every byte of `System.out` and `System.err` while the quiet mode is on (read).

The other cases of the class, for each row of `SettingsTable` (measured, about 90 models):

- Refused with status 4: a misspelled key, a key on the wrong element (query, operation, attribute, pre- and postcondition, enumeration, association, association end, invariant), a bad value, a name that does not resolve, and every key that is parsed but not lowered yet (`bound_T`, `view`, `actionConstraint`, `symmetry`, `property="infinitelyOften"`, `at="quiescent"` with no call records) or not supported (`refines`, `contract`, `skip`, `domain` on a class).
- Reported with status 3: a step or `calls` on an operation with no body, and a step of a class with no objects.
- Refused by USE's parser: an annotation on an operation parameter or before `existential inv`. A state machine takes no annotation.
- Without effect and without a message: a `domain_T` that no parameter needs. See section 5.

## 2. Behavior required

`usage` below stands for `usage: tla [-check] [-tlc <jar>] [-timeout <seconds>] [-expect <file>] <outDir>`. Unless a claim says otherwise, the input is `counter.use`, the line is `tla -check -tlc <jar> out`, a refusal ends the `-q` run with 4, `out/` then holds `tla-verdict.json` only, and that file holds the same code, site and message.

### PS-1. An annotation whose name is close to `tla` is refused

- Input: `@N(property="eventually")` on `done`, for N in `tal TLA Tla tl la ta tlaa tla_ tlc tlap tlaplus TLAPlus lta tea`, and `@tal()` with no key.
- Expected: `tla: SETTING_NOT_READ C::done: annotation '@N' is close to '@tla', the one annotation that the plugin reads`.
- The rule: in lower case, the name starts with `tla`, or one inserted, dropped or changed letter, or one swap of two neighbors, makes it `tla`. The keys do not matter.
- Broken variant: the comparison keeps the case.

### PS-2. An annotation of any name that holds a setting of the plugin is refused

- Input: `@atl(property="eventually")` and `@Monitor(property="eventually")` on `done`.
- Expected: `tla: SETTING_NOT_READ C::done: annotation '@atl' holds the setting property="eventually", which the plugin reads in '@tla' only`.
- The rule: `SettingsTable` would accept one key with its value on that element. With several such keys, the message names the first in alphabetical order.
- Broken variant: the rule tests the key and ignores the value. Then the third input of PS-3 is refused.

### PS-3. Every other annotation is left alone and listed (keep working)

- Inputs: `@Monitor(name="x", ignore="true", value="3")`, `@Test()` and `@probe(property="speed", step="2", view="top")` on `done`.
- Expected: status 0, `pass`. The run without `-q` prints `tla: other annotations @Monitor on C::done` after the slice line. `tla-verdict.json` holds `"other_annotations":["@Monitor on C::done"]` after `expected_translated` and before `violated`, `steps`, `message` and `refusals`.
- With no such annotation there is no line and no field, so every committed verdict file keeps its bytes.
- Readers: a person at the shell reads the line. A CI job or an agent, whose `-q` run prints nothing on a pass, reads the field.
- Broken variant: the parser does not add to the list.

### PS-4. `@tla()` with no key is refused

- Expected: `tla: SETTING_NOT_READ C::done: annotation '@tla' holds no setting`.
- Broken variant: the check on empty values is dropped.

### PS-5. A setting on a data type or a signal is refused

- Input 1: `@tla(property="eventually")` on the operation `f` of a data type `D`. Expected: `tla: SETTING_WRONG_ELEMENT D::f: @tla key 'property' is not allowed on a data type or its members; it belongs on a query`.
- Input 2: `@tla(step="call")` on the attribute `a` of a signal `S`. Expected: `tla: SETTING_WRONG_ELEMENT S::a: @tla key 'step' is not allowed on a signal or its attributes; it belongs on a class or an operation without result`.
- The rule covers the data type, its attributes, operations, pre- and postconditions, the signal and its attributes. PS-1 to PS-4 hold there too.
- Broken variant: the walk over the signals is dropped.

### PS-6. `init` names an operation with a body

- Input: `init="C::done"`, and `init="C::empty"` for an operation `empty()` with no body.
- Expected: `tla: SETTING_UNRESOLVED M: @tla key 'init' names 'C::done', which is not an operation with a body of the model`.
- Broken variant: the check on `hasStatement()` is dropped. The run passes again.

### PS-7. A relative `-tlc` path works

- `-tlc rel.jar` and `-tlc "a b/t.jar"`, both relative to the folder where USE was started: the same verdict as the absolute path, here status 0.
- `-tlc no.jar`, a missing file: `tla: TLC_JAR_MISMATCH <absolute path of no.jar>: TLC jar is missing or ...`.
- Keep working: a relative `-expect ex/e.txt` and a relative `x/y/out` resolve against the same folder, as they do today (measured).
- Broken variant: `toAbsolutePath()` is dropped.

### PS-8. A usage error names the wrong word

| Line | Expected text after `tla: TLA_USAGE `, then `: usage` |
| --- | --- |
| `tla -chekc out` | `unknown option -chekc` |
| `tla -timeout abc out`, `tla -timeout 0 out` | `-timeout abc is not an integer of at least 1`, `-timeout 0 is not ...` |
| `tla -check` | `no output folder` |
| `tla out other` | `second output folder other` |
| `tla -check out -tlc` | `-tlc without a value` |
| `tla -tlc -check out` | `-tlc followed by -check, not by a value` |
| `tla -check -tlc <jar> -expect nope.txt out` | `-expect nope.txt cannot be read` |
| `tla -expect e.txt out` | `-expect without -check` |

- Status 4. No verdict file is written, no folder is created, and a stale `tla-verdict.json` in a named folder is deleted, all as today.
- Broken variant: the site of the refusal is `Site.none()`.

### PS-9. A `-q` run prints the plugin's error lines on stderr

- Every line that `Reporter` sends to `Log.error` appears on stderr in a `-q` run, as `Error: tla: ...`: refusals, usage errors, violations, partial passes and internal errors. With two `tla` lines in one script, both print.
- A `-q` run that passes prints nothing. The plain lines (`slice`, `scope`, `deleted`, `other annotations`) and USE's own errors stay hidden, also after a plugin error line.
- The `-q` status does not change in any case.
- Reader: a CI job. A usage error has no verdict file, so stderr is the only place for its reason.
- Broken variant: the quiet mode is not switched back on. The final `check` of USE then prints.

### PS-10. The message for unset constants fits a refused `constants` command

- Input: a model with `constants K : Integer`, `assume Pos: K > 0`, and the script `constants K = 0`, `tla -check -tlc <jar> out`.
- Expected: `tla: CONSTANTS_UNSET <model>: constants without values: K. Set them with the constants command, which sets none when it reports an error`.
- Keep working: the process status is 2, because USE's own error has no status. The verdict file has `"outcome":"refused","exit_status":4`.
- Broken variant: the old text.

### PS-11. A refusal shows a setting as the model writes it

- Input: `repro/account.use`. Expected: `tla: SETTING_READS_REMOVED Account::funded: @tla setting property="eventually" on Account::funded reads Account::funded, which the slice removed`.
- `property="always"` prints in the same form, and `leadsTo` prints `leadsTo="q" on C::p`. `Slicer` prints `view="C::q"` and `actionConstraint="C::q"` for the two reductions.
- Broken variant: `Eventually.toString` is dropped.

### PS-12. `-check` with no `-tlc` says so

- Expected: `tla: TLC_JAR_MISMATCH no -tlc <jar> given: TLC jar is missing or its sha256 is not ...`.
- Broken variant: the site is `-`.

### PS-13. A removed element carries its reason

- Input: `counter.use` with an attribute `r : Real init: 0.0`.
- Expected: status 3, and in `tla-verdict.json` `{"kind":"attribute","element":"C::r","status":"removed","code":"REAL_TYPE","message":"<text>"}`. The text is the message of the first cause. An element removed through another one keeps `depends` alone.
- Broken variant: `message` is not written.

### PS-14. Keep working

- `counter.use` unchanged: status 0, `pass`, no output with `-q`, no `other_annotations`.
- `tla` gives the same outcome on each of the 381 `.use` files of the repository that hold an `@` as it did before. None is refused with `SETTING_NOT_READ` (measured on the tried diff).

### PS-15. A setting with a misspelled key is refused on an annotation of any name

- Input: `@atl(K="V")`. Expected, for `proprety="eventually"` on `done`: `tla: SETTING_NOT_READ C::done: annotation '@atl' holds the key 'proprety', which is close to 'property', a setting that the plugin reads in '@tla' only`.
- The rule: K differs from a key that the plugin knows on that element by one inserted, dropped or changed letter, by one swap of two neighbors, or by case alone, and the known key accepts V on that element.
- For `domain_T`, `bound_T` and `param_x`, only the prefix may differ. The message shows both keys in full.
- PS-1 and PS-2 come first. With several such keys, the message names the first in alphabetical order.

| Element | Refused | Known key |
| --- | --- | --- |
| `done` | `propert="always"`, `propirty="always"`, `PROPERTY="always"` | `property` |
| `done` | `leadTo="done"` | `leadsTo` |
| `inc` | `stpe="call"` | `step` |
| `inc` | `cals="2"` | `calls` |
| `inc(x : Integer)` | `parm_x="0..1"`, `paramx="0..1"` | `param_x` |
| `C` | `object="2"` | `objects` |
| `M` | `domian_Integer="0..3"`, `domainInteger="0..3"` | `domain_Integer` |
| `ok` | `a="quiescent"`, `ta="quiescent"`, `atx="quiescent"` | `at` |

Near misses that stay listed, as in PS-3:

| Element | Listed | Why |
| --- | --- | --- |
| `done` | `proprety="evntually"`, `properties="3"`, `leadTo="speed"` | The known key refuses the value, or the key is two edits away |
| `done` | `propret="always"` | Two edits |
| `done` | `stepp="call"` | `step` is not a key of a query |
| `inc` | `stop="now"`, `call="x"`, `pair="left"` | The known key refuses the value |
| `inc(x : Integer)` | `prm_x="0..1"`, `param_z="0..1"` | Two edits in the prefix. No parameter `z` |
| `C` | `object="lamp"` | `objects` takes a number |
| `M` | `domain_Integr="0..3"`, `unit="cm"` | The prefix is right and the type is unknown. `init` refuses the value |
| `ok` | the keys `a`, `t`, `as`, `it`, `ta` and `cat`, each with `true`, `3` and `home` | `at` accepts `quiescent` only |

- Broken variant: the value is not checked. Then `object="lamp"` and `it="home"` are refused.

The gate line `claims live=72 pending=4 failed=0 surviving-mutants=0` does not change.

## 3. Where the change goes

| Defect | Root cause (read) | Component |
| --- | --- | --- |
| PS-1 to PS-4, PS-15 | `SettingsParser.keys` looks up `getAllAnnotations().get("tla")` and ignores everything else, also an empty value map | `read` |
| PS-5 | `SettingsParser.read` walks classes, associations, invariants and enumerations only | `read` |
| PS-6 | `SettingsTable.init` accepts any operation. `StateLowering` ignores one with no body | `read` |
| PS-7 | `TlaCommand.Args.parse` keeps the relative path. `TlcRunner` checks the file against the JVM's folder and then starts TLC in a working folder of its own, where the path names nothing | `shell` |
| PS-8 | `performCommand` drops the text of the `IllegalArgumentException`. `parse` takes any next word as an option's value | `shell` |
| PS-9 | `Reporter` writes through `Log.error`, whose stream USE silences | `shell` |
| PS-11 | `Slicer` passes the record of the setting to the message. The records have no `toString` | `api` |
| PS-13 | `SpecWriter.entry` writes the code of the first cause only | `store` |

No port signature changes. `Settings` gains `List<String> otherAnnotations` and `RunVerdict` gains the same field. Each keeps a constructor with the old parameters, so existing tests compile. `Slicer.keptSettings` hands the list on.

## 4. Smallest change

The rule for unknown names combines the distance to `tla`, the settings the plugin would accept, and a list of the rest. Each part alone leaves a hole:

- The distance alone misses `@atl` and any other name, and passes in silence.
- The accepted setting alone misses `@tal()` and `@tal(property="evntually")`.
- A key alone, with any value, would refuse a foreign `@probe(property="speed")`.
- The list makes the rest visible. It costs one field, which appears only when there is something to list.

What the rule still misses: a far name with a key two edits away, with a bad value, or with a wrong type or parameter name after the prefix, such as `@atl(property="evntually")`. It passes with status 0 and appears in `other_annotations` only. What it refuses too much: another tool's annotation with a pair that the plugin accepts, such as `calls="3"` or `call="3"` on an operation or `object="2"` on a class, or with a name such as `@ta`. The message says what to rename.

One new refusal code, `SETTING_NOT_READ`, with the template `annotation '@{}' {}`. No existing code fits: `SETTING_UNKNOWN_KEY` and `SETTING_WRONG_ELEMENT` name a key of `@tla`.

The parts of the change:

1. `SettingsParser`, `SettingsTable`, `SettingsDraft`, `Target`: the rule, with one distance function for names and keys, the walk over data types and signals, and the check on `init`.
2. `Settings`, `RunVerdict`, `Slicer`, `TlaCommand`, `Reporter`, `SpecWriter`: the list, its line and its field.
3. `TlaCommand.Args`: the absolute jar path and one text per usage error.
4. `Reporter`: one helper that turns USE's quiet mode off for one error line and restores it.
5. `Always`, `Eventually`, `InfinitelyOften`, `LeadsTo`, `View`, `ActionConstraint`: `toString`.
6. `SpecWriter`: the message of a removed element.

### Parts outside `src/main`

- `plugins/TlaPlugin/model/tla-plugin.use`: the new refusal, the pool `objects="73"` of `Refusal`, the usage text in the refusal and in the entry's help, the text of `CONSTANTS_UNSET`, and `org.tzi.use.util.USEWriter` in `shell.mayUse`.
- Generated from it: `src/main/java/org/tzi/use/tla/api/RefusalCode.java`, `useplugin.xml`, `src/test/resources/components.tsv`, `src/test/resources/entries.tsv`.
- `src/test/resources/effect-jdk.tsv`: `org.tzi.use.util.USEWriter` is a console class.
- `plugins/TlaPlugin/README.md`: the command, its paths, and `exit_status` against the process status.
- `p2p/tla-plugin/shape.md`: the contracts of `TlaCommand`, `SettingsParser` and `Reporter`, the verdict file, and two corrections. There is no default jar. `assumption_false` is a guard.
- `.claude/skills/verify-tla-plugin-model/`: the count of refusals, 72 to 73, in `cases.tsv` and `SKILL.md`.

### Two decisions

- **No default for `-tlc`.** `shape.md` promised `tla2tools.jar` next to the plugin jar. No plan step, decision or commit implements it, test P20 asserts the refusal, the release zip holds no such jar, and rule R7 keeps the plugin from looking up its own location. The code is right and `shape.md` changes.
- **`assumption_false` stays.** USE's `constants` command checks every `assume` and keeps no value when one is false, and a later correct command sets them. So no script reaches the outcome. Claim b-5 reaches it through `ReadTestPort`, and TLC can still report it if the translation of an assumption is wrong. The table in `shape.md` calls it a guard.

### Existing tests and journeys whose text changes

The old and new texts are in `texts-PS.diff`, which passes with the tried diff. In short:

| File | New text |
| --- | --- |
| `src/test/java/org/tzi/use/tla/shell/TlaCommandTest.java` S1, `read/ModelReaderTest.java` | the PS-10 message |
| `shell/TlaCommandTest.java` S3, `shell/TimeoutShellTest.java` T3 | the usage text with `[-expect <file>]`. The site is no longer `-` |
| `shell/VerdictFileTest.java` C5 and C7 | `TLA_USAGE no output folder: usage: ...` and `TLA_USAGE unknown option -bogus: usage: ...` |
| `shell/TlaCommandTest.java` P20 | `TLC_JAR_MISMATCH no -tlc <jar> given: ...` |
| `arch/ComponentTableTest.java`, `selfmodel/expected-components.tsv` | `org.tzi.use.util.USEWriter` in the shell's row |
| `model/SelfModelGeneratorTest.java`, `selfmodel/expected-entries.tsv` | the usage text |
| `.claude/skills/verify-tla-plugin/journeys/usage/expected.txt` | `no output folder`, `unknown option -x`, `-tlc without a value` |
| `journeys/{constants-unset,generated-deleted,hand-written-kept,output-unwritable}/expected.txt` | the PS-10 message |
| `journeys/{await-in-block-refused,check-stops-before-tlc,choice-refused,constants-unset,enabled-refused,expr-refused,generated-deleted,hand-written-kept,process-refused,self-model-refused}/expected-files.txt` | new checksums: PS-13, PS-10, and the self-model itself |
| `.claude/skills/verify-tla-plugin-pipeline/pipeline_check.py` and `SKILL.md` | the usage lines with their reason, and the PS-10 message |
| `.claude/skills/verify-tla-plugin-model/mutants.tsv` and `cases.tsv` | the usage text and 73 refusals |
| `plugins/docs/tla-plugin-in-ci/check-a-model-in-ci.md` | the `message` of three removed elements, a misspelled annotation name is refused, and a relative jar path works. The guide pins USE by `USE4LLM_COMMIT` in `example/get-tools.sh`, so its readers see the new behavior only after that pin moves |
| `tools/model_status/testdata/` (`expected.json`, `tla-fail-no-sentinel.txt`) | the PS-10 message |

Prose that quotes an old text and is not in `texts-PS.diff`: `.claude/skills/verify-tla-plugin/features/tla-command.md` and the count in `.claude/skills/verify-tla-plugin-model/SKILL.md`.

The public journey to add is `.claude/skills/verify-tla-plugin/journeys/setting-not-read`.

### Results on the tried diff

All measured.

- `bazel build //use-assembly:use_home` passes.
- `bazel test //plugins/TlaPlugin:unit //plugins/TlaPlugin:it`: 58 targets. On a busy machine 50 passed. Six failed on the texts above and passed with `texts-PS.diff`. Two claim suites timed out and passed when run again.
- `//plugins/TlaPlugin:gate_test` passes, and so do the skills `verify-tla-plugin`, `-model`, `-pipeline` and `-slice` with `texts-PS.diff`. The other skills were not run.
- With PS-15, rebased on `d5bf926`: the scan of the 385 repository models with an `@` (the 381 and the four examples of the CI guide) gives the same outcome and refusal codes for each file. `//plugins/TlaPlugin:unit`, `:gate_test`, `:it_SettingsParserTest`, `:it_SlicerTest` and `//plugins/docs/tla-plugin-in-ci:guide_test` pass with `texts-PS.diff`.

## 5. Found, not fixed

- **A `domain_T` that no parameter needs has no effect and no message.** It is the default domain for parameters of type `T`. A parameter that needs a domain and has none is refused, so an unused default cannot turn a wrong run into a pass. 83 of the 102 repository models with a `domain_T` have an unused one (a text search), so a refusal is not possible.
- **USE merges repeated annotations and repeated keys, and drops the annotations of an association class.** `spec-use-duplicate-annotation.md` specifies the fix. PS-4 catches a repeated `@tla()` only when USE keeps the empty one.
- `property` on a query with parameters ends with `TLC_OUTPUT_UNKNOWN 3002: Parsing or semantic analysis failed`, status 4. The refusal belongs in `SettingsTable.booleanQuery`.
- The name of a Java class can appear in a refusal of `ExprLowering`, `BodyLowering` or `StateLowering`. `spec-main-java-names.md` lists the places.
- `SETTING_BAD_VALUE` of a `domain_T` prints the enum name, `literals of the type INTEGER`.
- `SETTING_UNRESOLVED` can print `of the model of the model`.
- Under `-q`, USE's own error lines stay hidden, such as `Assumption 'Pos' is false`. The status 2 is their only trace.
- `PARTIAL_PASS` and the slice line name the code of a removed element, not its text. PS-13 puts the text in the verdict file only.
