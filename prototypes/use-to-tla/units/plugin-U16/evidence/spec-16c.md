# Spec of U16, round 3: two corpus targets missed

Goal: the TLA+ plugin is never wrong in silence, and every element of a model gets one status. The corpus rerun at `beaeac13` (`docs/proof-chain/metrics/corpus.tsv`) misses two targets of the plan's U16 table:

1. `bart.use` and `UML2MM.use` are refused whole instead of sliced. Target: only the 7 `EMPTY_SLICE` rows are refused before TLC, and 37 rows reach TLC.
2. A run refused with `EMPTY_SLICE` writes a verdict file with no `slice` list, although the Slicer decided every status. Target: 44 of 44 rows list every element's status.

`spec-16.md` keeps every rule. This spec amends none of it; it adds claims C16c-1 to C16c-6.

Files of this spec are in `spec-16c-files/` next to it. `<TLC_JAR>` is the pinned `tla2tools.jar`. Every run uses `java -jar $USE_HOME/lib/use-gui.jar -H=$USE_HOME -nogui -nr [-q] <model> script.cmd`, with `script.cmd` holding `tla -check -tlc <TLC_JAR> out` and `exit`. A transcript is from the run without `-q`; an exit status is from the run with `-q`.

## 1. Behavior today

Measured on the Bazel-built USE home at `beaeac13`.

| Model | What it holds | Transcript (`tla:` lines) | `-q` exit | `out/tla-verdict.json` |
| --- | --- | --- | --- | --- |
| `u16c-attr.use` | attribute `Counter::n : Integer`, invariant `Counter::n: self.n * 1.0 <= 4.0`, invariant `Small: self.n <= 4`, step `tick` | `Error: tla: UNKNOWN_OPERATION Counter::n: operation <=(Real, Real) is not supported.` | 4 | `outcome` `refused`, no `slice` key |
| `u16c-op.use` | operation `tick` with `post up`, operation `bump`, invariant `Counter::tick: self.n <= 4` | `Error: tla: POSTCONDITION Counter::tick: postcondition of Counter::tick is not supported.` | 4 | `outcome` `refused`, no `slice` key |
| `u16c-empty.use` | `abstract class Counter`, attribute `n`, invariant `Small` | `EMPTY_SLICE -: the slice cannot run: NO_CLASS, the slice holds no class`, then `ABSTRACT_CLASS Counter` | 4 | `outcome` `refused`, no `slice` key |

Transcripts and verdict files: `spec-16c-files/head-<model>.txt` and `head-<model>-verdict.json`.

In the corpus, the collisions are `Train::vcm` and `Train::acm` in `bart.use` (a `Real` attribute and an invariant of the same name), and `Namespace::membersAreDistinguishable` in `UML2MM.use` (a query and an invariant of the same name). Read from the slice lists of the tried run. The brief's `Segment::track` and `Train::line` are invariants whose names match association roles, not elements, so they do not collide.

## 2. Behavior required

Gate line: U16 is outside the claim harness. It stays `claims live=72 pending=4 failed=0 surviving-mutants=0` (read, `spec-16.md` section 2).

Judge of C16c-1 to C16c-4: USE's own model. `info model` lists the attribute, operation and invariant as three elements, so the verdict file must give each one its own status, and `Small` or `bump`, which read nothing refused, must reach TLC. Judge of C16c-5 and C16c-6: the category table of `shape.md` ("Slicer") applied to the elements USE lists.

