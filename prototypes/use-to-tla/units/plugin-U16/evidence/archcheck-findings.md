# Findings on the U16 shape at e36635ba

Line numbers refer to `p2p/tla-plugin/shape.md` at `e36635ba`.

## Blocking

B1. Dropping a postcondition gives more behaviors, not the same ones; it is category 4, not category 1 (lines 514, 471; block-refusal rule 1). Measured on the fork's USE: class C, `x : Integer`, `inc()` does `x := x + 1` with `post small: self.x < 2`. From x = 0, the first `!c.inc()` gives x = 1; the second prints "postcondition false in operation call" and the call is undone (`?c.x` stays 1). Under the shape, `inc` stays Translated with no guard; with invariant `x < 2`, TLC reaches x = 2 and reports invariant_violated (12): a false red. With `-expect` naming the postcondition, the run passes with exit 0 while the slice has behaviors the full model lacks and loses the full model's deadlock at x = 1. Probe: archcheck/post.use, post2.soil.

B2. Deadlock and liveness verdicts on a slice can be false reds (lines 584, 650 to 657, 412; block-refusal category 3). Removing an action keeps invariant violations real but not deadlock or fairness-based violations. Deadlock: `inc()` with `pre: x < 3`, `reset()` removed by FOR_LOOP; the full model never deadlocks, the slice deadlocks at x = 3 (exit 11). Liveness: `q` sets a flag and is removed, `p` awaits the flag under WF; `<>done` holds on the full model, PROPERTY_VIOLATED (13) on the slice. Same for a fair `Refines`. RunScope applies only to NoError, so these verdicts carry no scope caveat.

B3. `tla <outDir>` without `-check` writes a partial spec with exit 0 and says nothing (lines 609 to 610, 647, 667). The scope line prints only for NoError; the verdict file adds `slice` only for a run that reaches TLC; `generated` is 0. Example: `probe-soil.use` with `op_print` removed by OUTPUT_STATEMENT; `tla out` writes the spec without it, prints nothing, exits 0. Breaks rule 4.

B4. A left-alone operation is Translated, never runs, and the run passes (lines 50, 412, 517, 541; rule 7). `leftAlone` holds kept operations no action runs (StateLowering.java 91 to 97). The walk makes them Translated; RunScope.of ignores leftAlone. Example: `inc()` with `step="call"`, `reset()` with no annotation: pass, exit 0, reset `translated`. `-expect` cannot name it. Row 517 says an operation "whose role gives no step" is RemovedByCode, which contradicts leftAlone.

B5. The package `org.tzi.use.tla.read.slice` breaks the ArchUnit rules and the shape does not state the change (line 44). R1 uses exact package names (ArchitectureRules.java:24), so read.slice classes fail R1; R2 is exact too (line 29); ComponentTable.allowedFor allows only `pkg.equals(row.pkg())` (line 50), so Lowering calling Slicer fails R2; R8 (ClosingRules.java:255) rejects the new public classes; the effect rules (ClosingRules 105, 125, 152) use the exact package so read.slice escapes them. components.tsv is generated from the self-model.

## Not blocking

N1. The walk misses processes, procedures, temporal properties, state reductions and the refinement map (References lines 488 to 496, walk line 539; Ir.Model lines 267 to 269). Example: attribute `d` removed by DERIVED_ATTRIBUTE and read by a process body: the process stays Translated and the run ends in PluginError (status 2). A temporal property has no ElementRef; dropping it would be silent (rule 8).

N2. Init projection gaps (lines 547 to 551): a top-level If that writes kept and removed elements is kept unchanged (row 2 tests only reads); a Step.await of the init body reading removed state is unchecked; References.writes of InlineCall or ProcCall is undefined (a call to a removed setup() that also writes kept state could be dropped silently); InitStatementRef.index counts USE statements while the projection walks Ir statements.

N3. Claim coverage is stale: b-15, b-16, b-39, b-41, b-46, b-47, a-21 to a-23 and b-62 now give slices, but lines 695, 742, 780 and the `Refused(code, element)` predicate still expect a refusal and no spec.

N4. `expectedButTranslated` lines have "no status" (line 609); through `Log.error` with no status, `-q` would exit 2.

N5. `ExpectedSlice(Set<ElementRef>)` builds unchecked ClassRef and OpRef in the shell (line 215 says only SettingsParser and Lowering make them), and line 412 wants elements the model does not have.

N6. `Slice` can hold a RemovedByDependency whose target is Translated; `Refs` has no type field, so "a model-level type read by a kept element" (line 541) cannot be computed.

N7. UNKNOWN_MODEL_ELEMENT has two meanings (line 460 and line 517); the codes for 2.18 and `with` over a non-Set have no row; block-refusal rule 2 names VACUOUS_RUN for an empty Init, the shape uses EMPTY_SLICE.

N8. never_enabled works per operation: a disjunction of label actions labels edges with inner names, so the outer name may be reported never-enabled (a false partial, inferred); a never-reached label is not reported; line 119's `may_use` for read lacks `com.google.common.base.Optional`, which components.tsv has.
