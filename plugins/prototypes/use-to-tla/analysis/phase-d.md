# Phase D, units D2, D3 and D4a: the Split stage

Unit D2 builds `Split`, the translator stage that rewrites a labelled operation into the segment form of phase B. It handles straight-line bodies only. A `while` loop, or a label inside an `if`, a `for` or a nested block, is unit D3, and `Split` refuses it. This note records criteria 3, 4 and 5 of `notation.md`. Labels follow `TLA-HYPOTHESIS.md`: measured, read, inferred.

`analysis/phase-d/run-d2.sh <out dir>` reruns every number below from scratch. It builds the USE fork (`USE_FORK`), copies a USE 7.5.0 release (`USE_RELEASE`) with its USE jars replaced by the fork's, builds the translator against that copy, and runs TLC from `TLA2TOOLS`. The probe models and settings are in `analysis/phase-d/`.

## Verdict

| Criterion | Outcome |
|---|---|
| 3. `tlaops` with `calls Person::birth 2` writes `birth-target.use` up to a rename table, with 0 refusals. TLC finds the violation in 7 states. The full graph has 257 distinct states | Holds for the refusals and every TLC number. The text differs from `birth-target.use` in one precondition, which the design's rule 6 asks for |
| 4. The replay agrees, 9 of 9 states and 6 of 6 verdicts | Holds |
| 5. Without `label write:`, TLC finds no violation. An operation with no label is copied byte for byte. Two runs give identical output | Holds |

## The input

`birth-labelled.use` is the `birth` of phase B on an existing person, written once (read):

```
birth(n : String)
begin
  declare free : Boolean;
  free := Person.allInstances->forAll(q | q.name.isUndefined() or q.name <> n);
  label write:
  if free then
    self.name := n
  end
end
pre unborn: self.name.isUndefined()
```

The statements before `label write:` form the entry segment. `birth-labelled.settings` holds the lines of phase B's `target.settings`, with the `BirthCall` pool and its two steps replaced by `calls Person::birth 2` (read).

## Criterion 3: the generated model

Holds for the refusals and the TLC numbers. The text has one difference (measured).

```
tlaops: 1 labelled operations split into gen/birth-labelled.segments.use, 2 operations translated, 0 refused, 1 checks, written to gen
```

`run-d2.sh` renames the identifiers of `birth-target.use` by `rename.tsv`, drops comment lines on both sides and diffs:

```
@@ -22,3 +22,4 @@
   pre fresh: self.pc.isUndefined()
-  pre unborn: target.isDefined() and target.name.isUndefined()
+  pre target: target.isDefined()
+  pre unborn: target.name.isUndefined()
lines that differ: 3
```

Every other line is equal, including the layout of the bodies. Rule 6 of candidate 1 puts the receiver's guard in its own precondition, `pre target`, and keeps the author's precondition under its own name. Phase B's hand-written target folded the guard into `unborn`. A rename table cannot join two preconditions, so the text is not equal. `Split` follows rule 6, because the author's precondition then keeps its text and its name in USE's messages. Candidate 1's section 3 shows the same two preconditions. The two forms enable the same steps, and TLC gives the same numbers for both (measured):

| Run | Invariant run | Trace states | Full graph |
|---|---|---|---|
| Generated segment model | violated, 208 distinct states | 7 | 257 distinct states, depth 7 |
| Phase B's `birth-target.use`, same build, as a control | violated, 208 distinct states | 7 | 257 distinct states, depth 7 |

The rename table has six entries. The model name changes, and the call class `BirthCall` becomes `PersonBirthCall`. The segment operations `birthCheck` and `birthWrite` become `birth_entry` and `birth_write`. The receiver parameter `p` becomes `target`, and the field `aName` takes the parameter's name `n`.

The entry segment uses the entry step's own parameters, `target` and `n`, as phase B's target does. The other segments read them from the record as `self.target` and `self.n` (read, `Split.renames`).

## Criterion 4: the replay

Holds (measured). `replay.py` turns the TLC trace into USE commands, which run on the generated `birth-labelled.segments.use` in the fork's USE:

```
run  steps  states_compared  states_equal  use_errors  tlc_end                         use_end                    verdicts_compared  verdicts_agree  result
gen  6      9                9             0           invariant Person::nameIsUnique  inv Person::nameIsUnique   6                  6               agree
```

## Criterion 5: no label, byte-for-byte copy, determinism

Holds (measured).

