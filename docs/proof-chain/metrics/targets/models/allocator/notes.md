# What the allocator model does not state directly

## Not stated

- **`ClientsWillReturn`, `ClientsWillObtain`, `InfOftenSatisfied`.** The USE grammar has no temporal operator, so the model holds none of the three. The grammar accepts any annotation, such as `@temporal(...)`, and ignores it without a message. The model has no such annotation, because it would look checked.

## Stated indirectly

- **Fairness.** USE gives fairness to a `process` operation, and a class has at most one. The three assumptions need seven fair processes:
  - `Returning`, one object for each client, for the return of everything.
  - `Granting`, one object for each client, for `allocate` to that client.
  - `Allocator::run`, for `schedule`.

  `Returning` and `Granting` are not entities of the requirements. Their objects never change, so they add no states.
- **The unfair calls of a client.** `Client::run` holds `request` and every return that the fair process does not hold. The split gives each permitted call exactly one process, so a count of steps matches the count of the requirements.
- **The free order of `Schedule`.** `schedule` takes the order as a parameter, and its precondition requires a permutation of the newcomers. The process draws the order from `functions`, because OCL has no permutation operation. `functions` also gives maps that are not permutations. The `await` disables them.
- **`ResourceMutex`.** The multiplicity `holder[0..1]` states it. The invariant repeats it, so that the property has its own verdict.
- **`TypeInvariant`.** The types of the association ends make it true in every state that USE can hold.
- **The sizes.** Only `start.cmd` fixes three clients and two resources.
