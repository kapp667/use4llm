# Spec U18a: Boolean operation parameters and the step-operator form

Goal: the TLA+ plugin is never wrong in silence. A settings step with a Boolean parameter reaches TLC with the domain `{TRUE, FALSE}`, narrowed by a `param_<name>` setting. Every settings step with a parameter is emitted as a step operator, so each edge of TLC's labelled graph carries its arguments and a replay in USE can judge it. Integer and String parameters keep their declared domain and their refusal. Object and enumeration parameters are out of scope.

Scope: commits 1 to 3 of U18a in `p2p/tla-plugin/plan.md`. Commits 4 to 6 are listed in section 6 only.

All runs below were measured on the Bazel-built USE home (`bazel build //use-assembly:use_home`) at `f467ae27`, with the pinned `tla2tools.jar`. Files named `spec18/<file>` sit next to this spec. Each `-q` run uses `script.cmd`: `tla -check -tlc $TLC_JAR out`, then `exit`.

## 1. Behavior today

Models, all one class `Lamp` (`@tla(objects="1", step="new")`, `on : Boolean`, `n : Integer`, precondition `self.n < 2`, invariant `n <= 3`) with one `@tla(step="call")` operation `set`:

| Model | `set` signature and setting |
| --- | --- |
| `spec18/bool-only.use` | `set(b : Boolean)`, no setting |
| `spec18/bool-param.use` | `set(b : Boolean, k : Integer)`, no setting |
| `spec18/bool-int.use` | `set(b : Boolean, k : Integer)`, `param_k="1"` |
| `spec18/bool-narrow.use` | `set(b : Boolean)`, `param_b="true"` |
| `spec18/bool-fair.use` | `set(b : Boolean)`, `fair="weak"` |
| `spec18/int-param.use` | `set(b : Integer)`, no setting |

Measured at the head, under `-q`:

| Input | Exit | `tla-verdict.json` |
| --- | --- | --- |
| `bool-only.use`, `bool-int.use` | 3 | `partial_pass`, 2 distinct states, `Lamp::set` removed with `UNKNOWN_MODEL_ELEMENT`, `actions` = `["Lamp_new"]` |
| `int-param.use` | 3 | the same, `Lamp::set` removed with `UNKNOWN_MODEL_ELEMENT` |
| `plugins/TlaPlugin/model/tla-plugin.use` (the self-model) | 4 | `refused`, `ONLY_INITIAL_STATES`, 1 distinct state, `Run::start` removed, `never_enabled` = `Run::readOk, Run::generateOk, Run::writeOk, Run::refuse` |

The refusal detail is "a parameter of a settings step with no domain: <param> of <Class>::<op>" (`StateLowering.java`, line 500). The shell prints only the code: `tla: slice removed=Lamp::set(UNKNOWN_MODEL_ELEMENT)`.

The corpus runner at the head counts 9 steps (`corpus-head.tsv`).

## 2. Behavior required

The judge of the Boolean domain is USE's evaluator: a Boolean has exactly two values in USE. The judge of the edge labels is TLC's `-dump dot,actionlabels` graph, read against the operator's formals. Claims n-12 and n-13 are judged end to end by `verify-tla-plugin-slice` in commit 4, not here.

Commit 1, the corpus runner.

- **C1.** `docs/proof-chain/metrics/corpus.py`, `command_operations`, keeps every operation signature of a class. Command: `python3 docs/proof-chain/metrics/corpus.py <repo> $USE_HOME <work> $TLC_JAR` at the head plugin. Expected: the sum of the `steps` column is 19 (head runner: 9). Each `CoffeeDispenser.use` has 3, `civstat.use` 4, `projectworld.use` 4, the self-model 5. Every row with 0 steps equals its head row in every column. `ruff check docs/proof-chain/metrics/corpus.py` exits 0. Measured on the tried diff: 44 rows, 19 steps, 0 changed columns on the rows without steps, the 7 rows with steps equal the prototype's `corpus-fixed.tsv` in every column. Target: no Bazel target runs `corpus.py`. The check is the rerun. Broken variant: the head runner, 9 steps.

Commit 2, the tests. `StateLoweringTest` and `EmitterTest` do not exist yet. Create them as `plugins/TlaPlugin/src/test/java/org/tzi/use/tla/read/StateLoweringTest.java` and `.../core/EmitterTest.java`. The `it` include `**/*Test.java` picks them up after `bazel run //tools/buildgen`, which generates `it_StateLoweringTest` and `it_EmitterTest`. Neither needs a `class_sysprops` entry in `build/model.toml` unless it reads the handover. Each new test must fail on the parent with the refusal "a parameter of a settings step with no domain".