| # | Test class, target | Input | Expected | Broken variant that must fail it |
| --- | --- | --- | --- | --- |
| C16c-1 | `org.tzi.use.tla.read.slice.SlicerTest` through `ReadTestPort`, `//plugins/TlaPlugin:it_SlicerTest` | `u16c-attr.use` compiled with `Models.compile` | `Ok<LoweredModel>`. Invariant `Counter::n` is `RemovedByCode` with one cause `UNKNOWN_OPERATION`. Attribute `Counter::n` is `Translated`. `model().invariants()` holds `Small` only | `StateLowering.onElements` back to the `beaeac13` rule (site names exactly one element, else `OnModel`): the outcome is `Refused` |
| C16c-2 | `SlicerTest`, `//plugins/TlaPlugin:it_SlicerTest` | `u16c-op.use` | `Ok`. Operation `Counter::tick` is `RemovedByCode(POSTCONDITION)`, `Counter::tick::up` is `RemovedByDependency(Counter::tick)`, invariant `Counter::tick` is `Translated` and kept, `Counter::bump` is `Translated` | The `InvariantName` filter of `onElements` removed: the outcome is `Refused` |
| C16c-3 | `org.tzi.use.tla.shell.TlaCommandTest`, `//plugins/TlaPlugin:it_TlaCommandTest` | `u16c-attr.use`, `tla -check -tlc J out` | Transcript holds `tla: slice removed=Counter::n(UNKNOWN_OPERATION) omitted=none` and `tla: scope actions=Counter_new,Counter_tick invariants=Small properties=none never_enabled=none distinct_states=5 initial_states=1`. `-q` exit 3. `out/` holds `SameAttr.tla`, `SameAttr.cfg`, `tla-verdict.json`; `outcome` `partial_pass`; the `slice` list has two `Counter::n` entries, kind `attribute` status `translated` and kind `invariant` status `removed` code `UNKNOWN_OPERATION` | The same as C16c-1 |
| C16c-4 | `TlaCommandTest`, `//plugins/TlaPlugin:it_TlaCommandTest` | `u16c-op.use`, `tla -check -tlc J out` | `tla: slice removed=Counter::tick(POSTCONDITION),Counter::tick::up(depends Counter::tick) omitted=none`, `tla: scope actions=Counter_new,Counter_bump invariants=tick ... distinct_states=3 initial_states=1`. `-q` exit 3. `outcome` `partial_pass`; invariant `Counter::tick` `translated` | The same as C16c-2 |
| C16c-5 | `TlaCommandTest`, `//plugins/TlaPlugin:it_TlaCommandTest` | `u16c-empty.use`, `tla -check -tlc J out` | Transcript unchanged from today. `-q` exit 4. `out/` holds `tla-verdict.json` only, `outcome` `refused`, and `slice` lists `Counter` `removed` `ABSTRACT_CLASS`, `Counter::n` `removed` depends `Counter`, `Counter::Small` `removed` depends `Counter`, in that order | `TlaCommand.run` drops `Refused.slice()`: no `slice` key |
| C16c-6 | `SlicerTest`, `//plugins/TlaPlugin:it_SlicerTest` | Three hand-built drafts, one per `EmptySliceReason`: `NO_CLASS`, `INIT_OPERATION_REMOVED`, `INIT_USES_REMOVED` | `Refused` whose first refusal is `EMPTY_SLICE`, and `slice()` is present and lists every element of `Draft.elements` once (plus each dropped init statement for `INIT_USES_REMOVED`). No entry is `Omitted(NOT_RUN)` | `Slicer.empty` passes `Optional.empty()` for one reason: that case fails |

Kept, must keep working (judge: the same claims of `spec-16.md`):

- C16c-7: `TlaCommandTest.C9_aModelWithNoClassIsRefusedAsAnEmptySliceWithItsReason` and `S5_...` keep their transcript and exit 4. `u16-empty.use` has no element, so its verdict file gains `"slice": []`. No existing assertion reads it.
- C16c-8: `ChoiceRefusalsTest` and the `choice-refused` journey keep their transcript: `TlaCommand` prints no slice line on a refusal.
- C16c-9: a refusal raised outside `invariants()` whose site names one element keeps landing on it (every `SlicerTest` and `ModelReaderTest` case of `spec-16.md`).

Existing tests whose output changes: none fails. `TlaCommandTest.C9` and `S5` now find a `slice` key in the verdict file, which they do not assert. Measured: `bazel test --config=ci` on `:unit`, `:gate_test` and `:it` on the tried diff (section 4).

Corpus target (measured on the tried diff, `corpus-16c.tsv`): 37 rows with `reached_tlc` `yes`, the 7 `EMPTY_SLICE` rows refused before TLC, 44 rows with a `removed` count (a `slice` list), 0 disagreements of `judge_slice`. `bart.use` and `UML2MM.use` now reach TLC (`ONLY_INITIAL_STATES`, the same refusal as the other `objects`-less rows).

## 3. Where the change goes

