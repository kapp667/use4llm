# Spec U18a, round 2: argument order and an undefined Boolean argument

Goal: the TLA+ plugin is never wrong in silence (A1), and for work that extends USE's language the transformed USE is the reference (A2). Two silent wrong answers were found in the step operator of U18a. Both are fixed by a change of six lines in `src/main`.

Scope: commits 3 to 6 of U18a, on top of the head `305efbc9`. Section 1 of `spec-18.md` stays valid for what it states; this spec changes only the claims it names.

All runs below were measured on the Bazel-built USE home (`bazel build //use-assembly:use_home`) at `305efbc9`, with the pinned `tla2tools.jar`. Files named `spec18c/<file>` sit next to this spec.

## 1. Behavior today

Models: `spec18c/q.use` (`put(x : Boolean, a : Boolean)`, body `self.on := x; self.n := self.n + 1`, `pre n < 1`) and `spec18c/u.use` (`put(x : Boolean)`, body `self.on := x`, invariant `defined: self.on = true or self.on = false`). Neither sets `param_<name>`. Output: `spec18c/repro-head.out`.

Finding 1, measured. The generated operator is `Lamp_put(self, p__a, p__x)`, and `Next` binds `\E p__a ... : \E p__x ...`. TLC labels the edge from the state after `Lamp_new` `Lamp_put(Lamp_1,TRUE,FALSE)`, and it leads to `Lamp_on = (Lamp_1 :> FALSE)`. USE's `!Lamp_1.put(true, false)` gives `?Lamp_1.on` = `true`. The verdict is `pass` with 4 distinct states, so nothing tells the user that a label names the wrong value.

Finding 2, measured. On `u.use`, `tla -check` under `-q` exits 0 with `outcome` `pass`, 3 distinct states, `Lamp::put` translated, and the domain `p__x \in {FALSE, TRUE}`. In USE, `!Lamp_1.put(null)` and `!Lamp_1.put(oclUndefined(Boolean))` are accepted, `?Lamp_1.on` prints `null : OclVoid`, and `check` reports `checked 1 invariant ..., 1 failure`. `!Lamp_1.put(undefined)` is refused (exit 2 under `-q`): `undefined` is not a USE value.

## 2. Behavior required

Judges: finding 1 is judged by USE's evaluator on the call `put(true, false)`; finding 2 by USE's `check` after `put(null)`. The gate line does not change: U18a is outside the claim harness, so `it_ClaimHarnessTest` H12 keeps the line it asserts at the head.