- **C2, Boolean with no setting.** `StateLoweringTest`, through `ReadTestPort`, on `bool-only.use`. Expected: no refusal. `Lamp::set` lowers to a `CallStep` whose `params` is `{b -> SetLit[BoolLit(false), BoolLit(true)]}`. Parent: refused, `UNKNOWN_MODEL_ELEMENT`, "a parameter of a settings step with no domain: b of Lamp::set". Broken variant: a lowering that gives the domain `{TRUE}` only.
- **C3, Boolean narrowed.** `StateLoweringTest` on `bool-narrow.use`. Expected: `params` is `{b -> SetLit[BoolLit(true)]}`. A `domain_Boolean` model setting, when present, also wins over the default, as `domain_<Type>` does for an Integer today.
- **C4, declaration order.** `StateLoweringTest` on `bool-int.use`. Expected: the keys of `CallStep.params`, in iteration order, are `b, k`, the operation's declaration order. Broken variant: `Map.copyOf` in `Ir.CallStep`, whose order is unspecified.
- **C5, Integer with no domain, kept.** `StateLoweringTest` on `bool-param.use` and on `int-param.use`. Expected: refused, `UNKNOWN_MODEL_ELEMENT`, "a parameter of a settings step with no domain: k of Lamp::set" (resp. `b`). This works today and must keep working.
- **C6, the step-operator form.** `EmitterTest` on the lowered `bool-int.use`. Expected in the module text, exactly:
  - `Lamp_set(self, p__b, p__k) == (self \in Lamp) /\ (p__b \in {FALSE, TRUE}) /\ (p__k \in {1}) /\ ` followed by the precondition and the body, with `p__b` and `p__k` bound in the body.
  - `Next == Lamp_new \/ (\E self \in {Lamp_Pool[i] : i \in 1..Len(Lamp_Pool)} : \E p__b \in {FALSE, TRUE} : \E p__k \in {1} : Lamp_set(self, p__b, p__k))`.
  - `GeneratedSpec.actions` is `[Lamp_new, Lamp_set]`, and `GeneratedSpec.sources.get("Lamp_set")` is the `OpRef` of `Lamp::set`.
  - No `\E self \in Lamp :` text appears for `Lamp_set`.
- **C7, a step without a parameter keeps its form.** `EmitterTest` on a model whose call step has no parameter, such as `Run::readOk` of the self-model. Expected: `Run_readOk == \E self \in Run : (...)`, a nullary operator named in `Next` by its name.
- **C8, Integer with `param_<name>` in the new form.** `EmitterTest` on `plugins/TlaPlugin/src/test/resources/models/step-param.use`. Expected: `C_add(self, p__p) == (self \in C) /\ (p__p \in {1, 2}) /\ ...`, and `Next` holds `(\E self \in {C_Pool[i] : i \in 1..Len(C_Pool)} : \E p__p \in {1, 2} : C_add(self, p__p))`. The existing claim `CollectionClaimsTest` (`it_CollectionClaimsTest`) on `step-param.use` and `step-domain.use` keeps 6 distinct states and no `Error:` line. Measured: passes on the tried diff.
- **C9, edge labels carry the arguments.** `EmitterTest` (or `StepsShellTest`), running TLC with `-dump dot,actionlabels` on the generated `bool-int.use` spec. Expected labels, exactly: `Lamp_new` (1 edge), `Lamp_set(Lamp_1,FALSE,1)` (3 edges), `Lamp_set(Lamp_1,TRUE,1)` (3 edges), and no edge labelled `Next` or bare `Lamp_set`. Measured on the tried diff. Broken variant, measured: binding `self` over the variable `Lamp` in `Next` (`\E self \in Lamp : ...`) makes TLC label each `Lamp_set` edge `Next`. The run then reports `never_enabled=Lamp::set` with `partial_pass`. TLC splits an action at a constant bound only.
- **C10, the shell on a Boolean step.** `StepsShellTest` (`it_StepsShellTest`), `bool-only.use` and `bool-int.use` under `-q`. Expected: exit 0, `outcome` `pass`, 6 distinct states, 1 initial state, `never_enabled` empty. Head: exit 3. Measured on the tried diff.
- **C11, fairness on a step with a parameter.** `StepsShellTest` on `bool-fair.use` under `-q`. Expected: `Spec == Init /\ [][Next]_vars /\ WF_vars((\E self \in {Lamp_Pool[i] : i \in 1..Len(Lamp_Pool)} : \E p__b \in {FALSE, TRUE} : Lamp_set(self, p__b)))`, exit 0, `pass`. A fairness or `Angle` property on a step with a parameter names the step's `Next` disjunct, because the operator now takes arguments. Measured for `WF`. The `Angle` text `[]<><<...>>_vars` takes the same disjunct, and that case was not run.
- **C12, `u16e-g1-locked.use` keeps its meaning.** `TlaCommandTest` (`it_TlaCommandTest`), the existing `assertNothingNeverEnabled("u16e-g1-locked")`. Measured: passes on the tried diff.
- **C13, the self-model.** `TlaCommandTest`, `C11_theSelfModelIsRunOnItsTranslatedPartAndRefusedForOnlyTheInitialStates`, changes (section 4). Under `-q`: exit 3, `outcome` `partial_pass`, 83 distinct states, 1 initial state, the five operations `Run::start`, `Run::readOk`, `Run::generateOk`, `Run::writeOk` and `Run::refuse` translated, `never_enabled` empty. The head gives exit 4 with `ONLY_INITIAL_STATES`. Measured on the tried diff.

