# Handover inventory of the USE to TLA+ prototype

This file is the inventory of step 3 of `.claude/skills/prototype-to-production/playbook.md`. It holds what the prototype learned that no check of the handover fits yet. The production plugin generates a TLA+ spec from a transformed USE model and is never wrong in silence. Each row exists so that a production agent does not repeat a mistake the prototype made.

How to read the rows:

- "Log row N" is line N of `prototypes/use-to-tla/tla-protocol-log.tsv`. "Run log" is `p2p/tla-plugin/decisions.tsv`.
- "plugins#N" is an issue of kapp667/use4llm-plugins. "fork#N" is an issue of kapp667/use4llm.
- "tla.md rule N", "pluscal.md rule N" and "tlc.md rule N" are rules of the `tla-reference` skill. Each rule has an example that `check.sh` runs on the pinned jar.
- "Judge" means a hand-written TLA+ or PlusCal spec that states the expected result. "Toy" means a small USE model that a judge mirrors.
- In the Check column, "gate" names a check that step 7 must build. "No check fits" gives the reason.
- `doubtful-a.md` and `doubtful-b.md` give the verdict on each doubtful judge of scopes a and b.

## 1. Decisions to keep

The production build keeps each decision below. A change to one needs a new log row with its class, per use-mode's "Decide without asking".

