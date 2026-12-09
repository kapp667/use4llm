# Triage: `goto L` in SOIL operation bodies (U3b)

- Decision: add `goto L` to SOIL. Control moves to the statement labelled `L` anywhere in the same operation body (top level, an `if` branch, a `while` body), as PlusCal's `goto` does. It is refused at compile time outside an operation body, for an unknown label (a label of another operation included), and for a label inside a `for` or a nested block with declarations.
- Class: D4, a change to USE's language.
- Ambitions at stake: USE stays right or explicitly wrong. Oracles: the PlusCal judge of roadmap U3 ("A goto loop runs"), the translator's `Split` stage, which already turns every label it accepts into a segment, so `goto L` becomes `pc := "L"` there; USE's ShellIT corpus and use-core unit tests.
- Forms considered and rejected:
  - Jumps only to a label in an enclosing statement list (like labelled break/continue). Simpler, but it refuses PlusCal programs that `Split` already handles (a goto into an `if` branch or a `while` body). Rejected: USE would refuse valid PlusCal for no semantic reason.
  - A keyword `goto` in the lexer. Rejected: it breaks models with an attribute, operation or variable named `goto`. The rule fires only on IDENT("goto") IDENT, as `label` and `assert` do.
  - Goto in shell statements and `.soil` files. Rejected: no operation body, no PlusCal counterpart, and `!begin label L: ...; goto L end` would hang the shell.
  - Jumps into a `for` body or a nested `declare` block. Rejected: the loop variable and the declarations would have no defined value, and `Split` refuses labels there anyway.
- Proof: `bash evidence/claims/run.sh try goto.use goto.cmd` (claims 1-6), the error models (claims 7-10), `cmp out-base-labelled.txt out-try-labelled.txt` (claim 12), and ShellIT plus `mvn -pl use-core test` on the tried build (see spec section 6).
- Safety fact (blast radius): a body without `goto` runs exactly as before, because `runBody` calls `body.execute` once and returns unless a `Jump` is thrown, and only `MGotoStatement` throws one. Proved at step 4 by the whole ShellIT corpus and the unit tests on the tried build, and by the byte-identical labelled transcript.
- Reversal criterion: revert if the PlusCal judge of U3 disagrees with USE on a goto loop's states, or if a model in the corpus changes behaviour. Widen the scope (for bodies) only if a TLA+ use case needs it and `Split` handles it first.
