#### U18b The constructs of the first target model

- [ ] Need: one complete target model reaches every verdict of its TLA+ reference, on the model as its author wrote it. The author's model holds processes that call operations with a contract, enumerations, and navigation. Today no action of any target model reaches TLC.
- [x] Prototype findings, measured at `d17fd91d` unless a line says otherwise. A run adds only what a user must add: pools, an `init` operation that repeats `start.cmd`, and `invariants="every-state"`.
  1. Baseline. All six runs exit 4, and no run explores more than one state. 0 of 37 called operations label an edge, 0 of 39 reference properties have a verdict, and 0 of 86 postconditions have one.

| Model | Refusal at the head | Called operations | Reference properties | Reference distinct states | Constructs that the full verdict needs |
| --- | --- | --- | --- | --- | --- |
| `twophase` | `ONLY_INITIAL_STATES` | 0 of 7 | 0 of 4 | 288 | 9 |
| `allocator` | `ONLY_INITIAL_STATES` | 0 of 4 | 0 of 7 | 1690 | 10 |
| `disruptor` | `ONLY_INITIAL_STATES` | 0 of 4 | 0 of 4 | 8496 | 12 |
| `elevator` | `EMPTY_SLICE` | 0 of 9 | 0 of 4 | 4122 | 11 |
| `approval` | `EMPTY_SLICE` | 0 of 5 | 0 of 10 | 10161 | 13 |
| `order` | `TLC_OUTPUT_UNKNOWN` | 0 of 8 | 0 of 10 | 3281 | 14 |

  2. A false pass. An invariant that names its context variables, such as `context a, b : C inv I`, lowers each name to `Undef`. `a <> b implies a.x + b.x < 3` then passes with exit 0 and 9 states, although USE's `check` rejects a reachable state. With one variable, `a.isUndefined() or a.x < 2` passes in the same way. Other bodies end in `TLC_OUTPUT_UNKNOWN`. Five of the six target models name their context variables.
  3. Ranking. A copy of the lowering that goes on after a refusal lists every construct of every element, and a closure over the calls and reads gives what each element needs. No construct frees an action alone.

| Construct | Models | Actions that need it | Reference properties that need it |
| --- | --- | --- | --- |
| Call, in a process step, of an operation whose body holds no label | 6 | 37 of 37 | 2 |
| Postcondition of a called operation | 6 | 37 of 37 | 8, six of them the property itself |
| Navigation over an unordered end | 6 | 36 | 28 |
| Enumeration type, attribute and literal | 4 | 27 | 23 |
| `delete` of a link | 5 | 22 | 1 |
| `for` loop | 3 | 14 | 0 |
| Generalization, abstract class, `oclIsTypeOf`, `oclAsType` | 2 | 13 | 7 |
| `await` that opens the body of a labelled `while` | 3 | 13 | 1 |
| Ordered end and the `OrderedSet` rows | 3 | 12 | 13 |
| Named context variable of an invariant | 5 | 0 | 23 |
| `collect`, `sum`, `flatten`, `asSet` of a Bag | 3 | 8 | 6 |
| `isDefined` | 5 | 4 | 6 |
| Association class | 1 | 7 | 7 |
| `subsets` on an end | 1 | 3 | 2 |
| `oclIsEnabled()` of a variable that ranges over a navigation | 2 | 0 | 2 |
| Several initial states | 1 | 9 | 0 |

  4. The smallest path. `twophase` needs nine constructs: the call, the postcondition, `@pre`, navigation, enumerations, named context variables, `isDefined`, `subsets`, and `oclIsEnabled()` over a navigation. No smaller set brings any model to its full verdict. No one or two constructs bring a model there.
  5. The path works. A scratch copy of the plugin with these nine constructs, 159 changed lines, gives `pass` with exit 0 on the author's `twophase.use`. TLC finds 288 distinct states and generates 1146, as in the reference. All 3 invariants and all 14 postconditions are checked. The faulty version gives `invariant_violated` on `NoDeadlock`, as in the reference.
  6. Call. A hand-written spec with one operator per operation gives the seven action counts of the reference, in both versions. A failed precondition can be an `Assert` or a guard. With an `await` removed, the `Assert` form names the precondition. The guard form gives 288 states and no error, so it hides a call that USE refuses.
  7. Postcondition. USE undoes a step whose postcondition is false and reports it. Three forms were tried on a body that breaks its postcondition. An `Assert` at the end of the call names the operation and the postcondition. An action property `[][P]_vars` finds the same fault, but it cannot read the receiver or the arguments. A spec with no postcondition reports only a later invariant. `@pre` reads the values that the step had before the call, which the emitter still holds.
  8. Enumeration. Strings and model values give the same 288 states. USE evaluates `K::a = 'K::a'` to `false`, and the string form gives `TRUE`. USE evaluates `K::a <> 1` to `true`, and TLC refuses to compare a string with an integer.
  9. Navigation. A set of pairs and a function from object to object give the same 288 states. The function cannot hold two links at an end of multiplicity 1. USE accepts such links, `check` reports them, and a navigation over them ends in an error.
  10. `subsets`. USE accepts a link that breaks `subsets`, a navigation over the larger end does not show it, and `check` reports it. So `subsets` is an invariant.
  11. Coverage gap. With `NoDeadlock` and the deadlock check removed, the faulty `twophase` passes with 72 states, and `never_enabled` is empty. `rcvAbortMsg` never runs in it. `never_enabled` counts a process as one action.
  12. A failed precondition that `ENABLED` reads ends in `TLC_OUTPUT_UNKNOWN`, not in `evaluation_error`.
  13. Issue #299 stops none of these runs. The generated spec of `twophase` has 24,708 bytes.
