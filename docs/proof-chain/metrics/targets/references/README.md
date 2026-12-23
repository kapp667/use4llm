# Target models

Six systems with a known state graph. They measure how much of a complete model the TLA+ plugin covers. The author of a USE model reads only the `requirements.md` of the system, in `../models/`. The author does not read the reference, the faulty version, or `expected.tsv`.

## The systems

| System | What it is | Source | Distinct states | Faulty version | What breaks |
| --- | --- | --- | --- | --- | --- |
| `disruptor` | A producer and three consumers, each with a program of two steps, share a ring buffer of four slots | `specifications/Disruptor/Disruptor_SPMC.tla` | 8496 | A consumer advances its cursor when it begins a read | `NoDataRaces` |
| `allocator` | Clients request, receive, and return resources through a waiting list | `specifications/allocator/SchedulingAllocator.tla` | 1690 | A grant ignores the clients that are earlier on the list | `AllocatorInvariant`, `ClientsWillObtain`, `InfOftenSatisfied` |
| `twophase` | A transaction manager and three resource managers commit or abort | `specifications/transaction_commit/TwoPhase.tla` | 288 | The transaction manager never gives up | `NoDeadlock` |
| `elevator` | Two elevators serve two persons on two floors | `specifications/MultiCarElevator/Elevator.tla` | 4122 | The doors close before a person has left | `NoDeadlock`, `SafetyInvariant`, `TemporalInvariant` |
| `order` | Customers fill, place, pay, and cancel orders | Written for this set | 3281 | The cancellation of a paid order does not give the stock back | `StockAccounted` |
| `approval` | Requests climb a hierarchy of managers, with deputies and a budget | Written for this set | 10161 | The requester may decide on the request | `NoSelfDecision` |

The four public systems come from `https://github.com/tlaplus/Examples`, commit `59fd4c8af32d7e4d6787a5547a8955a0e0aa893e`, MIT license. Each one runs with its published configuration. The measured distinct and generated states equal the numbers in the `manifest.json` of the example.

## Coverage

| Feature | disruptor | allocator | twophase | elevator | order | approval |
| --- | --- | --- | --- | --- | --- | --- |
| Several classes with associations | yes | yes | yes | yes | yes | yes |
| Objects that exist from the start | yes | yes | yes | yes | yes | yes |
| Objects created while the system runs | | | | | orders, lines | requests, decisions |
| Objects destroyed while the system runs | | | | | lines | |
| Parameter that is an object | yes | yes | yes | yes | yes | yes |
| Parameter that is a set of objects | | yes | | | | |
| Parameter that is an enumeration value | | | | direction | | category |
| Parameter that is an integer | | | | floor | quantity | amount |
| Parameter that is a Boolean | | | | | | answer |
| Precondition on the state | yes | yes | yes | yes | yes | yes |
| Property that compares the state before and after a step | | | commit rule | | stock, lines | decision list |
| Invariant that navigates associations and quantifies over collections | yes | yes | yes | yes | yes | yes |
| Invariant with a sum over objects | | | | | yes | yes |
| Invariant over an indirect relation | | | | | | managers of managers |
| Ordered collection in the state | values read | waiting list | | | | decision list |
| One step that changes several objects | yes | yes | | yes | yes | yes |
| Effect with several possible results | | order of the list | | | | |
| Several initial states | | | | 64 | | |
| Concurrent actors that wait for a condition | yes | yes | yes | yes | | |
| Actor with its own program of several steps, in a loop | yes | | | | | |
| Deadlock in the faulty version only | | | yes | yes | | |
| Liveness that needs weak fairness | yes | yes | | yes | yes | yes |
| Strong fairness in the assumptions | | | | yes | | |
| Safety property that the faulty version violates | yes | yes | | yes | yes | yes |

## What the set leaves out

- Only `disruptor` has actors with a program of their own. Each program is a loop of two steps. No program has a local variable, a branch, an inner loop, or more than two steps.
- A lock, a semaphore, and an operation that calls another operation and waits inside its body are not covered.
- Only `approval` has a Boolean parameter, only `order` destroys objects, and only `elevator` has several initial states and strong fairness.
- Inheritance, association classes, associations of more than two classes, real numbers, free text, and time do not occur.
- The sizes are small and fixed. The set does not measure how the plugin scales.

## Points to know before you compare

- The published configuration of `disruptor` bounds the run with a TLC state constraint, and TLC's liveness verdict under such a constraint is weak. `reference/Bounded.tla` writes the bound as a condition of the step `Publish`, which is `EndWrite` in the published module. The distinct states stay 8496. TLC generates 27706 states instead of the published 28049, because no step leaves the bound.
- `disruptor` ends in a blocked state, so `NoDeadlock` is violated in both versions. The published configuration turns the deadlock check off.
- In the correct `disruptor`, the reader sets, the writer sets, the slot values, and the lists of read values follow from the cursors and the next steps. A model that leaves them out can reach the same state count, but it cannot state `NoDataRaces` or `Liveliness` as `requirements.md` does.
- In `elevator`, the choice between two equally near elevators is fixed in the published model, not free. TLC takes the first elevator, and `requirements.md` states that rule.
- `TwoPhaseChecks.tla` names two properties that the published module defines but that its configuration does not check.
- Action counts come from a run without temporal properties. In a liveness run, TLC adds the evaluations of the fairness conditions to them.

## Files

- `../models/<system>/requirements.md` is the text for the author of the USE model.
- `reference/` holds `SOURCE` for a public system. `SOURCE` lists the origin, the license, and the sha256 of each file. `disruptor/reference/` also holds `Bounded.tla` and its configuration. For a written system it holds the module and its configuration.
- `faulty/faulty.patch` is the one change that makes the faulty version.
- `expected.tsv` holds TLC's results. `reference` rows are the correct version, `faulty` rows are the faulty version, and `unfair` rows are the correct version without its fairness assumptions. An `action` value counts generated steps, as `requirements.md` defines them.

## Run the checks

Check out `https://github.com/tlaplus/Examples` at the commit above. Set `TLA_EXAMPLES` to that folder and `TLA_TOOLS` to `tla2tools.jar`. The script refuses a file whose sha256 differs from `SOURCE`.

- `./run-reference.sh` reruns TLC on every version and compares the results with `expected.tsv`. It exits with 0 when all agree. It takes about 90 seconds on 4 cores.
- `python3 -I check_requirements.py` explores a hand-written transcription of each `../models/<system>/requirements.md` and compares the states, the action counts, and the presence of blocked states with `expected.tsv`. It shows that the text is complete enough to give the counts. It does not check the invariants or the properties over time.
