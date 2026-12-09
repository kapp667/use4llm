# Candidate 2: marker calls and a source-to-source split tool

Labels: measured, read, inferred. Cost classes: none, annotation, metamodel, grammar, evaluator.

## Summary of the design

The author writes the atomic operation once and marks each split point with a call to a marker operation, `self.mark('write')`. The marker is an ordinary USE operation with an empty body, annotated `@label()`. A tool, `tlasplit`, reads the model and its settings and writes the segment form of phase B and a rewritten settings file. USE's grammar, metamodel and evaluator do not change. The same source runs unchanged as the atomic model in USE (measured, see 1.4), so the atomic model, the split model and the refinement check come from one text.

State ownership (architect test). Shape X: the translator splits internally, so `pc` and locals exist only in TLA+ and USE cannot replay an interleaving. Shape Y: a stage before the translator writes the segment model, which owns `pc` and locals as plain attributes. USE, the translator and the replay read one model. Y is chosen: one owner per piece of state, and the settings author writes one `calls` line and knows nothing of segments.

## 1. The notation

### 1.1 Rules

- `@split()` on an operation says "compile this operation to segments". An unannotated operation is never split, so a forgotten marker cannot change an unrelated operation.
- `@label()` on an operation declares it a marker. The marker takes `(l : String)`. A split point is a top-level statement `self.mark('name')` of the body, or one nested in `if` or `while` bodies. The label names are the pc values.
- `await_(l : String, c : Boolean)` is the marker with a guard: the next segment is enabled only when `c` holds. It is the same notation for an await (`gaps.md` notion 3 and 4).
- The text before the first marker belongs to the entry segment. If the first statement is a marker, the entry only stores the call.

### 1.2 The birth example

```
class Registry
operations
  @label() mark(l : String) begin end

  @split()
  birth(n : String)
  begin
    declare free : Boolean;
    declare p : Person;
    free := Person.allInstances->forAll(q | q.name.isUndefined() or q.name <> n);
    self.mark('write');
    if free then p := new Person; p.name := n end
  end
end
```

### 1.3 Two locals, a loop and a conditional across a split

```
class Counter
attributes n : Integer
operations
  @label() mark(l : String) begin end

  @split()
  bump(k : Integer)
  begin
    declare i : Integer;
    declare t : Integer;
    i := 0;
    while i < k do
      t := self.n;
      self.mark('write');
      if t < 5 then self.n := t + 1 end;
      i := i + 1
    end
  end
end
```

### 1.4 What was measured

A probe class in USE 7.5.0 had an `@label()` marker with an empty body and an `@split(labels="a,b")` operation that calls it between a read and a write of `n`. The model parses, and `c.inc()` leaves `n = 1` (measured). Markers are no-ops, so USE checks the atomic model as it stands. Annotations need parentheses, so `@label()` is the empty form (read, `USEBase.gpart:474`; measured). `MOperation` has `getAnnotation(name)` and `getStatement()`, and `MSequenceStatement.getStatements()` lists the body (read). A marker is a `MObjectOperationCallStatement` whose `getOperation()` carries the `label` annotation (read).

### 1.5 Shapes compared

| Shape | Text | Cost | Verdict |
|---|---|---|---|
| S1. Annotation with positions, `@split(after="2,4")` | Statement indexes | none | Rejected. An edit that adds a statement moves the split silently, and a position has no name to match in the code |
| S2. A SOIL `label write` statement | The clearest text | grammar: `SoilBase.gpart`, an AST class, a no-op `MLabelStatement`, and `label` becomes reserved (inferred, 4 to 5 files) | Rejected for now. It gains only readability. It is the upgrade if per-class marker declarations hurt |
| S3. Marker call with `@label()` | `self.mark('write')` | none | Chosen. Named, in place, parses today, runs as a no-op, and the atomic and split models share one source |

The price of S3: each class with a split operation declares the marker once. A shared abstract superclass removes that (inferred).

## 2. Data shapes

```
Input    = (MModel model, Settings atomic)           // atomic settings as today, plus one new line: calls C::op K
Settings += "calls C::op K"                          // K record objects for operation op of class C

SplitOp  = { MClass owner; MOperation op;
             List<Param> params;                      // from MOperation.paramList()
             List<Local> locals;                      // from the SOIL `declare` statements, name and type
             List<Label> labels;                      // marker calls in body order, plus await guards
             Cfg cfg }                                // see rule R5
Segment  = { String name; Cfg.Node entry; Set<String> reads; Set<String> writes }

Output   = { String useText;        // the whole model: original classes with split ops replaced,
                                    //   one call class per split op, markers removed
             String settingsText;   // settings for the segment form
             String mapTsv;         // op, label, segment operation, code anchor (section 6)
             Refinement refinement; // Optional, rule R9 }

tlasplit : (MModel, Settings) -> Output | Diagnostics
```

The tool reads the metamodel for analysis and the AST token spans to rewrite text, so the author's expressions are kept as written (inferred; the fallback is printing OCL from `Expression`, which may not always reparse).