- [x] What the user must write, and what is hard:
  - `objects` on every class. A class that the run creates needs a bound that the author derives: 2 orders and 4 order lines, 2 requests and 4 decisions.
  - An `init` operation in one more class. It repeats `start.cmd` line by line, because the plugin does not read the session's object diagram. In `elevator` this is about 40 statements.
  - The 64 initial states of `elevator` have no form. `init` refuses `with`.
  - A Boolean query for each temporal property. `leadsTo` covers `order`, `approval`, `elevator` and `ClientsWillReturn`. `InfOftenSatisfied` has no form, because `infinitelyOften` is refused as not lowered yet. `ClientsWillObtain` ranges over a client and a resource, and a query named by `leadsTo` takes no parameter. `Liveliness` needs "from some moment on, always", which has no setting.
  - `checkDeadlock="false"` on `disruptor`, whose bounded run ends in a blocked state.
- [x] Decisions, each with a `replan` row of 2026-12-22 in `decisions.tsv`:
  - U18b builds the nine constructs of finding 4 in one PR. A smaller PR moves no verdict of a target model.
  - Named context variables come first, because the false pass is on the head today. Each variable ranges over the objects of its class. That commit can ship alone.
  - A process step runs the called operation in its own step. The receiver and the arguments are read once, before the body. Each precondition is an `Assert` before the body, and each postcondition is an `Assert` after it. The message names the called operation and the condition.
  - A postcondition stays refused on a settings step, a call record, a labelled operation and an operation with no body.
  - An enumeration literal is a model value named after its type and its literal. The names join the clash check of `Naming`.
  - A navigation reads the set of pairs. An undefined receiver gives `Undef`, an end of multiplicity 1 with no link gives `Undef`, and more than one link there is an `Assert`. An attribute of an undefined object is `Undef`.
  - `subsets` adds one invariant per end. `redefines` and `union` stay refused.
  - `never_enabled` names each called operation that no edge runs.
  - U17 reopens after U18b, because all seven operations of `twophase` with a postcondition then run on an edge in the correct version. The `Assert` form gives called operations their verdict with no replay. U17 starts from that form for the settings steps and the call records.
- [x] Order after U18b. Each line adds the constructs that bring one more model to its full verdict, fewest first. The next line starts from the constructs already built.
  1. `disruptor`: `await` that opens a labelled `while`, `delete` of a link, generalization, quantifiers over a Sequence or a Bag, `at`, and the temporal forms of the list above.
  2. `allocator`: `for` loops, ordered ends, and the `collect` rows.
  3. `order`: association classes.
  4. `elevator`: several initial states, and `abs`.
  5. `approval`: `closure` and `isUnique`.
- [x] Claims: n-14 to n-20, in the tables below.

| New claim | Construct | Judge | Predicate | Broken variant |
| --- | --- | --- | --- | --- |
| n-14 | An invariant with one or more named context variables | `verify-tla-plugin-expr`, against USE's `check` in the same state | The invariant holds in TLC exactly when USE's `check` accepts the state, for every state of the scope | An emitter that leaves a second variable equal to `self` |
| n-15 | Enumeration types, attributes and literals | `verify-tla-plugin-expr` | `=`, `<>`, `includes` and `isUndefined` over literals, attributes and `null` give USE's value, and a literal never equals a String | A lowering that writes a literal as its bare name, so that two enumerations share a value |
| n-16 | Navigation over an unordered end, `isDefined`, and `including` of an object | `verify-tla-plugin-expr`, with every link set over 2 by 2 objects | Each expression gives USE's value in both directions, on an undefined receiver, on an end with no link, and for an attribute of an undefined object. Two links at a single end are an error in both | A navigation that reads the pairs in the wrong direction |
| n-17 | A call, in a process step, of an operation whose body holds no label, with its contract | `verify-tla-plugin-process`, against `step` | The step ends in the state of USE's `step`. USE reports a false precondition or postcondition exactly when TLC does, and both name the same condition. `@pre` reads the state before the call | An emitter that writes a precondition as a guard, or reads `@pre` in the state after the body |
| n-18 | `subsets` on an end | `verify-tla-plugin-expr`, against USE's `check` | The generated invariant is false exactly when `check` reports the `subsets` constraint | An emitter that writes no invariant for `subsets` |
| n-19 | `oclIsEnabled()` of a variable that ranges over a navigation | `verify-tla-plugin-process` | The invariant has USE's value in every state reached by the family | An emitter that ranges over the pool instead of the navigation |
| n-20 | Called operations in the scope line | `verify-tla-plugin`, on the faulty `twophase` | `never_enabled` names `rcvAbortMsg` on the faulty version, and names nothing on the correct version | A scope that counts a process as one action |

