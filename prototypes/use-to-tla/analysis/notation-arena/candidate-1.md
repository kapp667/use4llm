# Candidate 1: a `label` statement in SOIL, compiled by a translator stage

The author writes one operation with labels in its body. The fork's USE runs it as one atomic call. A translator stage, `Split`, rewrites it into the segment form of phase B. Nobody writes the segment form by hand. Labels: measured (run here, probes not committed), read, inferred.

## 1. The notation

### Chosen shape: a labelled statement

```
labelledStat ::= "label" IDENT ":" singleStat
```

`label` is a contextual keyword. The rule fires only on the tokens `IDENT("label") IDENT COLON`, which no other SOIL statement starts with, so a model that uses `label` as an attribute name still parses (inferred from `SoilBase.gpart:48-70`, read). A label prefixes a statement. It cannot end a body.

The birth example, on an existing person as in civstat:

```
class Person
attributes
  name : String
operations
  birth(n : String)
  begin
    declare free : Boolean;
    label check:
    free := Person.allInstances->forAll(q | q.name.isUndefined() or q.name <> n);
    label write:
    if free then self.name := n end
  end
  pre unborn: self.name.isUndefined()
end
```

Read atomically, `nameIsUnique` holds. Read as segments, two calls can both pass `check` before either reaches `write`.

An operation with two locals and a loop across a split:

```
class Register
attributes
  n : Integer
operations
  incBy(k : Integer)
  begin
    declare i : Integer, t : Integer;
    label init:
    i := 0;
    label loop:
    while i < k do
      t := self.n;
      label write:
      self.n := t + 1;
      i := i + 1
    end
  end
  pre positive: k > 0
  post added: self.n = self.n@pre + k
end
```

Stock USE 7.5 rejects the labelled `inc` body with `missing 'end' at 'write'` (measured). The hand-compiled segment form of `incBy` runs in USE 7.5: two interleaved `incBy(1)` calls end with `n = 1` (measured).

### Rejected shape: an operation annotation that names split points

```
@tla(segments="check@2 write@3")
birth(n : String) ...
```

This parses in USE 7.5 today (measured, on an operation and on a `pre` clause). It costs no grammar. It is rejected for three reasons:

- The split points then have two owners: the body, and the positions in the annotation. Any edit to the body shifts the positions with no error. The LLM bridge makes this drift likely.
- A position cannot point inside a `while` or an `if` without an unchecked path syntax in a string.
- `Annotatable` keeps annotations in a `Map<String, MElementAnnotation>` keyed by name (read, `uml/mm/Annotatable.java`), so one operation cannot carry two `@split` annotations. All split points must share one string.

A third shape, top-level `begin ... end` blocks named by an operation annotation, runs in USE 7.5 (measured) but cannot split inside a loop.

## 2. Data shapes

Input: the fork's `MModel`, where a labelled statement is an `MLabelledStatement(String name, MStatement inner)`, plus the parsed settings.

```java
record SplitInput(MModel model, Settings settings);

record LabelledOp(MOperation op, CallClass call, List<Segment> segments, List<Snapshot> snapshots);
record CallClass(String name, MClass target, List<Field> fields);   // "PersonBirthCall"
record Field(String name, Type type, Origin origin);
enum Origin { PC, TARGET, PARAM, LOCAL, RESULT, SNAPSHOT }
record Segment(String label, boolean entry, MStatement body, Set<Exit> exits);
sealed interface Exit permits Goto, Done {}
record Goto(String label) implements Exit {}
record Done() implements Exit {}
record Snapshot(String field, Expression atPre);                   // pre_1 <- self.n@pre

record SplitOutput(String segmentModel, Settings segmentSettings,
                   Optional<Refinement> refinement, List<Refusal> refusals);
record Refinement(String hiddenClass, Map<MOperation, String> commitSegment);
```

`segmentModel` is USE text, printed with `MStatement.toConcreteSyntax` (read, `MStatement.java:100`). The stage reparses it before translation, so the model that TLC checks and the model that replay runs are the same file.

## 3. Rewrite rules

Each rule applies to an operation `C::o` whose body holds at least one label. An operation with no label is unchanged and stays one atomic step.

1. **Call class.** `C` + `o` capitalized + `Call`, for example `PersonBirthCall`. Its fields are `pc : String`, `target : C`, one field per parameter with the same name, one per `declare`d local, `result` if `o` has a result type, and `pre_<i>` per distinct `e@pre` in the postconditions. A local whose name clashes with a parameter is refused.
2. **pc values.** The label names, plus `'done'`. An undefined `pc` is a fresh record. Label names are unique per operation, and `done` is reserved.
3. **Placement.** The first statement after `declare` must carry a label, which names the entry segment. A label may prefix any statement of a sequence inside `if` and `while`, at any depth. A label inside a `for` body is refused. A `while` whose body holds a label must itself be labelled. A statement after an `if` whose branches hold a label must be labelled, or the `if` must end the body. These are PlusCal's rules (read, `sources.md` 1.1).
4. **Segment bodies.** `C(stmts, k)` compiles a statement list with continuation `k`:
   - `C(empty, k)` is `self.pc := k`.
   - `C(label M: s; rest, k)` is `self.pc := 'M'`. Segment `M` is `C(s; rest, k)`.
   - `C(if e then A else B end; rest, k)`, with a label in `A` or `B`, is `if e' then C(A, k') else C(B, k') end`, where `k'` is the label that starts `rest`, or `k` if `rest` is empty.
   - Segment `W` of `label W: while e do A end; rest` is `if e' then C(A, 'W') else C(rest, k) end`.
   - `C(s; rest, k)`, with no label in `s`, is `s'; C(rest, k)`.

   `k` at the top level is `'done'`. No segment holds a `while` with a label, so the translator's refusal of `while` (read, `Ops.java:866-873`) no longer applies to split loops.