## 3. The rewrite rules

For `C::op` with `@split()`, the tool writes the following. The phase B hand model (`birth-segments.use`) is the instance.

- **R1. Call class.** `class Call_C_op` with `pc : String`, `target : C`, one attribute `p_<name>` per parameter, and one `l_<name>` per local that is used in more than one segment (a local used in one segment stays a SOIL local, which keeps the state small; inferred). `target` is an object-valued attribute, as in `birth-target.use` (measured: translates and replays).
- **R2. pc values.** Each label name, plus `'done'`. `pc` is undefined before entry. A segment ends with `self.pc := '<next label>'` or `self.pc := 'done'`.
- **R3. Entry.** Operation `op(target : C, params...)` on the call class. Guard `pre fresh: self.pc.isUndefined()`, plus the original `pre` clauses with `self` replaced by `target`. It stores `target` and the parameters, runs the entry segment, and sets `pc`. This is phase B's `birthCheck`.
- **R4. Segments.** One operation `op_<label>()`, guard `pre at_<label>: self.pc = '<label>'`. If `await_` named a condition, the guard is `and <cond rewritten>`.
- **R5. Control flow.** The body is compiled in continuation style. `compile(stmt, k)` emits the statement followed by the continuation `k`. At a marker it emits `self.pc := '<label>'` and stops. The segment of label L is `compile(rest after L, k)`. An `if` copies the continuation into both branches. A `while` that contains a marker becomes `if cond then <body> else <k>`, and its back edge is the loop test followed by the body prefix up to the next marker, inlined in the segment, then `self.pc := '<label>'`. For `bump` the segment `bump_write` is:
  ```
  if self.l_t < 5 then self.target.n := self.l_t + 1 end;
  self.l_i := self.l_i + 1;
  if self.l_i < self.p_k then self.l_t := self.target.n; self.pc := 'write'
  else self.pc := 'done' end
  ```
  Each cycle of the loop must cross a marker, otherwise the tool refuses it: a loop without a marker is a `while`, which the translator refuses today (read, `Ops.java:866-873`).
- **R6. Names.** `self` becomes `self.target`, a parameter `n` becomes `self.p_n`, a record local `x` becomes `self.l_x`. Renaming follows AST scopes, not text search.
- **R7. Postconditions.** Each `@pre` expression in a `post` is evaluated at entry into a field `pre_<k>` of the call class. The `post` is attached to every segment that can write `'done'`, with `@pre` replaced by `self.pre_<k>`. The translator checks a post against the state before the last segment only (read, `Ops.java:733-760`), so a post that reads only the record and the current state is exact (inferred).
- **R8. Settings.** From the atomic settings, the tool emits:
  ```
  objects Call_C_op K                       # from `calls C::op K`
  param Call_C_op::op n 'Ada' 'Bob'          # from `param C::op n ...`
  domain C objects                           # target of the entry step
  step new Call_C_op call op                 # was `step call C::op`
  step call Call_C_op::op_write              # one per label
  invariants after C::op                     # becomes: after every terminal segment
  ```
  Every other line is copied. The entry step is the grouped step of phase B, so the call is atomic with its entry segment (measured, phase B).
- **R9. Refinement.** See section 4.5.

An unsplit operation is copied unchanged (inferred).

## 4. Positions on the open items

1. **False precondition.** Take rule B of `synthesis.md`. The structural guards (`fresh`, `at_<label>`, an await condition) are always disabled steps. The author's own `pre` clauses stay safety contracts unless listed in `@guard(names="nameFree")`. The pc guards are never false in a USE script that follows TLC's trace (measured, phase B step 4). Cost: annotation. Making a false non-guard `pre` a violation changes `Ops.java:633` and `:659` (read). The phase D probe does not need it and uses rule A, as phase B did.
2. **Postconditions and `@pre`.** R7. Entry capture is exact for attribute and navigation expressions. A `allInstances@pre` would copy a set into the record, so the tool warns about it (inferred).
3. **Nested calls.** The first tool refuses a split operation that calls another operation, as `Ops.java:870` and `:885` do (read). Extension (inferred): a segment creates the callee's call record, and a later segment waits with `await_('r', self.child.pc = 'done')`. An unsplit callee is inlined as a macro.
4. **Records that end.** A record stays in `'done'`. The translator refuses `destroy` (read, `Ops.java:894`), and the pool `K` caps the calls in a behavior. The report says so: behaviors with more than K calls are not explored. A recycling `destroy self` waits for translator support (inferred).
5. **Invariants at intermediate states.** The default `invariants every-state` checks the invariant between segments, which finds the defect (measured, phase B). `invariants after C::op` maps to the terminal segments only. Call records are objects of new classes, so no invariant on the original classes changes (inferred).
6. **Refinement mapping between the segment form and the atomic operation.**
   - The tool computes `writes(segment)` outside call classes. If exactly one segment (the commit segment) writes outside the records, it emits the mapping: hide the call records, map the atomic step `op(target, args)` to the commit segment with the arguments read from the record, and map all other segments to stutter. For birth, `check` writes only the record and `write` creates the person, so the commit segment is `write`. TLC then checks `Split => Atomic!Spec` (the mapping is TLA+ `INSTANCE ... WITH`, `sources.md` 1.5). The object identity map is the identity, because the split form keeps the original classes (inferred).
   - The check should fail on birth, since the atomic form evaluates `nameFree` at the commit and the split form at `check`. That failure is the same defect seen from the refinement side. A split with `free` computed in `write` refines the atomic form (inferred; phase D measures it).
   - If no single commit segment exists, the tool says so and emits nothing. The author then relies on invariants.
   - Until `Ops.java` emits `INSTANCE` (later work, inferred), the mapping is data in `mapTsv`.