| Unit | Claims |
| --- | --- |
| U18b (outside the claim harness) | n-14, n-15, n-16, n-17, n-18, n-19, n-20 |

- [x] Targets in `targets.tsv`. The scratch copy of finding 5 gave each target, except the last row.

| Measure | Baseline | Target |
| --- | --- | --- |
| Target models with the full verdict of their reference | 0 of 6 | 1 of 6, `twophase` |
| Called operations that label an edge | 0 of 37 | 7 of 37 |
| Reference properties with a verdict | 0 of 39 | 4 of 39 |
| Postconditions with a verdict | 0 of 86 | 14 of 86 |
| `twophase`, distinct and generated states | 1 distinct | 288 and 1146 |
| `twophase`, faulty version | refused, exit 4 | `NoDeadlock` violated, exit 12 |
| A violated invariant over named context variables | `pass`, exit 0 | `invariant_violated`, exit 12 |
| Called operations of the faulty `twophase` that never run and that the scope line names | 0 of 1 | 1 of 1 |

- [ ] Build phase: High weight, because no commit changes USE and the change alters what a verdict covers. Each commit runs only the targets it names, with `--config=ci`.
  1. Target models. The six models with their faulty versions, requirements, notes and scenarios, and `expected.tsv` for each. A reference written for the set is committed. A public reference is named by repository, commit, path and sha256. `targets.py` derives the pools and the `init` operation from `start.cmd`, runs both versions, compares with `expected.tsv` and writes `targets.tsv`. TLC stops at the first violation, so the runner compares counts on a passing version only. Check: the rerun gives the baseline above, `ruff check` passes, and a changed count in `expected.tsv` makes the runner exit 1.
  2. Test, then code: named context variables. Check: the test fails on the parent with exit 0 on finding 2, and passes after the code.
  3. Test, then code: enumerations, navigation, `isDefined`, `including` and `subsets`. Check: `StateLoweringTest` and `EmitterTest` fail on the parent with `ENUM_TYPE`, `UNKNOWN_EXPRESSION`, `UNKNOWN_OPERATION` and `END_CONSTRAINT`, and pass after the code.
  4. Test, then code: the call with its contract, `@pre`, and `oclIsEnabled()` over a navigation. Check: the tests fail on the parent with `UNKNOWN_STATEMENT`, `POSTCONDITION` and `ENABLED_OUTSIDE_INVARIANT`, and pass after the code.
  5. Test, then code: `never_enabled` per called operation. Check: the faulty `twophase` without `NoDeadlock` exits 3 and names `rcvAbortMsg`.
  6. Skill: maintain `verify-tla-plugin-expr` for n-14, n-15, n-16 and n-18, with pstack `maintain-formal-verification-skill`. Check: it passes on the head and fails on each broken variant.
  7. Skill: maintain `verify-tla-plugin-process` for n-17 and n-19 in the same way. Check: as commit 6.
  8. Skills: a `verify-tla-plugin` journey on `twophase` and its faulty version, the journeys whose status changes, and `ci/verification-sync.sh`. Check: each journey passes on the head.
  9. Rerun of `targets.tsv` and `corpus.tsv`. Check: every target above is met, and `corpus.tsv` keeps 0 disagreements.
  - Unit: the targets of commits 2 to 5 pass.
  - Live: `twophase.use` exits 0 with 288 states, and its faulty version exits 12 on `NoDeadlock`.
  - Formal: the two skills of commits 6 and 7. Each broken variant must fail.
  - Perf: none.
  - Cost, inferred from the size of the scratch copy and the measured cost of U18a's roles: $19 for the whole unit, of which the spec takes $4, the target runner $1, the tests $2.50, the code $1.50, the judges $6, the blind pass $2 and the close $2.