- **Without `label write:`.** `run-d2.sh` deletes that one line and keeps the settings, `calls Person::birth 2` included. A `calls` line on an operation with no label gives a call class with one segment, so `birth_entry` runs the whole body in one step. TLC reports `No error has been found`, with 45 distinct states and depth 5. The 45 is not analyzed. It is lower than 257 because no record waits at `write`.
- **An operation with no label.** In `copy.use`, the operation `rename` carries odd spacing and comments. Its 187 bytes, from the marker comment before it to the marker comment after it, appear verbatim in the segment model. `Split` copies all text outside the labelled operations unchanged (read, `Split.model`).
- **Two runs.** Two `tlaops` runs on the same input give identical `birth-labelled.segments.use`, `birth-labelled.segments.settings`, `UseOps.tla`, `UseOps.cfg`, `ops.tsv` and `types.tsv`.

## Refusals

Both bodies of unit D3 are refused with a message, and nothing is translated (measured):

```
tlaops: split refused Register::incBy: a while loop in a labelled body is not handled yet
tlaops: split refused Register::bump: a label inside an if, a for or a nested block is not handled yet: only a statement of the body's top-level sequence may carry a label
```

`Split` also refuses a postcondition with `@pre`, a parameter that the body assigns, a name bound again inside the body, and a name used twice among `pc`, `target`, the parameters and the locals (read, `Split.labelled` and `Split.rewrite`). No probe covers these four.

## How Split works

`Split` works on the model's text, not on the compiled model. USE prints a compiled expression with added types and parentheses, so a printed segment model could not equal the author's text (inferred from `MStatement.toConcreteSyntax`). The compiled model decides which operations to split, and gives the types of the parameters and the locals. `Split` checks that its reading of each body has the same statements and labels as the compiled body, and refuses the operation otherwise.

`tlaops` runs `Split` when an operation holds a label or a `calls` line names one. It writes `<model>.segments.use` and `<model>.segments.settings` to the output folder, compiles the segment model again, and translates that model. TLC and the replay therefore read the same file.

## What this unit does not test

- Postconditions. Without `@pre`, `Split` writes them on the last segment as `self.pc = 'done' implies (...)`, but no probe has one. With `@pre`, they are refused.
- Loops, labels inside an `if`, `reuse` and the refinement check. These are units D3 and later, criteria 6 and 7.

## Unit D3: loops, ifs, @pre and reuse

Unit D3 extends `Split` to the rest of rule 4 of candidate 1, and to rules 8 and 9. A label may now prefix a statement inside a `while` body or a branch of an `if`. A postcondition may read `e@pre`. A `calls` line may end with `reuse`. `analysis/phase-d/run-d3.sh <out dir>` reruns every number below from scratch, with the same variables as `run-d2.sh`. It runs `run-d2.sh` first and uses the USE home and translator that script builds. The probes are `incby.use`, `bump.use` and their settings in `analysis/phase-d/`.

### Verdict

| Criterion | Outcome |
|---|---|
| 1. `incBy` with two locals and a loop across a split, `calls Register::incBy 2`, `k` in {1, 2}, translates with 0 refusals. TLC reports `added` violated, and the trace replays in USE | Holds. The trace has 9 states. The replay agrees on 11 of 11 states and 1 of 1 verdicts |
| 2. An `if` across a split translates, and its trace replays | Holds. `bump` violates its invariant in a 6-state trace. The replay agrees on 8 of 8 states and 5 of 5 verdicts |
| 3. With N = 1 and `reuse`, a second call starts after the first reaches `done` | Holds. The trace runs `bump_entry` again on the record whose `pc` is `done`. The replay agrees on 7 of 7 states and 5 of 5 verdicts. Without `reuse`, TLC finds no violation in 4 states |
| 4. `run-d2.sh` still passes unchanged | Holds for every D2 number. Its last two lines changed, because D3 translates the two bodies that D2 refused |

### How Split reads a body now

`Split` reads the body's text into a tree of statements: a labelled statement, an `if` with its two branches, a `while` with its body, and a plain statement that holds no label (read, `Split.seq` and `Split.stmt`). `Split.segments` applies rule 4 to the tree with a continuation label. A labelled statement starts a segment, and the code before it ends with `self.pc := '<label>'`. A labelled `while` becomes a segment that tests the loop condition. Its `then` branch runs the loop body with the loop's own label as the continuation. Its `else` branch runs the statements after the loop. An `if` whose branches hold a label sets `pc` in each branch. The value is the label of the next statement, or the continuation when the `if` ends its sequence.

`Split` still checks its reading against the compiled body. The top-level statement count and the labels, in text order, must match (read, `Split.labelled`).