Gate line: U18a is outside the claim harness (plan, the unit table), so `coverage.tsv` gains no row and `it_ClaimHarnessTest` H12 keeps the line it asserts at the head. `L` and `76-L` do not change.

Hidden check: `hidden/live.sh $USE_HOME $TLC_JAR <scratch>`, run from a checkout root (`REPO` overrides it). It builds nothing and runs three cases under `use -q`: `self` (C13), `int` (an Integer parameter with no domain stays removed with `UNKNOWN_MODEL_ELEMENT`, C5), and `labels` (C9). The shell prints only the code of a removal, so the `int` case reads the code from `tla-verdict.json`. The refusal text is checked by C5 through `ReadTestPort`. Measured: `hidden/live-head.out` gives `FAIL self exit=4 ...` and `FAIL labels exit=3 labels=[]`, and `hidden/live-fix.out` gives `PASS live`.

## 3. Where the change goes

- `p2p/tla-plugin/shape.md` components: USE adapter (`StateLowering`), Core (`Emitter`), and the `api` record `Ir.CallStep`. `TlcRunner.readGraph` already cuts a label at its first parenthesis (`TlcRunner.java`, line 349), so `Lamp_set(Lamp_1,TRUE,1)` maps to `Lamp_set`, and `RunScope.of` keeps `never_enabled` per operation by exact name. Neither changes.
- `StateLowering` (`read/StateLowering.java`, lines 493 to 503): the domain of a parameter is the step's `param_<name>`, then the model's `domain_<Type>`, else a refusal. A Boolean gets no default. The params map is a `HashMap`.
- `Ir.CallStep` (`api/Ir.java`, line 117): `Map.copyOf(params)` drops the declaration order, which the operator's formals and the replay of commit 4 need.
- `Emitter` (`core/Emitter.java`): `callStep` (line 698) writes `\E self \in C : \E p__x \in D : (...)` and binds the parameters in `TreeSet` order. TLC labels every edge of that form with the operator name and no argument. `actionsAndChecks` (lines 463 to 470) names the step in `Next`. Fairness (line 494) and `Angle` (line 540) name the operator with no argument.
- Smallest change to `shape.md`: the `GeneratedSpec` line (373) gains "A call step with a parameter is a step operator `C_op(self, p__a, ...)`. `actions` and `sources` name it `C_op`, and `Next`, fairness and `Angle` apply it over the pool and the domains". The `Ir` contract gains "`CallStep.params` keeps the operation's declaration order".
- No build file changes. Two new test classes get their targets from `bazel run //tools/buildgen` (section 2, commit 2).

## 4. Smallest change

Tried diffs:

- `fix-18a.diff`, commit 1, `docs/proof-chain/metrics/corpus.py` only. `command_operations` closes the operations section only at an `end` at the margin (`line.rstrip() == "end"`), and keeps a signature only at two spaces of indentation (`OPERATION_INDENT`). An operation body's `end` is indented, and the head code took it for the class's `end`.
- `fix-18b.diff`, commit 3, `src/main` only:
  1. `Ir.CallStep` keeps the params in insertion order: `Collections.unmodifiableMap(new LinkedHashMap<>(params))`.
  2. `StateLowering` fills a `LinkedHashMap` in declaration order. After the step setting and the `domain_<Type>` setting, a Boolean parameter gets `FiniteDomain(BOOLEAN, [false, true])`. Integer and String keep the refusal.
  3. `Emitter`: a call step with no parameter keeps `callStep`, whose dead parameter loop is removed. A call step with a parameter goes through a new `stepOperator`, which writes `C_op(self, p__a, ...) == (self \in C) /\ (p__a \in D_a) /\ ... /\ pres /\ body` and returns the `Next` disjunct `(\E self \in <pool set> : \E p__a \in D_a : ... : C_op(self, p__a, ...))`. A map `stepRefs` from `OpRef` to that disjunct feeds `Next`, the fairness conjunct and the `Angle` property. `nextNames` and `sources` keep the name `C_op`.

Runs on the tried diffs:

| Command | Result |
| --- | --- |
| `bazel build //use-assembly:use_home` | exit 0 |
| `corpus.py` rerun, with `fix-18a.diff` and the head plugin | exit 0, 44 rows, 19 steps (`corpus-18a.tsv`) |
| `ruff check docs/proof-chain/metrics/corpus.py` | exit 0 |
| `hidden/live.sh`, head and tried diff | FAIL (2 cases), PASS live |
| `bazel test --config=ci //plugins/TlaPlugin:it` (one run, 52 targets) | 49 pass. `it_TlaCommandTest` FAILED, in `C11_theSelfModel...` only. `it_ChoiceJudgesTest` TIMEOUT at 60.9 s and `it_ExprClaimsTest` TIMEOUT at 300.3 s, which section 4b reruns alone |
| `bazel test --config=ci` on `:unit`, `:gate_test`, `:it_ChoiceJudgesTest` and `:it_ExprClaimsTest` | exit 0, 4 of 4 pass (4b) |

`it_StepsShellTest`, `it_SpecWriterTest` and `it_CollectionClaimsTest` passed in the `it` run.

4b. The four targets rerun alone with `--config=ci`: `unit_DriftTest` passed in 7.8 s, `gate_test` in 19.4 s, `it_ChoiceJudgesTest` in 29.7 s and `it_ExprClaimsTest` in 92.4 s. The two timeouts of the full run came from 52 targets sharing the container, not from the diff.

Existing tests whose expectation changes:

- `TlaCommandTest.C11_theSelfModelIsRunOnItsTranslatedPartAndRefusedForOnlyTheInitialStates` (`it_TlaCommandTest`). New expectation: the third plugin line starts with `Error: tla: PARTIAL_PASS`, the `-q` exit code is 3, `refusalCodes(verdict)` is empty, `outcome` is `partial_pass` with 83 distinct states, and 8 classes are translated as before. Rename the test, for example to `C11_theSelfModelIsRunOnItsTranslatedPartAndExploresItsRunSteps`.
- The journey `self-model-refused` of `verify-tla-plugin` changes: `Run::start(UNKNOWN_MODEL_ELEMENT)` leaves the slice line, and the hashes of `out/TlaPlugin.tla` and `out/TlaPlugin.cfg` change. That is commit 5.

## 5. Found, not fixed

- The shell and `tla-verdict.json` print only the code of a removed element, `UNKNOWN_MODEL_ELEMENT`. The reason, such as "a parameter of a settings step with no domain: k of Lamp::set", reaches no user output. The user sees a code shared by many causes.
- `it_ChoiceJudgesTest` (timeout 60 s) and `it_ExprClaimsTest` (timeout 300 s) time out in a full `//plugins/TlaPlugin:it` run on a small container and pass alone in 29.7 s and 92.4 s (4b). Their timeouts leave little margin under load.

## 6. What commits 4 to 6 must show

- Commit 4, `verify-tla-plugin-slice`: the replay calls each edge's operation with the arguments of its label, in the operator's formal order, and the family gains a step with a Boolean parameter. It passes on the head, fails on an emitter that binds the negation of a Boolean argument (n-12), and fails on an emitter that keeps the existential form, whose edges carry no argument (n-13).
- Commit 5, journeys and sync: `self-model-refused` and every other `verify-tla-plugin` journey whose transcript or file hashes change are updated, each passes on the head, and `ci/verification-sync.sh` reports nothing stale.
- Commit 6, corpus rerun: `corpus.tsv` shows 19 steps, 2 steps removed for a parameter with no domain, 5 actions that label an edge, 1 of 44 rows (the self-model, 83 distinct states, `partial_pass`) exploring more than its initial states, and 0 replay disagreements.