- **C2' (changes C2), Boolean with no setting.** `StateLoweringTest`, through `ReadTestPort`, on `bool-only.use`. Expected: `CallStep.params` is `{b -> SetLit[BoolLit(false), BoolLit(true), UndefLit()]}`, in that order. Broken variants: the domain `{FALSE, TRUE}` (the head), which `hidden/live2.sh` case `undef` catches.
- **C3' (keeps C3), a setting narrows.** `StateLoweringTest` on `bool-narrow.use` (`param_b="true"`). Expected: `{b -> SetLit[BoolLit(true)]}`, with no `UndefLit`. A `domain_Boolean` model setting narrows the same way. Rule: a `param_<name>` or `domain_Boolean` setting is the user's own statement of the values to explore, exactly as `param_k="1"` is for an Integer, whose `null` USE also accepts. The default, which the user did not write, must hold every value USE accepts, so it holds `Undef`. A setting that wants `Undef` cannot name it today; that is section 5.
- **C4' (changes C4), declaration order on a non-alphabetical fixture.** `StateLoweringTest` on a model with `put(x : Boolean, a : Boolean)` (`q.use`). Expected: the keys of `CallStep.params`, in iteration order, are `x, a`. The existing C4 fixture `bool-int.use` (`b, k`) is alphabetical and `HashMap` order there equals declaration order, so it cannot fail; keep it and add this one. Broken variant: a `HashMap` in `StateLowering.operation` (the head), which gives `a, x`.
- **C6' (changes C6) and C14, the operator text.** `EmitterTest`. On `bool-int.use`: as C6, with `p__b \in {FALSE, TRUE, Undef}` in the operator and in `Next`. New C14 on the lowered `q.use`: the module holds `Lamp_put(self, p__x, p__a) == (self \in Lamp) /\ (p__x \in {FALSE, TRUE, Undef}) /\ (p__a \in {FALSE, TRUE, Undef}) /\ `, and `Next` binds `\E p__x ... : \E p__a ... : Lamp_put(self, p__x, p__a)`. Broken variant: the head, `Lamp_put(self, p__a, p__x)`.
- **C15, a body reads an undefined argument as USE does.** `EmitterTest` on a body `self.n := if x then 1 else 2 endif`: the assignment is guarded, `(IF (p__x) = Undef THEN Undef ELSE ...)`, because the parameter's local is marked possibly undefined when its domain holds `Undef`. Measured end to end on 9 bodies (`spec18c/gen.py`, `spec18c/run.sh`, `spec18c/probe.out`): for each, the target of the TLC edge `Lamp_put(Lamp_1,Undef)` from the state after `Lamp_new` equals USE's state after `put(null)`. The bodies: `if x then n := 1 else n := 2 end` (n = 2), `on := x and on` (false), `on := x or true` (true), `n := if x then 1 else 2 endif` (Undef / null), `on := not x` (Undef / null), `on := x = true` (false), `pre p: x` (no edge; USE refuses the call, precondition false), `on := x xor false` (Undef / null), `on := x implies false` (Undef / null). No disagreement, so the refusal fallback of the brief does not apply. Broken variant: `new Loc(x, false)` for every parameter (the head marking); on the `if ... endif` body, TLC then evaluates `IF Undef THEN ...` with no guard (inferred, not run: TLC should stop with an error that `Undef` is not a Boolean).
- **C9' (changes C9), labels.** `StepsShellTest` on `bool-int.use`. Expected labels and counts, measured on the tried diff: `Lamp_new` 1, `Lamp_set(Lamp_1,FALSE,1)` 4, `Lamp_set(Lamp_1,TRUE,1)` 4, `Lamp_set(Lamp_1,Undef,1)` 4, no `Next` and no bare `Lamp_set`.
- **C16, the shell reads TLC's labels in declaration order.** `StepsShellTest` on `q.use` under `-q`: exit 0, `outcome` `pass`, 5 distinct states, `never_enabled` empty. TLC's graph holds 9 `Lamp_put` labels, one per pair over `{FALSE, TRUE, Undef}`, and the edge `Lamp_put(Lamp_1,TRUE,FALSE)` from the state after `Lamp_new` leads to `Lamp_on = (Lamp_1 :> TRUE)`, the value of `?Lamp_1.on` after USE's `put(true, false)`. Head: `FALSE`.
- **C17, the undefined argument is reported.** `StepsShellTest` on `u.use` under `-q`: `outcome` `invariant_violated`, exit 12 (measured), the operator domain `{FALSE, TRUE, Undef}`. Head: exit 0, `pass`. Judge: USE's `check` after `put(null)`, 1 failure.
- **C10' (changes C10).** `bool-only.use` under `-q`: exit 0, `pass`, 8 distinct states (head 6), 1 initial state, `never_enabled` empty. `bool-int.use` keeps its own expectation in C9'.
- **C11' (changes C11).** The expected `Spec` line reads `\E p__b \in {FALSE, TRUE, Undef}`.
- **C13' (changes C13), the self-model.** `TlaCommandTest.C11_theSelfModelIsRunOnItsTranslatedPartAndExploresItsRunSteps`: 330 distinct states (head 83), with the rest of C13 unchanged (exit 3, `partial_pass`, 1 initial state, five `Run` steps translated, `never_enabled` empty). `Run::start` has four Boolean parameters with no setting, and each now ranges over three values.
- **Kept.** C5 (Integer and String with no domain, refused), C7, C8 and C12 hold on the tried diff: their tests passed in the run below.