### Criterion 1: incBy

Holds (measured). `incby.use` is the `incBy` of candidate 1, section 1, with `n : Integer init: 0`. Without an initial value, `n` stays undefined, and `undefined + 1` is undefined, so no step changes `n`. `incby.settings` gives `Integer` the domain 1 and 2 and calls `incBy` through 2 records.

```
tlaops: 1 labelled operations split into incby/incby.segments.use, 3 operations translated, 0 refused, 1 checks, written to incby
```

The call class `RegisterIncByCall` has the fields `pc`, `target`, `k`, `i`, `t` and `pre_1`. `incBy_init` stores `self.pre_1 := target.n` and sets `i`. `incBy_loop` tests `self.i < self.k`, and it carries `post added: self.pc = 'done' implies (self.target.n = self.pre_1 + self.k)`. Only `incBy_loop` can set `pc` to `done`, so the postcondition goes on that segment alone (rule 8). `incBy_write` writes `n`, increments `i` and jumps back to `loop`.

TLC reports `Post_RegisterIncByCall_incBy_loop_added` violated, with 200 distinct states and a 9-state trace. Both calls have `k = 1`. Call 1 writes `n = 1`. Call 2 then reads 1 and writes 2. Call 1 exits its loop, and `n = 2` differs from `pre_1 + k = 1`. No update is lost. The postcondition fails because another call changed `n` while call 1 was running, and `added` assumes that no other call interferes.

```
run    steps  states_compared  states_equal  use_errors  tlc_end                                             use_end     verdicts_compared  verdicts_agree  result
incby  8      11               11            0           postcondition RegisterIncByCall::incBy_loop::added  post added  1                  1               agree
```

The replay compares 11 states. These are the 9 trace states, plus the state after each of the 2 `new+call` steps creates its record and before the body runs (read, `replay.py`). The model has no invariant, so the only verdict is the postcondition on the last step.

### Criterion 2: an if across a split

Holds (measured). `bump.use` is the `bump` that D2 refused, with `n : Integer init: 0` and the invariant `atMostOne: self.n <= 1`. `bump_entry` ends with `if k > 0 then self.pc := 'write' else self.pc := 'done' end`. The `if` ends the body, so its empty `else` jumps to `done`. Under `calls Register::bump 2`, TLC reports `atMostOne` violated after 15 distinct states, with a 6-state trace. The two calls run one after the other, and `n` reaches 2. The replay compares the 6 trace states and the 2 states after a `new+call` step, and all 8 are equal. It agrees on 5 of 5 verdicts, one `atMostOne` check after each step.

### Criterion 3: reuse

Holds (measured). `calls Register::bump 1 reuse` gives a pool of one record and three steps: `new ... call bump_entry`, `call bump_entry` and `call bump_write`. The entry's guard is `pre fresh: self.pc.isUndefined() or self.pc = 'done'`, and the entry sets the local `t` to `null` before the body. The trace steps are:

```
state 3: new+call O_RegisterBumpCall1 RegisterBumpCall::bump_entry(O_Register1, 1), pc "write"
state 4: call O_RegisterBumpCall1 RegisterBumpCall::bump_write(), pc "done"
state 5: call O_RegisterBumpCall1 RegisterBumpCall::bump_entry(O_Register1, 1), pc "write"
state 6: call O_RegisterBumpCall1 RegisterBumpCall::bump_write(), pc "done"
```

The one record starts a second call at state 5, after it reached `done` at state 4. `atMostOne` fails at state 6. TLC explores 6 distinct states, and the replay agrees on 7 of 7 states and 5 of 5 verdicts. The control, `calls Register::bump 1` without `reuse`, finds no violation in 4 distinct states, because one record runs one call.

In `bump`, the entry sets `self.t := null` and then `self.t := target.n`. The first assignment has no effect here. Rule 9 resets every local, because a local that the body assigns on some paths only would otherwise keep the value of the previous call (inferred).

### Criterion 4: run-d2.sh

Holds (measured). `run-d2.sh` exits 0, and every number of its criteria 3, 4 and 5 is unchanged. These are the 3 lines that differ from `birth-target.use`, 208 and 257 distinct states, 7 trace states, a replay of 9 of 9 states and 6 of 6 verdicts, 45 states without the label, a 187-byte verbatim copy, and 6 identical files. Its last section now prints `0 refused` for `refuse-while.use` and `refuse-if.use`, where D2 printed two refusals.

### What Split still refuses