Defect 1. Root cause: `StateLowering.onElements` (`read/StateLowering.java`, line 134 at `beaeac13`) maps a refusal to an element by `r.site().element()`, a string. `ElementRef.toString` prints an invariant as `Class::name`, exactly as it prints an attribute or an operation of that class. With two elements on one site string, `named.size() == 1` fails, the refusal becomes `OnModel`, and `Slicer.slice` refuses the whole model (line 72). Evidence: the three elements that share a printed name in bart and UML2MM are an invariant and an attribute or a query; the tried diff, which changes only this mapping, turns both rows into slices.

Defect 2. Root cause: `Slicer.empty` (`read/slice/Slicer.java`, line 376) returns `Refused` with refusals only, and `TlaCommand.run` sets `slice` only on `Ok` (`shell/TlaCommand.java`, line 116). `RunVerdict`'s comment states that rule ("slice is present when the model reader returned Ok").

Type changes, against `shape.md`:

- `Refused<T>` (section "Outcomes", line 221) becomes `record Refused<T>(NonEmptyList<Refusal> refusals, Optional<Slice> slice)`, with a constructor `Refused(NonEmptyList<Refusal>)` that sets `Optional.empty()`. Why: `ModelReader.read` returns `Outcome<LoweredModel>`, and an empty slice has no `LoweredModel` to carry its statuses. Only `Slicer` sets `slice`. Every other call site keeps the one-argument constructor.
- "Slicer", Output: an `EMPTY_SLICE` refusal carries the `Slice` of every element in `Draft.elements`, with no `Omitted(NOT_RUN)`, because no kept element runs.
- `RunVerdict`: `slice` is present when the reader returned `Ok`, or `Refused` with a slice.
- `Site` keeps its type. The element kind is not added to `Site`: only `invariants()` raises refusals whose site can be an invariant, so `Refusals` records the element being lowered instead (package-private, `read`).

## 4. Smallest change

Tried diff: `fix-16c.diff`, under `src/main` only, on `beaeac13`.

- `Refusals`: a field `owner`, set by `enter(ElementRef)` and cleared by `leave()`, and a list that records the owner of each refusal; `owner(int index)` reads it. The dedupe key includes the owner, so an invariant's refusal is never swallowed by an identical one raised earlier on an attribute of the same name.
- `StateLowering.invariants()`: `enter(InvariantName)` at the start of each invariant, `leave()` at the end.
- `StateLowering.onElements`: a refusal with an owner goes `OnElement(owner)`. Otherwise the candidates are the elements of its site other than `InvariantName`; exactly one gives `OnElement`, else `OnModel`.
- `Refused`: the `slice` component above.
- `Slicer`: `empty` takes the `Optional<Slice>`; `decided(...)` builds it from `removed`, `omitted` and the dropped init statements, with no `NOT_RUN`. The `INIT_USES_REMOVED` refusal of `project` gets its slice at the caller.
- `TlaCommand.run`: on `Refused`, `slice = refused.slice()`.

Run on the tried diff, in a scratch worktree:

| Command | Exit |
| --- | --- |
| `bazel build //use-assembly:use_home` | 0 |
| `bazel test --config=ci //plugins/TlaPlugin:unit //plugins/TlaPlugin:gate_test //plugins/TlaPlugin:it` (holds `it_SlicerTest` and `it_TlaCommandTest`) | 0, 54 of 54 pass |
| `python3 -I docs/proof-chain/metrics/corpus.py <repo> <home> <work> <TLC_JAR>` | 0, `corpus-16c.tsv` |
| `hidden/live.sh <home> <TLC_JAR> <work>` | 0, `PASS live`, `hidden/live-16c.txt` |
| the three models of section 1 | C16c-3, C16c-4, C16c-5 as stated; `spec-16c-files/tried-*` |

C16c-1, C16c-2 and C16c-6 are unit claims for the test writer; the runs above back their expected statuses.

## 5. Found, not fixed

- The console line `tla: slice removed=Counter::n(UNKNOWN_OPERATION)` and `PARTIAL_PASS the run did not cover Counter::n` do not say which `Counter::n` they mean when an attribute and an invariant share the name. The verdict file has the `kind`; the console does not.
- `Refusals.refused(String)` matches by site string, so `ENABLED_OF_REFUSED_STEP` treats a refused invariant named like a process as a refused process. Inferred from the code, not run, and not seen in the corpus.