## 5. Where the tool lives and what it touches

It is a stage before the translator, in the same plugin, run as `tlasplit model.use atomic.settings outdir`. It reads the loaded `MModel`, so it needs no SOIL or OCL parser of its own. The translator is unchanged for the probe (inferred).

| File | Change | Cost class |
|---|---|---|
| USE grammar, metamodel, evaluator (`USEBase.gpart`, `MOperation`, `MSystem`) | none. Annotations and the empty-body marker already work (measured, read) | none |
| USE model files (author side) | `@split()`, `@label()`, `mark`, optionally `@guard(...)` | annotation |
| translator `Split.java`, `SplitCommand.java` (new), `TlaPlugin.java` (register the command) | the tool | none (plugin code) |
| translator `Settings.java` | accept `calls` and ignore it in `tlaops` | none |
| translator `Ops.java` | rule B guards and `INSTANCE`, after phase D | none |

## 6. Keeping the split points accurate, and what happens when they drift

The split points claim that another caller can run at that point. They live in three places that must agree: the `mark` calls in the model, the comments `// tla:op C::birth`, `// tla:label write` and `// tla:end` in the code (a region made atomic by a lock gets no label), and `mapTsv`, which the bridge reads when it regenerates code.

`tlasplit --check-code <dir>` compares the label sequence of each operation in the model with the comments in the code. It also stores a digest of the code between `tla:op` and `tla:end` in `@split(digest="...")`, written when the labels were last confirmed. Three kinds of drift:

1. **The label sequence differs** (added, removed, reordered). The check fails.
2. **The code body changed and the digest differs.** The check fails with "reconfirm the labels of `C::op`". The LLM re-reads the code, moves the marker or states that it is unchanged, and updates the digest. The reviewer sees the digest change in the diff.
3. **A lock in the code makes atomic a region that the model splits.** The tool cannot see it, and TLC reports a defect that the code lacks. Replaying the counterexample against the code, stopping at each `tla:label`, shows the interleaving cannot occur, and the author removes the marker. The opposite drift, a split in the code that the model lacks, is silent. Only a review of concurrent regions, or a replay that cannot follow a trace, finds it (inferred). This is the accuracy limit of any hand-placed label.

## 7. The probe for phase D

Inputs: `birth` as in 1.2, the `Counter` of 1.3, and an atomic settings file with `calls Registry::birth 2`, `calls Counter::bump 2`, `objects Person 2`, `objects Registry 1`, `objects Counter 1`, `domain String 'Ada' 'Bob'`, `param Counter::bump k 1`, and the invariant `lostUpdate` on Counter: when both calls are `done`, `n = 2`.

Pass criteria:

1. USE 7.5 loads the marked model, and the atomic form runs (scenarios as in 1.4).
2. `tlasplit` output loads in USE 7.5 and `tlaops` reports 0 refusals.
3. For birth, TLC finds the `nameIsUnique` violation with a 5-state trace, and `project.py` gives the same 35 abstract states as the phase B hand model. State counts may differ and are not a criterion, because the locals differ (`target`, `p_n`).
4. For `bump` with `k = 1`, TLC finds `lostUpdate` with two reads before the first write.
5. The replay of both traces in USE agrees on every state and every verdict, as in phase B step 4.
6. With the marker removed from `birth`, TLC finds no error. With the marker moved before the `free` assignment, TLC finds none, so the tool follows marker position.
7. A loop path with no marker is refused with a message naming the operation. An unsplit operation is copied byte for byte. Two runs give identical output.
8. For birth, the commit segment is `write` and the refinement check fails with the violation's trace. After the fix, it holds.

If criteria 1 to 5 hold, the phase C claim is established. Criteria 6 to 8 test the rules.

## 8. Rationale: alternatives rejected

- **A small-step interpreter with a `label` statement** needs about 10 files and has undefined rollback (`synthesis.md`). The segment form removes the need (measured, phase B).
- Segments built inside `Ops.java` (shape X), statement positions (S1), a SOIL `label` (S2), a standalone parser, hand-written PlusCal and hand-written `pc` are rejected above or in `synthesis.md`.

Not tested: the tool itself (nothing was built), text rewriting, `await_` and the digest check.
