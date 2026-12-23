# Random invariants over states

Random invariants are judged by USE's `check` and by the TLA+ the plugin generates.

```sh
python3 judge.py <USE home> <tla2tools.jar> <work dir> <first seed> <count>   # about 110 seeds in 60 s
python3 judge.py <USE home> <tla2tools.jar> <work dir> --reduce <seed>
#   --profile base   only what the base plugin lowers: no enum, navigation, isDefined, including, subsets, delete
#   --plant silent|alarm|loud|states   a hand edit of the spec (or of the expected state count), to prove the class
```

One USE JVM runs `check` and `tla <dir>` for all models. One TLC run per model then evaluates every invariant of the
spec in every state through a probe module. The first difference of each class is confirmed with `tla -check`.

## Scope and sizes

- Seed: classes C (2 or 3 objects, pool 3) and D (1 or 2, pool 2), 150 invariants (40 with double links), init and 1 or 2
  settings steps (assign, insert, delete).
- Attributes: Integer, Boolean, String, two enumerations that share `red`, object types, each possibly undefined.
- Associations: C-D, reflexive C-C, a `subsets` of C-D (one or both ends), ends 0..1, 1, *. A quarter of the seeds may
  put two links at a single end; most others relax an empty `[1]` end so that `subsets` can break alone.
- Invariants: `self` or 1 to 3 named variables, depth 1 to 4: navigation both ways, isDefined, isUndefined, =, <>
  (also null and unrelated kinds), includes, excludes, including, includesAll, size, isEmpty, notEmpty, forAll, exists,
  select, let, if, and, or, implies, not, +, <, sets of literals.
- Structure: the spec's invariants other than the model's own must all hold exactly when `check` reports no
  multiplicity or `subsets` violation.
- An explicit `Assert` where USE does not say OK is agreement ("error in both"). Any other TLC stop is LOUD.
- Fewer or more states than USE is STATES; a USE state that TLC never checks is also SILENT.

## Left out

Processes, calls and contracts (`verify-tla-plugin-process/random`), query operations, `any`, `collect`, `closure`, ordered ends,
association classes, inheritance, `xor`, iterators with two variables, several initial states, temporal properties.
