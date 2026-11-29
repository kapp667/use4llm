# Phase D, unit D2: the Split stage on straight-line bodies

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