`Split` refuses the following with a message, and then translates nothing (read, `Split.labelled`, `Split.segments` and `Split.rewrite`):

- A label inside a `for` body, or inside a nested block that declares variables.
- A `while` whose body holds a label, when the `while` carries no label itself.
- A statement after an `if` whose branches hold a label, when that statement carries no label.
- `@pre` in a precondition, or `@pre` after an expression that is not a property chain such as `self.n` or `self.items->size()`.
- A body that assigns a parameter, a name bound again inside the body, or a name used twice among `pc`, `target`, the parameters, the locals and the `pre_i` fields.
- `contract`, `invariants after` or `skip` for a labelled operation.

No probe covers these refusals.

### What this unit does not test

- A label on the first statement of a loop body, nested loops, and an `if` with labels in both branches. Rule 4 covers them, but no probe runs them.
- Two different `e@pre` expressions, or one `e@pre` read twice. `Split` gives each distinct text one field.
- The refinement check, criterion 7.

## Unit D4a: invariants checked only when no call is open

`analysis/phase-d/run-d4a.sh <out dir>` reruns every check below from scratch, and exits 0.

### Verdict

Holds (measured). An invariant marked `@tla(at="quiescent")` is checked only in states where every call record is idle or `done`. An invariant without the annotation is checked in every state, as before.

### How it works

USE's grammar already accepts an annotation set before `inv`, and `Split` copies the `constraints` section verbatim, so the annotation reaches the segment model. `TlaOpsCommand` gives `Ops` the call record classes that `Split` made. For a marked invariant, `Ops` writes one `Quiescent` operator, which is true when the `pc` of every call record is `Undef` or `"done"`. The check is then `Quiescent => Inv_..._value(st) = TRUE`. With no call record class, `Quiescent` is `TRUE`. Any other value of `at` refuses the invariant in `ops.tsv`.

### The probe

`transfer.use` moves `k` from `a` to `b`. It debits in one segment and credits in the next, so `total: self.a + self.b = 2` is broken between the two segments. `transfer.settings` calls `Bank::move 2`, with `k` in `{1}`. The script derives two variants. `plain.use` drops the annotation. `lost.use` credits nothing, so the call ends with the total broken.

### Checks

1. Without the annotation, TLC reports `Inv_Bank_total` violated after 3 distinct states. The trace has 3 states. In the last one, `a = 1`, `b = 0`, and the `pc` of the first record is `"credit"`, so a call is open.
2. With the annotation, TLC finds no error in 14 distinct states.
3. In the control `lost.use`, with the annotation, TLC still reports `Inv_Bank_total` violated, after 6 distinct states. The trace has 4 states. In the last one, `a = 1`, `b = 0`, the first record is `"done"` and the second is idle, so no call is open.
4. The fork's USE loads the annotated model, and `check` prints `checking invariant (1) 'Bank::total': OK.` with no error.
5. `run-d3.sh` exits 0 and prints the numbers of D2 and D3 unchanged. The 11 `UseOps.tla` files that `run-d3.sh` and `run-d2.sh` generate are byte for byte those of the D3 run before this change. That comparison was made once by hand, outside the script.

### What this unit does not test

- An unknown `at` value. `Ops` refuses it, but no probe runs it.
- A marked invariant together with `invariants after` or `after-calls`, where the settings mark and `Quiescent` both apply.

## Unit D4b: the split spec refines the atomic spec

`analysis/phase-d/run-d4b.sh <out dir>` reruns every check below from scratch, and exits 0.

### Verdict

Criterion 7 holds (measured). TLC reports the property `Refines` violated for the racy `birth`, and finds no error for the `birth` that computes `free` in `write`. The racy counterexample is not the one phase B found. TLC finds a shorter race on the precondition `unborn`, described in check 1.

### How it works

The settings line `refines atomic` turns the property on. Without the line, `tlaops` writes the same files as before. A switch is lighter than an always-on property, because the property adds a module for TLC to parse and a check to every run. The switch also keeps the outputs of `run-d2.sh`, `run-d3.sh` and `run-d4a.sh` unchanged.

With the line, one `tlaops` run writes two modules from the one USE model.

- `UseOpsAtomic.tla` is the atomic spec. `Ops` translates the model as loaded, so a `label` statement runs its inner statement and each call is one step. Each `calls C::o N` line becomes `step call C::o`. The module has the variable `st` only, with no `last`, no invariants and no postconditions, because it serves only as the abstract `Spec`.
- `UseOps.tla` is the split spec, as before, plus the mapping and the property. The cfg lists `PROPERTY Refines` next to the invariants.

