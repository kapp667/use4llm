# Random processes that call operations

    python3 judge.py <USE home> <tla2tools.jar> <work dir> <first seed> <count> [--profile full|base|body] [-v]
    python3 judge.py <USE home> <tla2tools.jar> <work dir> --reduce <seed> [--profile ...]

Truth: breadth-first search in one USE shell over `step` with every process and choice, `check` in every state.
Verdict: one `tla -check` per model. A pass needs USE's state count and no USE rejection (else SILENT). A
violation must be one that USE reaches, an evaluation error of the kind of one of USE's (else ALARM or LOUD).
TLC has one worker: an invariant that fails above every refused step and deadlock must be the reported one.
Removed invariants are left out of the comparison; any other removal counts as refused.

## Scope (`full`, the default)
- 1 or 2 processes; `while true` with `either`, labelled steps, counted `while`; `await`, `if`, `with`.
  Calls with parameters, nested calls, object creation, contracts with `@pre`, named invariant variables.
- Body faults: an assignment through an undefined object, a link that exists, an undefined link end.
- `await` that is undefined, or false because `=` reads an undefined value: top of a step, after a statement,
  `either`, `with`, `if`, procedure step (65% of models).
- Invariants with `oclIsEnabled()` over such steps, alone and under `not`, `and`, `or`, `implies` (60%).
- Procedures, most with one or two preconditions that can be false or undefined.
- Profile `body`: no contracts or enumerations; has body faults and the three items above. `base`: none of
  them, and the same models as before.

## Left out
`delete`, `for`, temporal properties, recursion, postconditions of procedures, `oclIsEnabled()` over a query
with a false precondition (known exit 14), locals read before assignment (USE stops with an internal error).
`await` after a statement or inside `if` is generated, but the plugin refuses it (AWAIT_NOT_FIRST).

## Check of the judge
`python3 proof.py` feeds the comparison rules with pairs of messages of USE and of the plugin: refused statements,
undefined `await`, the depth rule and removed invariants. It exits 0 when each pair gets the expected class.
