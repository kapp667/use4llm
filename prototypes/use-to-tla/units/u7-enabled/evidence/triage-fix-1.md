# Triage: review finding 1 of U7 (a failing step and ENABLED)

- Decision (D4, a change to USE's language): `p.oclIsEnabled()` counts a step that fails and is undone as disabled (FALSE), not as an explicit error. This amends the U7 spec section 2 rule "a failure other than disabled is an error".
- Why: USE refuses a failed `step p` and undoes it, so it is no transition; the translator already writes a failed step as `Fail`, which TLA+ reads as no transition. The finding shows the two sides disagree today (USE N/A, TLC passes), a silent wrong verdict. Making USE match its own step semantics is the smallest change; a translator that tells a failure from a false await would need a new value kind.
- Rejected: (a) keep the error in USE and make the translator emit Undef when some choice fails, which needs a second failure value in every step operator; (b) refuse `oclIsEnabled()` on any process with a statement that can fail, which refuses almost every model.
- Ambitions: never wrong in silence; the transformed USE is the reference, judged by a hand-written probe. Oracle that moves: the U7 ShellIT expectation for a failing step (t24x) and spec-u7 section 2.
- Skill: pstack blast-radius. Proof: the fork's ShellIT and use-core suite, plus run-u7.sh extended with the reviewer's failing variant, where USE and TLC then agree.
- Reversal criterion: a model where a step fails in USE but TLC's generated step is a real transition, or a USE user relying on the error.
- Finding 2 has the same cause and closes with the same change.
