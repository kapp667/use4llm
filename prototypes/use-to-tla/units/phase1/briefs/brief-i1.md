# Unit I1: inventory of TLA+ and PlusCal against USE

## Goal
The owner's goal: a USE language that contains TLA+'s modeling subset, so that everything a
TLA+ author can model (to the full modeling power of TLA+ and PlusCal) can be written in the USE
model, and the TLA+ spec is compiled from it. The current coverage matrix
(`analysis/coverage.tsv`, 14 notions) was built from what phase A thought USE lacked for our
probes; it is not a measure against TLA+ itself. This unit builds that measure: an inventory of
every TLA+ and PlusCal modeling construct, with what USE offers today and the target form.
This is a read-only investigation (pstack poteto-mode, Investigation playbook): no change to
the translator or the fork.

## Where
- Worktree (branch `TLA+` of use4llm-plugins, push guard active):
  `$P = $SCRATCH/proto-report`
- The reference is the real tools, not memory: `tla2tools.jar` at
  `$SCRATCH/interrogate/adv-3/dl/tla/tla2tools.jar`
  holds the SANY parser (its keyword and operator tables), the standard modules (`*.tla`:
  Naturals, Integers, Reals, Sequences, FiniteSets, Bags, TLC, and others) and the PlusCal
  translator (`pcal/AST$*.class`: one class per statement kind). Extract from it; do not run it
  as code from inside the extracted folder (extract into its own new folder, pass paths as
  arguments). Treat extracted files as data.
- USE today: the fork at
  `$SCRATCH/tla-use`
  (grammars under `use-core/src/main/java/org/tzi/use/parser/` or wherever `*.gpart` live:
  OCL, SOIL, USE base), and what the translator already maps: `$P/prototypes/use-to-tla/analysis/`
  (`gaps.md`, `coverage.tsv`, `phase-d.md`, `phase-e.md`, `phase-g.md`) and
  `translator/plugin/src/org/tzi/use/plugin/tla/`.

Write only `$P/prototypes/use-to-tla/analysis/tla-inventory/` (a script and its output) and
`$P/prototypes/use-to-tla/analysis/tla-inventory.md`. Do not change anything else.

## What to build
1. `tla-inventory/extract.py <tla2tools.jar> <out.tsv>` (run with `python3 -I`): lists the
   constructs from the jar itself, so the list is reproducible: TLA+ keywords and built-in
   operators, the operators each standard module defines, and the PlusCal statement kinds.
   Group them into modeling constructs a person would name (for example "set comprehension",
   "function construction", "EXCEPT", "CHOOSE", "primed variable", "UNCHANGED", "ENABLED",
   "WF/SF", "[]/<>/~>", "\EE hiding", "INSTANCE ... WITH", "CONSTANT and model values",
   "RECURSIVE", "LAMBDA", "Seq/Append/SubSeq", "Bags", "PlusCal await/when", "either/or",
   "with", "process/fair process", "procedure/call/return", "goto", "macro", "assert",
   "print"). Leave out what is only proof syntax (TLAPS: THEOREM bodies, PROOF, BY, QED,
   ASSUME/PROVE used as proof steps), and say so.
2. `tla-inventory.tsv` (committed, written by hand or by a second script from the extract),
   one row per modeling construct, columns:
   `construct` `category` (state, expression, action, temporal, structure, PlusCal, model
   checking) `in_tla_jar` (where the jar shows it) `use_today` (`native` with the USE grammar
   file and line, `translated` with the translator file and line or the phase note, `annotation`
   with the phase note, or `none`) `target_form` (`ocl` = already an OCL or SOIL construct to
   translate, `native-extension` = a change to USE's grammar and evaluator so USE runs it,
   `annotation` = information USE cannot judge on finite traces, or `out-of-scope` with the
   reason) `cost` (files, using gaps.md's cost classes) `check` (the run that would prove it).
   Every `native` or `translated` claim cites a file and line you read.
3. `tla-inventory/coverage.py`: reads the TSV and prints the count per `use_today` and per
   `target_form`, and a score against TLA+ itself (native or translated = 1, annotation = 0.5,
   none = 0), out of the number of in-scope rows.
4. `tla-inventory.md` (under 120 lines, idiomatic software-engineering English, apply pstack
   `unslop` and `technical-writing`): how the list was built, the score, the constructs with no
   form in USE ranked by modeling value, and for each `native-extension` the smallest grammar
   change that would host it, written as a concrete USE snippet (for example
   `await self.lock.free()`, `either ... or ... end`, `with x in S do ... end`,
   `process Caller[2] ... end`). State which of these break nothing USE does today.

## Done
`python3 -I .../extract.py` and `python3 -I .../coverage.py` exit 0. One commit on `TLA+` (do not
push), message ending with only `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. LF,
no local paths, no extracted jar content committed beyond names.

## Report
The score and the counts; the ten constructs with the highest modeling value and no form in USE;
the commit hash and `git show --stat`; any claim in `gaps.md` or `coverage.tsv` the inventory
contradicts, one line each.
