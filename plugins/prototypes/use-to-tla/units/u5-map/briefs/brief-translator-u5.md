# Translator unit U5: a `Map` attribute as a TLA+ function

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u5/.claude/skills/use-mode/briefs/brief-tla-translator.md`
(the shared rules of the translator units). `$SCRATCH` is
`$SCRATCH`.
The closest precedents are `prototypes/use-to-tla/units/u7-enabled/` and `units/u4b-choose/`,
with `analysis/phase-s/run-u7.sh` and `run-u4b.sh`. Read the `tla-reference` playbook
`.claude/skills/tla-reference/playbooks/tla.md` on functions, `:>` and `@@`.

## What is new
USE now has `Map(K, V)`, the literal `Map{k |-> v, ...}`, `->get(k)`, `->keys()` and
`->put(k, v)` (fork `TLA+` with U5). Read `$SCRATCH/u5/evidence/spec-u5.md` sections 2 and 3 in
full: the table of section 2 is the translation, and its two measured facts are binding.
`put` is `(k :> v) @@ m`, never `EXCEPT` alone, because TLC's `EXCEPT` on a key outside the
domain leaves the function unchanged with no error. `get` on a missing key is undefined in USE,
so write it as `IF k \in DOMAIN m THEN m[k] ELSE Undef`, never a bare `m[k]`. The judge is
`$SCRATCH/u5/evidence/probes/MapAttr.tla` (with `.cfg` and `.out`, 12 distinct states) over the
model `$SCRATCH/u5/evidence/claims/map.use` (or the model the spec names). Do not open
`$SCRATCH/u5/evidence/hidden/` or `fix-1.diff`.

## Your unit
Make the thinnest slice: a Map-valued attribute and the Map expressions above, wherever
`Translator` writes attribute types, `Init`, invariants and SOIL operation bodies. The type gives
`TypeOK` a clause such as `DOMAIN f \subseteq K /\ \A k \in DOMAIN f : f[k] \in V` (or the form
the judge uses). Refuse with a message what the slice does not place. Never drop a construct.

Flip the probes `noform:map_literal` and `noform:map_type` and the inventory rows
`function construction` and `function literals :> and @@` with a note, only with evidence. Tick
the roadmap's U5 boxes and add a ticked U5 box to the protocol, only with their evidence.
Append one 8-field row per decision to `tla-protocol-log.tsv`.

## Checks (in addition to the shared ones)
Write `analysis/phase-s/run-u5.sh <out>`, with its judge copied into `analysis/phase-s/u5/`. It
asserts:
- on the map model, USE's attribute values and TLC's values of the generated spec agree in every
  reachable state, and the generated spec's state count equals the judge's (12). TLC prints a
  function on `1..n` as a sequence (`<<"a">>`); parse both forms;
- `get` on a missing key gives undefined in USE and `Undef` in the generated spec;
- a broken variant built in the out dir changes a verdict: a `put` written as `EXCEPT` alone, or
  one that drops the old keys.

Add the step to `ci/tla-ci.sh` after `run-u7.sh`. Run `run-u5.sh` and `run-u7.sh` locally, each
as `forklock <command>` (never nested), and delete their output once they pass. Do not run the
full `tla-ci.sh`; the GitHub CI runs it on the PR.

Add one row to the README table of USE additions for `Map` and `units/u5-map/` (the lead
creates that folder at the close), and move U5 out of "What comes next".

## Where, overrides
- Worktree: `$SCRATCH/w-u5`, branch `u5-translator` (from origin/TLA+ fdce96c). Commit there.
  Do not push.
- Env: `source $SCRATCH/s3env.sh` (puts `forklock` on PATH). `USE_FORK` is the fork with U5,
  already built. Do not change its sources. `use -nogui -nr` reads stdin, so close it.
- Keep each file's line endings, and write new files with LF.
- If a hook blocks a commit message in Bash, write it to a file and use `git commit -F`.
- If you stop at your budget, commit what passes and report what is left, step by step.

Report under 300 words: each step with its command and exit code, and every bug found and not
fixed, one line each.

Budget: $5