5. **Names in segments.** `self` becomes `self.target`. A parameter `p` becomes `self.p`. A local `x` becomes `self.x`, and `x := e` becomes `self.x := e`. `result` becomes `self.result`. `declare` is dropped.
6. **Entry step.** `o_<entry>(target : C, p1 : T1, ...)`. Its body stores `self.target`, each `self.p_i` and each `self.pre_j`, with `e_j` evaluated on `target`, then runs `C(entry statements)`. Its guards are `pre fresh: self.pc.isUndefined()`, `pre target: target.isDefined()`, then each original precondition with `self` replaced by `target`, under its own name. The entry is atomic with the first segment, as the grouped step of phase B (measured there).
7. **Other segments.** `o_<L>()` with `pre at<L>: self.pc = '<L>'`.
8. **Postconditions.** Each one goes to every segment that can exit with `Done`, as `post <name>: self.pc = 'done' implies P'`. `P'` replaces `e@pre` with `self.pre_j` and applies rule 5. No `@pre` is left, so the translator's reading of `@pre` as the state before the last step (read, `Ops.java:733-760`) does not matter.
9. **Settings.** A new input line `calls C::o N` replaces `step call C::o`. It emits `objects CoCall N`, `step new CoCall call o_<entry>`, one `step call CoCall::o_<L>` per other label, and `domain C objects` if the input has none. `calls C::o N reuse` also emits `step call CoCall::o_<entry>`, widens `fresh` to `self.pc.isUndefined() or self.pc = 'done'`, and makes the entry set every local to `null`. Every other line is copied.

The birth output under `calls Person::birth 2` is `birth-target.use` with renamed features (inferred, to be measured in phase D):

```
class PersonBirthCall
attributes
  pc : String
  target : Person
  n : String
  free : Boolean
operations
  birth_check(target : Person, n : String)
  begin
    self.target := target; self.n := n;
    self.free := Person.allInstances->forAll(q | q.name.isUndefined() or q.name <> self.n);
    self.pc := 'write'
  end
  pre fresh: self.pc.isUndefined()
  pre target: target.isDefined()
  pre unborn: target.name.isUndefined()
  birth_write()
  begin
    if self.free then self.target.name := self.n end;
    self.pc := 'done'
  end
  pre atWrite: self.pc = 'write'
end
```

For `incBy`, `incBy_init(target, k)` stores `pre_1 := target.n` and sets `i := 0`, then `incBy_loop()` with the `while` test and `post added: self.pc = 'done' implies self.target.n = self.pre_1 + self.k`, then `incBy_write()`. Its hand version runs in USE 7.5, including reuse with `self.t := null` (measured).

## 4. Positions on the open items

- **Guard rule.** The call site decides, so no per-precondition annotation is needed. A precondition of an operation that a settings step calls is a guard, since the environment only starts allowed calls. This is rule A, as the translator does today (read, `Ops.java:633`, `:659`). A precondition of a nested callee is an obligation of the calling segment and becomes a checked property, so a violation is reported. `pc` guards are always guards. In USE, a false `pc` guard is a shell user's scheduling mistake, and an error is right. Replays only take enabled steps (phase B step 4). The translator already sets `CHECK_DEADLOCK FALSE` (read, `Ops.java:304`), so a finite pool that runs out reports no deadlock.
- **Postconditions with `@pre`.** Rule 8 stores each `@pre` value at entry and checks the postcondition when the call ends. Under interleaving it can fail for an operation that is correct alone. If one `incBy(1)` runs inside another, the outer one ends with `n = 2` and `pre_1 = 0` (inferred). That is a true finding about the contract under interference.
- **Nested calls.** Version 1 refuses a call to any SOIL operation inside a labelled body, as the translator does today (read, `Ops.java:870`, `:885`). Version 2 inlines an unlabelled callee into the segment. For a labelled callee, the calling segment creates the callee's record with a plain `new`, sets its fields and its `pc` to the callee's entry label, and moves to a generated label `<L>_ret`, guarded by `self.child.pc = 'done'`. The callee's preconditions become postconditions of the spawning segment (inferred, not measured).
- **Records that end.** No `destroy`. With `calls C::o N`, a record in `done` stays, and `N` bounds the calls of a behaviour. With `reuse`, `N` bounds the concurrent calls, and behaviours can be infinite over finite states. Re-entry on a `done` record works in USE 7.5 (measured).
- **Invariants at intermediate states.** Every model invariant holds in every state, including between segments. That is how the birth race is found. An invariant that only holds when no call is open carries `@tla(at="quiescent")`. Invariant clauses accept annotations (read, `USEBase.gpart:433`). The translator then emits `Quiescent => Inv`, where `Quiescent` says every call record has an undefined `pc` or `'done'`. `replay.py compare` applies the same rule to USE's verdicts. The existing `invariants after C::op` setting (read, `Settings.java:152-157`) stays for other uses.
- **Refinement mapping.** The abstract model is the labelled source read atomically, translated with `step call C::o`. Shared classes have the same pools in both specs, so object identity maps to itself (inferred from the `O_Person1` naming). The mapping hides the call class, `Abs == INSTANCE Atomic WITH st <- Hide(st, "PersonBirthCall")`, checked as `PROPERTY Abs!Spec`. A segment that writes only call-class features maps to a stutter. The one segment per path that writes shared features is the commit segment and maps to the abstract step. With several such segments on a path, as in `incBy`'s loop, the stage emits no refinement and says why. For birth, the second `write` is no abstract `birth` step, since `free` is false in its pre-state, so TLC rejects the refinement (inferred). The translator's `last` is not a function of the concrete state, so the abstract instance must omit it, the one translator change the mapping needs (inferred).