| # | Decision | Log row | Failure it prevents | Check |
| --- | --- | --- | --- | --- |
| 1.1 | The transformed USE is the reference. A hand-written TLA+ or PlusCal judge checks it independently. USE 7.5 and the ModelValidator are not the reference. | 6, 10 | Making the spec match USE 7.5 would have kept `any` as a free pick and hidden the disagreement with `CHOOSE` that U4b measured. | Step 8 differential check. Every crossing judge has an `independent` verdict in `evidence/judges-a.tsv` and `judges-b.tsv`. |
| 1.2 | A TLA+ spec is generated from the USE model and never edited by hand. | 6 | A hand-patched spec passes TLC while the model it claims to mirror says something else. Log row 54 removed the one hand patch the prototype had. | Gate: the plugin regenerates each spec in CI and fails on any byte difference from the committed copy. |
| 1.3 | Only the proved scope goes to production. Every construct the verdict lists as unproven stays an explicit refusal. | Run log, owner consent row | A construct with no judge, such as a non-process call with two or more steps under a refinement map, would be translated with no evidence that it means the same thing. | Gate: one refusal test per row of section 2. |
| 1.4 | Objects of a class are a finite pool of TLC model values. An attribute is a function from the pool to values. An unassigned attribute holds a dedicated model value for OCL's undefined value. An association is a set of tuples. | None. Read from the encoding table that crosses as knowledge | Encoding undefined as a number or a string makes `1 = undefined` an error in TLC or a false equality. A model value equals only itself (tlc.md rule 26). | `tla-reference` tlc.md rules 25 and 26. Gate: a judge that reads an unassigned attribute and an undefined navigation. |
| 1.5 | A precondition is a guard when a settings step calls its operation, and an obligation when an operation body calls it. | 15, 22 | Treating every precondition as a guard turns a failed nested call into a disabled step. TLC then reports no error where USE reports a failed call. | Gate: a toy with a body call whose precondition is false. USE fails the step, and the generated spec must fail it too. |
| 1.6 | Labels cut an operation body into steps, as PlusCal labels do. USE does not pause a call between two labels. | 14 | Letting USE pause a call at every label needed a second checker model and left two unknowns that log row 14 removed. | Fork skill `verify-label-transparency`: a label changes nothing in USE. |
| 1.7 | A call runs through an `await` whose condition holds, in the same step. It stops at the `await` only when the condition is false. | 85, 88 | With an invented boundary at each `await`, `busy := true; await true; busy := false` showed TLC a state with `busy` true that USE never shows. An invariant `idle` then failed in TLC only (plugins#196). | Fork skill `verify-await`. Gate: the busy toy above with its invariant. |
| 1.8 | In a process body, an `await` must open its step. An `await` after another statement of the same step is refused. The message tells the author to put a label right before the `await`. | 96 | USE keeps what the step ran before a false `await`. PlusCal blocks the whole step (pluscal.md rule 2). The two readings reach different states with no error. | pluscal.md rule 2. Gate: a refusal test with an assignment before an `await`. |
| 1.9 | A process set is a class with exactly one operation marked `process`. `fair process` gives weak fairness and `fair+ process` gives strong fairness. Each instance that exists in the initial state is one process, and `self` is that instance. | 90, 92 | A top-level process declaration needed a new model element, and its process ids could clash across sets (pluscal.md rules 9 and 10). | Fork skill `verify-process`. Gate: a two-process race toy with a PlusCal judge. |
| 1.10 | Any construct that can create an instance of a process class after the initial state is refused. The check follows every chain of calls from every settings step and every process operation, the `init` operation included. | 93, 97 | USE makes a late instance a process. PlusCal fixes its process set in `Init`. The first version skipped the `init` operation by name, so a step that called it created processes in silence (U9a blind check, finding 1). | Gate: a refusal test where the creation sits two calls deep, behind the `init` operation. |
| 1.11 | A spec with processes ends `Next` with a stuttering step that is enabled only when every process is done. | 98 | Without it, TLC with deadlock checking on reports a deadlock when all processes finish. PlusCal does not (pluscal.md rule 27). | pluscal.md rule 27. Gate: a terminating two-process toy with deadlock checking on. |
| 1.12 | Inside a process step, a call to an operation that holds a label is a PlusCal procedure, with one frame per procedure and a stack of return points per process. | 101, 102 | Inlining a labelled callee would merge its steps into the caller's step and lose interleavings. | Gate: the procedure toys with their PlusCal judges (39 and 19 states, section 6). |
| 1.13 | A procedure call on an undefined receiver fails the caller's step, and the process stays at its label. | 106 | The generated spec entered the procedure and stuck at its first label, while USE failed and undid the step. TLC reported no error (U9b blind check, finding 1). | Gate: a toy with an undefined receiver. |
| 1.14 | PlusCal labelling rules 18 and 19 are checked at compile time on every branch of every process and procedure body. | 104 | USE checks the rules only on a call that runs (fork#40). A call in a branch that never runs would pass USE and break the translation. | pluscal.md rules 18 and 19. Gate: a refusal test with the call in a branch that the toy never takes. |
| 1.15 | A model-level `refines atomic` clause with `map C::a = e` lines declares that the labelled reading of the processes refines their atomic reading. The spec instances the atomic module with the mapped state and checks `PROPERTY Refines`. | 108, 109 | A refinement written as an annotation gave USE no side to compare with TLC's verdict. | Gate: the lock toy with and without the map, and the race toy, against their judges. |
| 1.16 | Under `refines atomic`, every settings step that is not a process operation is refused. | 112 | Copied settings steps became actions of the atomic spec. A process step whose effect matched such a step passed `PROPERTY Refines` while USE refused it (U9c blind check, finding 1). | Gate: the toy of that finding, with a non-process `bump()` step. |
| 1.17 | `either` is the union of its branches' results. `with v in S` is the union of its body's results over `S`. An empty range, an undefined range or a false `await` in a branch disables that choice. | 116 | A translation that writes one result per statement cannot express a choice inside a sequence, so a branch would be dropped. | pluscal.md rules 6 and 7. Gate: the `either` and `with` toys, compared on full states (plugins#213). |
| 1.18 | `S->any(x \| p)` on a Set or a Bag is undefined with no match, `CHOOSE` with exactly one match, and an explicit TLC error with several. | 120, 125 | USE accepted `Set{17, 33, 100}->any(x \| x > 1) = 33` while TLC's `CHOOSE` picked 17 and reported the invariant violated (U4b blind check, finding 1). | tla.md rule 7. Gate: that three-element set, and an empty match. |
| 1.19 | `p.oclIsEnabled()` means `ENABLED` of p's step. A step that fails and is undone counts as disabled. The plugin translates it only inside an invariant. | 127, 128, 132 | When a failed step was an error in USE, USE gave N/A while the spec gave FALSE and TLC passed (U7 blind check, finding 1). | tla.md rule 18. Gate: the lock toy (9 states) and the failing-lock toy (5 states). |
| 1.20 | A Map literal and `put` are written as `k :> v` joined by `@@`, never with `EXCEPT`. `get` on a missing key is undefined. | 135, 136 | `[m EXCEPT ![k] = v]` on a missing key returns `m` unchanged with no error (tla.md rule 8). A bare `m[k]` on a missing key stops TLC, while USE returns undefined. | tla.md rules 8, 9 and 21. Fork skill `verify-map`. |
| 1.21 | `s->functions(t)` is `[s -> t]`. It is undefined when `s` or `t` holds an undefined element. It fails with an explicit error past 65536 maps, and the size guard applies only when `s` is not empty. | 141, 143, 144 | Two empty sets stopped TLC on `0^0`, while USE gives `Set{Map{}}` (U6 blind check, finding 1). | Gate: `functions` on two empty sets, on 16 maps, and on 2^32 maps. |
| 1.22 | `Set(T)->powerset()` is `SUBSET`. Both USE and the spec fail with an explicit error above 16 elements. | 68 | A larger receiver would run TLC out of memory with no message tied to the model. | Fork skill `verify-powerset`. Gate: 16 and 17 elements. |
| 1.23 | Model constants and `assume` become `CONSTANTS` and `ASSUME`. | 70 | A spec that drops `ASSUME` checks values that USE refuses. | Fork skill `verify-constants`. |
| 1.24 | A `VIEW` is never written next to an `INVARIANT`, a multiplicity check or a postcondition check. | 87 | TLC does not check an invariant on a state whose view it has already seen, so an invariant on a variable the view drops passes in silence (tlc.md rule 6). | tlc.md rule 6. Gate: lint every generated configuration. |
| 1.25 | `tla2tools.jar` is pinned to release `tla2tools-2.0-2026-11-28`. | 73 | TLC v1.7.4 misses the liveness violation that the locked-transfer judge expects. The rolling v1.8.0 build changes with each upstream build. | CI checks the jar's sha256 before any run. |
| 1.26 | Separate agents write the spec, the tests and the code of a change to USE. The lead runs the new tests on the spec's tried diff before the implementer starts. | 26, 28, 133 | A test writer typed expected shell lines by hand twice. Each was found only after an implementer ran (U4a t240, U7 t244 and t245). | `ci/check-role-split.sh` in the fork. The tried-diff gate of use-mode. |

## 2. Refusal boundaries

The plugin refuses each construct below with an error that names the construct and the reason. A warning followed by a spec counts as silent. Each refusal stays until a judge proves the construct.

| # | The plugin refuses | Meaning of the message | Source | Failure it prevents | Check |
| --- | --- | --- | --- | --- | --- |
| 2.1 | An operation other than `init` that can create an instance of a process class, at any call depth | Processes are fixed in the initial state | Log rows 93, 97 | Section 1.10 | Gate: refusal test per path |
| 2.2 | A `step new` or `step new C call op` on a process class | Same as 2.1 | Log rows 93, 97 | Section 1.10 | Gate: refusal test |
| 2.3 | A process class with no `init` operation | The initial process state is undefined | Log row 93 | A process with no initial program counter | Gate: refusal test |
| 2.4 | A pre- or postcondition on a process operation | PlusCal has no contract on a process | Log row 93 | A contract that USE checks and TLC ignores | Gate: refusal test |
| 2.5 | A local or a program counter whose name clashes with an attribute | Two variables would share one name | Log row 93 | One variable silently overwriting the other | Gate: refusal test |
| 2.6 | An `await` that does not open its step in a process body | Put a label right before the `await` | Log row 96 | Section 1.8 | Gate: refusal test |
| 2.7 | An unlabelled `while` that holds an `await` | The loop would run inside one step | Log row 88 | A loop that TLC runs atomically and USE runs across steps | Gate: refusal test |
| 2.8 | An `await` inside a `for` loop, and an `await` inside a nested block | No judge covers these forms | Log row 85, verdict "What stays unproven" | An unjudged step boundary | Gate: refusal test |
| 2.9 | Recursion, a procedure with a result type, and a tail call that ends a procedure body | PlusCal procedures return no value, and no judge covers recursion | Log row 103, verdict | A stack pop that assumes no recursion (plugins#204, item 3) | Gate: refusal test per form |
| 2.10 | A procedure call that can run more than one operation, two operations with a procedure's name, and a procedure named by a `calls` line | The callee must be one known operation | Log row 103 | A call that binds to the wrong body | Gate: refusal test |
| 2.11 | A call that breaks PlusCal labelling rule 18 or 19 on any branch | The statement after the call or the `if` needs a label | Log row 104 | Section 1.14 | pluscal.md rules 18 and 19 |
| 2.12 | `refines atomic` together with a refinement annotation, a labelled operation named by a `calls` line, or a non-process operation that holds a label | No judge covers procedures under a refinement map | Log row 110 | An unjudged refinement | Gate: refusal test |
| 2.13 | Under `refines atomic`, a settings step that is not a process operation | The atomic reading covers process steps only | Log row 112 | Section 1.16 | Gate: refusal test |
| 2.14 | A refinement onto another model, a map of a program counter or a local, a map over an association | USE refuses these at compile time | Log row 108 | A map that reads state OCL cannot read | Fork tests of the refinement clause |
| 2.15 | A non-process operation with two or more steps under a refinement map | No run shows it refining | Verdict "What stays unproven" | An unproved refinement claim | Gate: refusal test |
| 2.16 | `either` or `with` outside a process step, in an `init` operation, in an inlined call, or in an operation with a result | A choice needs a process step to number it | Log rows 115, 117 | A choice that USE fails and TLC takes | Gate: refusal test per place |
| 2.17 | `either` or `with` in a non-process operation of a process class | Same as 2.16 | plugins#214 | The prototype tested the class, not the operation, and wrote neither a refusal nor a translation | Gate: refusal test with a helper operation |
| 2.18 | A label or a `goto` inside an `either` branch or a `with` body, and `with` over a collection that is not a Set | PlusCal forbids a label in a `with` body (pluscal.md rule 20) | Log rows 115, 117 | A spec that PlusCal itself would reject | pluscal.md rule 20 |
| 2.19 | `any` with several matches, as an explicit TLC error at check time | USE and TLC may pick different elements | Log row 125 | Section 1.18 | Gate: three-match toy |
| 2.20 | `oclIsEnabled()` outside an invariant, on a class with subclasses, and on a process that has a refused step | Only the invariant form is proved | Log row 128 | A disjunct dropped in silence from `ENABLED` | Gate: refusal test per form |
| 2.21 | A Map comprehension `Map{p in S \| e}`, the empty Map literal, and a settings step with a Map parameter | No judge covers these, and a Map parameter has no finite domain | Log row 139, plugins#220 item 3 | An unjudged function construction | Gate: refusal test |
| 2.22 | `powerset()` on more than 16 elements and `functions()` past 65536 maps, as explicit errors in USE and TLC | The size limit is reached | Log rows 68, 144 | Section 1.22 | Gate: limit and limit plus one |
| 2.23 | A `VIEW` next to an `INVARIANT`, a multiplicity check or a postcondition check | A view hides invariant violations | Log row 87 | Section 1.24 | tlc.md rule 6 |
| 2.24 | A `VIEW` next to deadlock checking | A view may merge a deadlocked state with a live one | plugins#199, inferred, no probe | A missed deadlock | Gate: refusal test until a probe settles it |
| 2.25 | Fairness on the environment's own creation steps | The plugin cannot state it | Protocol "Proof-of-concept verdict", known limits | A liveness pass that assumes fairness the spec lacks | Gate: refusal test |
| 2.26 | A `Real` attribute or expression | The chain has no Real encoding | `analysis/recommendations.md`, "Document each semantic gap" | A rounded value compared as exact | Gate: refusal test |
| 2.27 | A model whose generated initial predicate admits no state | An empty initial state set makes TLC print "No error has been found" | Protocol phase 2, "Found on the way and not fixed"; tlc.md rule 1 | A vacuous pass | Gate: the plugin reads TLC's distinct-state count and fails on 0 |

## 3. Tool traps

Pinned versions, read from the plugins CI workflow on `TLA+`:

- `tla2tools.jar` release `tla2tools-2.0-2026-11-28`, upstream revision 40a7882, sha256 `df7cef5d37bcca879817424c001696e07fd094d68a72690449af3045fd972469`.
- USE 7.5.0 binary zip, sha256 `9b5a49d1d2345e65d1da8518008887e8bc12df388b6eef08228c5a1052618d10`.
- Java 21, Temurin distribution.
- The fork's `TLA+` branch at `a7888fc`, which holds every change to USE in the stays bin.

| # | Tool | Trap | Failure it caused or prevents | Check |
| --- | --- | --- | --- | --- |
| 3.1 | TLC | Versions differ in verdicts with no error. v1.7.4 misses a liveness violation that the pinned build finds. | A green run on the wrong jar | sha256 check in CI (section 1.25) |
| 3.2 | TLC | `[f EXCEPT ![k] = e]` with `k` outside the domain returns `f` unchanged | A lost Map update (section 1.20) | tla.md rule 8 |
| 3.3 | TLC | `f @@ g` keeps `f`'s value on a shared key, so argument order decides `put` | `put` that keeps the old value | tla.md rule 9 |
| 3.4 | TLC | `CHOOSE` is deterministic and need not pick what USE's `any` picks | Section 1.18. plugins#216 measured different picks on some sets | tla.md rule 7 |
| 3.5 | TLC | Applying a function outside its domain, and `CHOOSE` with no match, stop TLC with an error | A TLC error where USE returns undefined | tla.md rules 21 and 22 |
| 3.6 | TLC | A `VIEW` skips invariant checks on states whose view was seen | Section 1.24 | tlc.md rule 6 |
| 3.7 | TLC | `CHECK_DEADLOCK FALSE` and the `-deadlock` flag hide a guard translated into a disabled action | The U4b judge ran with the check off (plugins#217) | tlc.md rules 12 and 13 |
| 3.8 | TLC | An empty initial state set prints "No error has been found" with 0 distinct states | A vacuous pass | tlc.md rule 1 |
| 3.9 | TLC | `0^0` stops TLC, and `2^32` stops it with "Overflow when computing 2^32" before any `Assert` message | The `functions()` guard gave the wrong error (U6 blind check, findings 1 and 2) | Gate: section 1.21 |
| 3.10 | TLC | `CONSTRAINT`, `ACTION_CONSTRAINT`, `SYMMETRY` and `VIEW` make liveness results unsound | A liveness pass on a cut graph | tlc.md rules 4, 8, 9 and 10 |
| 3.11 | TLC | A state predicate under `PROPERTY` checks the first state only | An invariant that never ran past `Init` | tlc.md rule 5, tla.md rule 1 |
| 3.12 | TLC | `VIEW`, `SYMMETRY` and constraints lower the distinct-state count | A count that drops for the wrong reason | tlc.md rules 1 and 23 |
| 3.13 | TLC | With more than one worker, trace and `Print` order varies | A flaky comparison of printed values | tlc.md rule 31 |
| 3.14 | SANY | `Assert` and `PrintT` need `EXTENDS TLC`, or SANY reports ``Unknown operator: `Assert'`` | A generated spec that does not parse | pluscal.md rule 31 |
| 3.15 | SANY | A bulleted `/\` or `\/` list ends at the first token left of its bullets, which changes the formula with no error | A generated conjunct that falls outside its list | tla.md rule 13 |
| 3.16 | SANY and TLC | Prefix minus binds looser than `\div`, `\div` rounds toward negative infinity, and `a % b` is in `0..b-1` | Integer results that may differ from OCL's `div` and `mod` on negative operands. Inferred, not measured | tla.md rules 10 and 11 |
| 3.17 | USE | USE exits 0 after a command file in which a statement failed (fork#27) | A harness that reads the exit code takes a failure as a pass | Gate: every check reads USE's output for error lines |
| 3.18 | USE | `check` ends with "0 failures" when an invariant's evaluation throws, and prints the invariant as N/A (fork#28) | A failed invariant read as a pass | Gate: every check counts N/A as a failure |
| 3.19 | USE | An `init` or `derive` expression that throws stores an undefined value and prints nothing (fork#29) | A judge comparison against a wrong USE state | No check fits in the plugin. The fix belongs in USE, through use-mode's three roles. |
| 3.20 | USE | A `for` loop over an undefined collection runs no iteration and reports no error (fork#43) | An undefined loop source read as empty | Gate: the plugin refuses or guards a `for` whose source can be undefined |
| 3.21 | USE | A failed precondition at the end of a command file leaves the shell waiting on stdin (fork#30) | A check that hangs until its timeout | Gate: every USE run has a timeout and fails on it |
| 3.22 | USE | `step p` empties the undo stack (fork#47), an object named `on` cannot be stepped (fork#36), and an operation named `set` cannot be called from the shell (fork#33) | A toy that cannot be driven as written | No check fits. Toy authors avoid these names and do not undo across a step. |
| 3.23 | USE | The `bin/use` launcher of the 7.5.0 zip has CRLF line endings and fails under bash (fork#16) | A harness that cannot start USE | Run `java -jar lib/use-gui.jar -nogui` |
| 3.24 | Maven | `mvn test` skips the JUnit 4 classes of use-core (fork#4) | A test suite that reports green without running | Gate: step 7 compares the count of tests run with the count written |
| 3.25 | Disk | The full prototype CI wrote about 3.5 GB | A container that runs out of disk mid-run | No check fits. Delete each step's output once it passes. |

## 4. Known mistakes

The prototype's blind checks and reviewer passes kept finding these defect classes. Step 7 turns each class into a gate.

| # | Defect class | Examples | Gate for step 7 |
| --- | --- | --- | --- |
| 4.1 | A USE result that is undefined or a failure has no TLA+ counterpart, so the spec gives a value, a stuck state or nothing | A Map update on a missing key (log row 135). An undefined receiver entering a procedure (U9b, finding 1). A failed step that USE read as an error and the spec as disabled (U7, finding 1). `functions()` with an undefined element (log row 141). | Every translated construct has a judged case with an undefined input and a judged case with a failing step. |
| 4.2 | A step boundary in one reading that the other reading lacks | The invented boundary at a holding `await` (plugins#196). An `await` in the middle of a process step (U9a, finding 2). An author label right before an `await` (plugins#198). | Judges compare full states with the program counter, on a toy with an assignment before an `await` and a label before an `await`. |
| 4.3 | A refusal or guard that tests a nearby property instead of the real one, so an indirect path gets through | A guard on the class instead of the operation (plugins#214). The `init` operation skipped by name (U9a, finding 1). Settings steps copied into the atomic reading (U9c, finding 1). A misleading refusal for a labelled callee behind an unlabelled one (plugins#202). | Each refusal has a probe that reaches the refused construct through a call chain, the `init` operation and a helper operation. |
| 4.4 | A nondeterministic USE choice mapped to a deterministic TLA+ choice | `any` against `CHOOSE` (U4b, finding 1, plugins#216). | A probe with several matches where the picks differ must end in an explicit error. |
| 4.5 | A TLC configuration that turns a failure into a pass | `VIEW` next to an invariant (plugins#195). Deadlock checking off (plugins#217). No terminating step (U9a, finding 3). An empty initial state set. | Lint every generated configuration, and fail any run with 0 distinct states or a count off its judge's. |
| 4.6 | A size or arithmetic limit that differs between USE and TLC | `0^0` (U6, finding 1). `2^32` overflow (U6, finding 2). | Probes at the empty input, at the limit, and at the limit plus one. |
| 4.7 | A check too weak to fail on a broken translation | A judge that restates the translator's formula (U5, finding 1). Compared counts after a projection (plugins#213, #200). A regex on the generated text (U6, finding 3). Only constant and identity refinement maps (plugins#208). No judge for nested calls (plugins#204). Hidden checks that exit 0 on a failed case (plugins#230). | The step 7 fail rules of the playbook. Each check runs on its broken variant and must exit non-zero. |
| 4.8 | The model read as text instead of as USE's parsed model | A `map` over two lines left text behind (plugins#207). The model read from a file named after it in the working directory (plugins#201). A probe that fails with a compile error of an intermediate model (plugins#191). | Tests with a clause over several lines and a run from another directory. The plugin reads only the model USE compiled. |
| 4.9 | An expected output typed by hand instead of measured | Hand-typed shell lines in U4a and U7 tests (log row 133). | The tried-diff gate of use-mode, before every implementer. |
| 4.10 | A refusal that shows only in a side file and not in the command's output | A refused `VIEW` listed in a results file while the console said "0 refused" (plugins#200, item 3). A refused step missing from the summary (plugins#220, item 3). | Each refusal test reads the command's own output. |

## 5. Open issues

`fix` means the production build must close the issue before step 8. `carry` means it stays open and the production build works around it with the named check. `drop` means it has no bearing on the production plugin.

| Issue | Mark | Reason |
| --- | --- | --- |
| plugins#230 | fix | Production checks must exit non-zero on a failed case. Class 4.7. |
| plugins#229 | drop | A stray file in prototype records. Step 9 archives them. |
| plugins#228, #227, #222, #211, #206 | drop | They concern prototype scoring scripts and tables that do not cross. |
| plugins#226 | fix | The production claim list must state that `ENABLED` is covered in invariants only, and refused elsewhere. |
| plugins#223 | fix | The `functions()` overflow message must match USE's limit message. The other three items are checks for step 7. |
| plugins#220 | fix | The `put` judge must come from the spec, not from the translation. A refused Map parameter must show in the output. |
| plugins#217 | fix | The production `any` judge runs with deadlock checking on. |
| plugins#216 | carry | The refusal of several matches (section 2.19) covers it. The pick difference stays a property of the tools. |
| plugins#214 | fix | Refusal 2.17 must exist. |
| plugins#213 | fix | Compare full states, or state a projection in the claim. |
| plugins#212 | fix | Add a probe with an assignment before an `await` or a `with` range in the same step. |
| plugins#208 | fix | Add a refinement map that reads the state through `self`. |
| plugins#207 | fix | Class 4.8. Reading the parsed model closes it. |
| plugins#204 | fix | Add judges for nested calls, a return to a loop label and a `goto` after a call, or refuse those forms. |
| plugins#202 | fix | A refusal message must name the real cause. |
| plugins#201 | fix | Class 4.8. |
| plugins#200 | fix | Item 3 is class 4.10. Items 1 and 2 are weak checks for step 7. |
| plugins#199 | fix | Refusal 2.24 until a probe settles it. |
| plugins#198 | fix | Decide whether an author label right before an `await` is a boundary. Log the decision and judge it. Class 4.2. |
| plugins#191 | fix | The probe must translate or end in a refusal that names its cause. |
| plugins#190 | fix | The production plugin has one command, and it translates model constants. |
| plugins#194, #192 | drop | An unrelated CI job that lacks a secret. |
| plugins#189 | carry | Fixed on `TLA+`. It stays open for `develop`. |
| plugins#76 to #185 that concern the ModelValidator (#76, #78 to #82, #84 to #87, #91, #93 to #97, #99, #101, #102, #106, #111 to #113, #115, #130, #140, #144, #145, #149 to #151, #154 to #157, #160, #161, #163, #164, #166 to #169, #171, #173, #180, #183, #185) | drop | The ModelValidator stays outside the TLA+ work. The issues stay open on their own track. |
| fork#49 | carry | Two state copies in USE can drift. Step 7 reruns `verify-process` on any change to either copy. |
| fork#48, #34, #33, #32, #31, #18 | carry | Shell output and command defects that change no TLA+ verdict. |
| fork#47, #36 | carry | Trap 3.22. |
| fork#45 | fix | The `verify-process` refusal count moved from 4 to 2 with no traced cause. Explain it before step 7 trusts that skill. |
| fork#43 | carry | Trap 3.20. |
| fork#41 | carry | `info model` and the refinement error message. No verdict depends on them. |
| fork#40, #37 | carry | The plugin checks labelling rules at compile time (section 1.14). |
| fork#39 | fix | A failed process step leaves held procedure calls marked failed, so USE, the reference, can hold a wrong state after an undo. |
| fork#38 | fix | No test covers a process step that fails at run time. Class 4.1 needs it. |
| fork#35 | carry | Refusal 2.1 covers it in the plugin. |
| fork#30 | carry | Trap 3.21. |
| fork#29 | carry | Trap 3.19. |
| fork#28 | carry | Trap 3.18. |
| fork#27 | carry | Trap 3.17. |
| fork#16 | carry | Trap 3.23. |
| fork#4 | carry | Trap 3.24. |

## 6. Numbers

A binding number must hold on the production build. TLC's distinct-state count of a full breadth-first run does not depend on the worker count, so its noise floor is 0 (inferred, no repeated runs on file). A binding state count fails on any difference unless a log row names a decision that changed it. Each count comes from `p2p/tla-plugin/evidence/verdict.md`, where each has a rerun command.

| # | Number | Binding or free | Fail threshold | Noise floor | Check |
| --- | --- | --- | --- | --- | --- |
| 6.1 | Top-level `await` toy: 12 states of (n, started, got) | binding | Any difference | 0 | Judge |
| 6.2 | `await` at any depth: 13 states for the looping consumer, 6 for an `await` in an `if` branch | binding | Any difference | 0 | Judge |
| 6.3 | Jump back to the label that opens a body: 6 states of (n, k). The broken reading reaches 2 | binding | Any difference | 0 | Judge |
| 6.4 | Procedure toys: 39 and 19 states | binding | Any difference | 0 | Judge |
| 6.5 | `either` and `with` toys: 7 and 3 states after a projection, 13 distinct states of the full spec | free until remeasured on full states | None until plugins#213 is closed | Unknown | Gate in step 7 |
| 6.6 | `any` toy: 8 states | binding | Any difference | 0 | Judge |
| 6.7 | Lock toy for `oclIsEnabled()`: 9 states. Failing-lock toy: 5 states | binding | Any difference | 0 | Judge |
| 6.8 | Map toy: 12 values in 12 distinct states | binding | Any difference | 0 | Judge |
| 6.9 | Locked transfer by two callers: 15 abstract states | binding | Any difference | 0 | Judge |
| 6.10 | Size limits: 16 elements for `powerset()` (65536 subsets) and 65536 maps for `functions()` | binding | A limit that moves without a log row | 0, a fixed constant | Gate in section 2.22 |
| 6.11 | civstat with a pool of 3: 11,161 distinct states. Pool 4: 524,545. Pool 5: 22,701,481, and 215,729 with symmetry | free until the civstat judge gets the second look that step 2 asked for | None yet. Any difference once the judge is `independent` | 0 once binding | Step 2 replan row of the run log |
| 6.12 | civstat run times: 1 s, 9 s, 6 min 27 s, and 10 s with symmetry | free | None | Unknown, one run each | No check fits. Time depends on the machine. |
| 6.13 | Inventory score: 80 of 81 in-scope constructs complete | free | None | Not applicable | The score is a prototype count. Production claims follow the proved scope (section 1.3). |
| 6.14 | Judges that cross: 114 of 182 | free | None | Not applicable | Step 2 count. Step 8 runs each crossing judge. |
| 6.15 | Case counts of the fork skills: `verify-goto` 7352, `verify-await` 3279, `verify-powerset` 128 sets and 2187 subsets, `verify-constants` 128, `verify-map` 80 maps and 2400 queries, `verify-assert-transparency` 100 seeds | free | A count of 0, or a skill that stops failing on its broken variant | Not applicable | Fork `ci/skill-checks.sh` |
| 6.16 | `await` schedules that USE runs: 3281. Procedure interleavings: 3432 and 20 | free | None | Not applicable | The harness sets these counts, not the semantics |
| 6.17 | Cost per unit: $7.5 to $22 | free | None | Not applicable | Budget input for step 6 |
| 6.18 | Full prototype CI: about 11 minutes and 3.5 GB of output | free | None | Not applicable | Trap 3.25 |