```
AtomicBase == INSTANCE UseOpsAtomic
AbsSt == [objs |-> st.objs \cap AtomicBase!AllObjs, cls |-> [o \in AtomicBase!AllObjs |-> st.cls[o]],
          att |-> [k \in DOMAIN AtomicBase!InitState.att |-> [o \in DOMAIN AtomicBase!InitState.att[k] |-> st.att[k][o]]],
          lnk |-> [k \in DOMAIN AtomicBase!InitState.lnk |-> st.lnk[k]]]
Atomic == INSTANCE UseOpsAtomic WITH st <- AbsSt
Refines == Atomic!Spec
```

The mapping keeps the objects, attributes and links of the atomic model and drops the call records. The brief proposed a second choice, an abstract call record that stays idle until the concrete call is `done`. The atomic spec has no call records, because its one-step path makes none, so the mapping has nothing to map them to. A step that changes only call records changes no mapped value, so it is a stuttering step. A call then takes effect as one atomic step, at the segment that writes the objects. `AtomicBase` instantiates the atomic module with `st` unchanged, which only lets the mapping read the pools and keys of `InitState`.

### When the mapping is sound

The mapping fits a labelled operation when one segment at most writes objects that are not call records, and the last statement of that segment sets `pc` to `'done'`. Every other segment writes only its own call record. `TlaOpsCommand` checks this rule on the compiled segment model before it writes the atomic module. A body that breaks the rule gets the message `tlaops: refines atomic: C::o writes objects in segment <label>, which does not end the call` or `... writes objects in two segments, <a> and <b>`. No module, cfg or property is written then. `transfer.use` of D4a, which debits in `entry` and credits in `credit`, gets the first message (measured by hand, outside the script). The atomic spec must also translate. If `Ops` refuses one of its operations, `tlaops` stops with the refusal and writes no property.

The property is a safety property, and it has three limits.

- A precondition is checked at entry, and the atomic step happens later, at the segment that writes. A call whose precondition no longer holds at that segment is a violation. Check 1 shows that this is the first race TLC finds.
- A call that stays open forever, or that ends with no effect, maps to an atomic call that never ran. The property does not report it.
- The concrete bound of N calls only narrows the concrete behaviours. The atomic spec has no bound, so the bound cannot make the property fail.

### The probes

`birth-labelled.use` is the racy `birth` of D2. It computes `free` in the entry segment and writes the name in `write`. `birth-fixed.use` moves `label write:` above the assignment of `free`, so the check and the write run in one segment. The label is then the first statement, so `Split` makes `write` the entry segment, and the call has one segment. `refines.settings` is `birth-labelled.settings` with `refines atomic`.

### Checks

1. Racy `birth`: TLC reports `Action property ... of module UseOpsAtomic is violated` after 179 distinct states. The trace has 6 states. Two calls enter on the same person, with `'Ada'` and then `'Bob'`. Both pass `unborn` at entry. The first write sets the name to `'Ada'`, and the second sets it to `'Bob'`. No atomic step leads from `'Ada'` to `'Bob'`, because `unborn` fails. The invariant `nameIsUnique` still holds at that state, so the property finds a race that the invariant check misses. `replay.py` replays the trace in the fork's USE on the generated segment model. USE runs the 5 steps with no error, and the 8 states compared are equal. USE has no check for a relation between two states, so for an action property `compare` checks the steps and states only. The script then runs the last step as one atomic call in the fork's USE, on the model without its label. USE refuses `birth('Bob')` on a person named `'Ada'`, with `precondition unborn ... does not hold`.
2. Fixed `birth`: TLC checks `Refines` and `Inv_Person_nameIsUnique`, and finds no error in 45 distinct states.
3. Control: the script changes the atomic spec of the fixed `birth` to always write `'Ada'`. TLC then reports `Refines` violated after 6 distinct states, with a trace of 3 states.
4. `run-d4a.sh` exits 0 and prints the numbers of D2, D3 and D4a unchanged. The 41 `UseOps.tla`, `UseOps.cfg` and segment model files that it generates are byte for byte those of the D4a run before this change. That comparison was made once by hand, outside the script.

### What this unit does not test

- The fixed `birth` has one segment, so check 2 shows that the mapping accepts an atomic call. It does not show a split call with two or more segments that holds. Such a body needs a precondition that no other call can falsify between entry and write.
- `refines atomic` with links, with `reuse`, with loops, or with more than one labelled operation.
- The refusal of a body that writes objects in two segments. It was run once by hand, and no script runs it.