## 5. Where the tool lives

`Split` is a stage of the translator plugin, run by `tlaops` when the model holds a label. It writes `<model>.segments.use` and `<model>.segments.settings`, reparses them and translates them. There is no second command to run.

| Where | File | Change | Cost class |
|---|---|---|---|
| USE | `grammars/base/SoilBase.gpart` | `labelledStat` alternative in `singleStat` | grammar |
| USE | `parser/soil/ast/ASTLabelledStatement.java`, new | AST node, generates the statement | grammar |
| USE | `uml/sys/soil/MLabelledStatement.java`, new | `execute` runs `inner`, so USE runs the operation atomically | metamodel |
| USE | `uml/sys/soil/MStatementVisitor.java` | one `visit` method. No other implementor in `use-core` (read) | metamodel |
| Translator | `Split.java`, new | rules 1 to 9 | grammar |
| Translator | `Settings.java` | `calls C::o N [reuse]` | none |
| Translator | `TlaOpsCommand.java` | run `Split` first | none |
| Translator | `Ops.java` | quiescent invariants, abstract instance without `last`, refinement property | annotation |
| Translator | `scripts/replay.py` | quiescent verdicts | annotation |

No file has the evaluator class. The evaluator, the call stack and `MSystem` are unchanged.

## 6. Keeping split points accurate across the code bridge

A label marks a point where the code can be interleaved: an `await`, an I/O call, a lock release, a transaction commit. The code owns where these points are. The model mirrors them by name.

- **Markers in code.** At each such point, the code calls `trace("Person::birth", "write")` or a comment marker `use:label Person::birth write`. The label set and order per operation must equal the code's markers per function. A static check compares them and fails on any difference.
- **Unmarked yields.** A lint flags an `await` or a commit with no marker before it in a marked function (inferred, per language).
- **Trace validation.** Code tests run with tracing on and log `(call id, operation, label, projected state)`. `replay.py` replays the log in the segment model. The first step that USE refuses or whose state differs names the operation and the label that drifted.
- **On drift.** Fix the model to match the code, then rerun `tlaops` and TLC. Generated files carry a header, and nobody edits them.

## 7. Phase D probe

The probe builds the grammar change and `Split`, then runs both examples.

1. The fork parses both labelled models, and a model with an attribute named `label`.
2. In the fork's USE, the labelled birth gives the atomic result in both scenarios: `nameIsUnique` holds.
3. `tlaops` on the labelled birth with `calls Person::birth 2` emits a model equal to `birth-target.use` up to a rename table and the split of `unborn` into two preconditions, with 0 refusals. The input settings keep `step new Person`. TLC reports the `nameIsUnique` violation in a 7-state trace, and the full graph has 257 distinct states, as in phase B.
4. The replay of that trace agrees: 9 of 9 states equal, 6 of 6 verdicts agree.
5. Mutation: with `label write:` removed, TLC finds no violation.
6. `incBy` with `calls Register::incBy 2` and `k` in `{1, 2}` translates with 0 refusals. TLC reports `Post_..._added` violated, and the trace replays in USE.
7. The refinement property for birth fails on the race trace. With `label write:` removed, it holds.

Pass: all seven hold. A failure is recorded with its reason, and step 3's diff names the first rule that differs.

## 8. Rationale

- Operation annotation with positions, and named top-level blocks: rejected in section 1.
- Small-step SOIL interpreter: synthesis way B, about 10 evaluator files. Phase B made it unnecessary.
- A guard clause, or `@guard` per precondition: the call site already decides. A later `label L when e:` can add an `await` guard in the same rule, at an evaluator cost in USE.
- A USE plugin command or a standalone program: one more step for the author, or a second parser.
- Hand-written segment models beside the source: the duplication the owner rejected.