Hidden check: `hidden/live2.sh USE_HOME TLC_JAR SCRATCH`, absolute paths, run from a checkout root (`REPO` overrides it), builds nothing. It runs `live.sh` (cases `self`, `int`, `labels`), then case `order` (C16, with the formals `Lamp_put(self, p__x, p__a)`) and case `undef` (C17, with USE's `check` as its judge). Measured: `hidden/live2-head.out` gives `FAIL order ... formals=[Lamp_put(self, p__a, p__x)] tlc_on_after_TRUE,FALSE=FALSE use=[-> true : Boolean]` and `FAIL undef exit=0 ... "outcome":"pass" domain=[p__x \in {FALSE, TRUE}]`, and passes the three `live.sh` cases. `hidden/live2-fix.out` gives `PASS live2`. `shellcheck -S warning` reports nothing.

## 3. Where the change goes

- Finding 1, root cause: `read/StateLowering.java`, method `operation`, line 493 at the head, `new java.util.HashMap<>()` for the params of a settings step. The `ConcurrentCalls` branch of the same method (line 457) already uses a `LinkedHashMap`. `Ir.CallStep` copies into a `LinkedHashMap` and `Emitter.stepOperator` iterates `c.params().entrySet()`, so both keep whatever order they receive; the order is lost at the first map. Evidence: the head operator lists `p__a, p__x` for `put(x, a)`, which is the `HashMap` order of the two keys; the tried diff, which changes that line and the Boolean domain, gives `p__x, p__a` (measured; the line alone was not tried apart). Pattern check (read): the other `HashMap`s of `read/` and `core/` are lookups (`Emitter.St.locals`, `stepRefs`, `sources`, `bySite`), none built from `op.paramList()` and iterated into output.
- Finding 2, root cause: the same method, line 499 at the head. The Boolean default is `FiniteDomain(BOOLEAN, [false, true])`, which leaves out the undefined value USE accepts. A second fault sits behind it: `Emitter.stepOperator`, line 732, marks every parameter local `new Loc(x, false)`, never undefined, so a body that reads a parameter would get no `Undef` guard once the domain holds `Undef`.
- `shape.md`: the `Ir` contract line of spec-18 ("`CallStep.params` keeps the operation's declaration order") stands. Add to the `GeneratedSpec` line: "A Boolean parameter with no setting ranges over `{FALSE, TRUE, Undef}`; a setting narrows it to its values."
- `TlcRunner`, `RunScope` and the build files do not change.

## 4. Smallest change

Tried diff `fix-18c.diff`, `src/main` only, 6 insertions and 3 deletions:

1. `StateLowering.operation`: the params map of a settings step is a `LinkedHashMap`.
2. `StateLowering.operation`: when neither `param_<name>` nor `domain_Boolean` gives a domain and the type is Boolean, put `SetLit[BoolLit(false), BoolLit(true), UndefLit()]` and go to the next parameter. `FiniteDomain` does not change: it holds user values, and `Undef` is not one.
3. `Emitter.stepOperator`: a parameter's local is possibly undefined when its domain `SetLit` holds an `UndefLit`.

Runs on the tried diff:

| Command | Result |
| --- | --- |
| `bazel build //use-assembly:use_home` | exit 0 |
| `q.use`, `u.use` under `-q` (`spec18c/repro-fix.out`) | `q`: exit 0, `pass`, 5 states, formals `p__x, p__a`, 9 labels. `u`: exit 12, `invariant_violated` |
| 9 bodies with an undefined argument (`spec18c/probe.out`) | 9 of 9 agree with USE |
| `hidden/live2.sh` on head and tried diff | FAIL `order`, FAIL `undef`; `PASS live2` |
| `bazel test --config=ci //plugins/TlaPlugin:it` (one run, 54 targets) | exit 3, 50 pass, 4 fail, no timeout |

The four failures are the expectations this spec changes, and nothing else:

- `it_StateLoweringTest`: `C2_aBooleanParameterWithNoSettingRangesOverFalseAndTrue` and `C4_theParametersKeepTheDeclarationOrderOfTheOperation` expect `{FALSE, TRUE}` (C2', C4'; rename C2 to say `FalseTrueAndUndef`).
- `it_EmitterTest`: `C6_aStepWithParametersIsAnOperatorOverSelfAndItsArgumentsAppliedByNext` (C6').
- `it_StepsShellTest`: `C9_everyEdgeOfTlcsGraphIsLabelledWithTheStepAndItsArguments` (C9'), `C10_aBooleanParameterStepRunsUnderTheShellAndExploresSixStates` (C10', 8 states; rename), `C11_weakFairnessOnAStepWithAParameterNamesTheStepsNextDisjunct` (C11').
- `it_TlaCommandTest`: `C11_theSelfModelIsRunOnItsTranslatedPartAndExploresItsRunSteps`, 83 becomes 330 (C13').

Not run on the tried diff: `:unit`, `:gate_test`, the skill replay, the journeys and the corpus. The build runs them.

### What `verify-tla-plugin-slice` must add (commit 4)

- The family step `pick(up : Boolean)` gains a second parameter whose name sorts before the first, such as `pick(up : Boolean, a : Boolean)` with `n := if up then 5 else 1 endif`, so declaration, alphabetical and hash order differ. Its domain is the default, so `Undef` reaches the replay.
- `use_value` maps TLC's `Undef` to `undefined` (`slice_check.py`, line 266). For a call argument USE refuses `undefined` (measured, exit 2) and accepts `null`. The argument mapping in `command` (line 320) must write `null`. The comparison at line 379 keeps its own mapping.
- New broken variants for `make-broken-jar.sh`, each must make the check fail: `hashorder` (a `HashMap` for the params in `StateLowering.operation`; the replay of `pick(up, a)` then calls USE with swapped arguments), `noundef` (the default domain `{FALSE, TRUE}`; the replay sees no `Undef` edge, so the family expectation must require one `pick(...,Undef,...)` label per model that holds `pick`), and `defined` (`new Loc(x, false)` in `stepOperator`; on the `if up then ... endif` body TLC meets an unguarded `IF Undef`, inferred, not run). The existing `negate` and `existential` stay.
- The count of the self-model in the SKILL.md (83 states, 338 edges) changes; the edges were not counted here.

### Corpus (commit 6)

The self-model row of `corpus.tsv` changes from 83 to 330 distinct states (measured through `live.sh` case `self`). Other corpus rows with a Boolean step parameter also change their state counts. That rerun was not done here.

## 5. Found, not fixed

- A `param_<name>` setting cannot name `Undef`, so a user who wants an explicit domain that still includes the undefined argument has no way to write it.
- The `ConcurrentCalls` branch of `StateLowering.operation` gives a Boolean parameter with no setting no default at all (refused with "a parameter of call records with no domain"). Consistent with A1, but not with the settings-step default.
- An Integer or String parameter set by `param_<name>` or `domain_<Type>` also leaves out `null`, which USE accepts. This is the same narrowing rule as C3', stated by the user, and not silent; it is listed for the owner's view.
