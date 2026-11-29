# Phase F, unit F1: Split keeps the meaning of one call

Before this unit, three hand-picked probes were the only evidence that `Split` is correct: `birth`, `incBy` and `bump`. This unit checks its promise over generated bodies. Labels follow `TLA-HYPOTHESIS.md`: measured, read, inferred.

## The promise

Take one call with no other call running. Run the segment model's entry operation, then each segment operation in the order that `pc` dictates, until `pc = 'done'`. The run ends in the same attribute values as one call of the original labelled operation in the fork's USE. The same postconditions fail.

## How to rerun it

`analysis/phase-f/split-check.sh <out dir> [seeds]` takes the same variables as `analysis/phase-d/run-d2.sh` and runs 30 seeds by default. It builds a USE home with the fork's jars and this checkout's translator. It builds a second home whose `Split` is broken on purpose. Then it runs `split_check.py` on both homes. For each seed, `split_check.py` does the following:

1. It generates a model and runs `tlaops` with `calls C::o 1`.
2. On the original model, it creates the object, sets its attributes, calls `o(k)` once, and prints the attributes.
3. On the segment model, it creates the same object and a call record. It calls the entry operation, then up to 150 times calls the segment operation whose label is the value of `pc`. It prints `pc` and the attributes.
4. It compares the values and the names of the failing postconditions, and prints one TSV row: seed, labels, segments, result and detail.

USE undoes an operation whose postcondition fails. In the segment model, that undoes only the last segment. The attributes are therefore compared on copies of both models without their postconditions. The failing postconditions are compared on the models as generated.

The script exits 0 when every seed agrees or `Split` refuses it for a reason that `phase-d.md` lists, and the control gives at least one `differ`. The control `Split` drops the last plain statement of every statement sequence.

## The generator

One class `C` has the Integer `x` and one or two of the Integer `y` and the Booleans `f` and `g`. The operation `o(k : Integer)` declares Integer locals, sets `t1` and `t2` first, then mixes the following:

- assignments to attributes and locals, from `self` attributes, locals, `k` and literals;
- `if` with and without `else`, with and without labels in a branch;
- `while` loops bounded by a counter local, one or two iterations, nested up to two deep;
- labels at random on about 30% of the statements.

The generator follows the rules of `Split`. A `while` whose body holds a label carries a label. A statement after an `if` with labels in its branches carries a label. Postconditions compare an attribute with `self.v@pre + k` or `self.v@pre + n`, or a Boolean with its `@pre` value. Every value is defined, so no condition reads `Undefined`.

## Numbers

Measured with `split-check.sh <out> 30`, in about 3 minutes:

| Run | agree | differ | refused |
|---|---|---|---|
| `Split` of this checkout | 30 | 0 | 0 |
| Control, a broken `Split` | 7 | 23 | 0 |

The 30 seeds carry 145 labels and give 2 to 12 segments each. 19 seeds have a labelled `while`, 7 an unlabelled `while`, and 12 a nested `while`. 16 seeds have a label in a `then` or `else` branch, and 10 have a label on the first statement of a loop body. 18 seeds read two or more `@pre` values, and 14 seeds have a failing postcondition. Each failing postcondition fails in both models. The control's `differ` rows show a `pc` that never reaches `done`, a wrong attribute value, or a postcondition that fails in one model only.

## A bug in Split, not fixed here

`Split` runs out of heap when two postconditions read the same `e@pre` text. `phase-d.md` says that `Split` gives each distinct text one field, so the notes treat this case as handled. `split_check.py <USE home> <out> 8 repeat-pre` lets two postconditions read the same `@pre`. Seeds 2, 6 and 8 then end with `java.lang.OutOfMemoryError` in `Split.rewrite`, and no segment model is written (measured). `incby.use` of phase D with a second postcondition `post again: self.n >= self.n@pre` fails the same way (measured). By default, the generator lets each `self.v@pre` appear in one postcondition at most.

## What the generator does not cover

- More than one call, `reuse` and interleavings. TLC covers these in phase D.
- Links, other classes, collections, `for`, `new`, `destroy`, nested blocks with declarations, and operation calls in the body.
- Preconditions, a result value, a parameter other than `k`, and Boolean locals.
- The refusals that `phase-d.md` lists. No seed produces one.
- `@pre` on an expression other than `self.v`.
