# U5 review, round 1 (b89140a)

No blocking finding. Claims 1-7 hold on the pinned jar and the fork's USE.

1. weak-check, not verdict-changing. analysis/phase-s/u5/MapAttr.tla:10 defines Put == (k :> v) @@ f, the same formula the translator emits (Translator.java put case). The judge alone does not establish what put means. Its ASSUMEs (explicit [k \in {1,2} |-> ...], EXCEPT on a new key) and step 5 of run-u5.sh, which compares USE's 43 runs against the same 12 values, do. Claim 1 stands.
2. style, not verdict-changing. tla-inventory.tsv, row "function construction" ($FcnConstructor), is marked generated/yes. No USE form produces [x \in S |-> e], and the row's own note says the comprehension stays refused. It overstates coverage, not the meaning of a spec.
3. style, already in the base, not verdict-changing. A step with a Map parameter (e/p.use, set(m : Map(Integer, String))) is refused in ops.tsv ("no domain for a parameter of type Map"), but the summary line says "3 operations translated, 0 refused". The refusal is on record, so nothing is silent. The ' 0 refused' grep in run-u5.sh would not see a refused step, but steps 4 and 5 would.

Proved:
- forklock analysis/phase-s/run-u5.sh out -> "U5 OK". The judge, the generated spec and USE reach the same 12 values. The except mutant gives 3 values and the drop mutant 6.
- USE: Map{1 |-> undefined}, Map{undefined |-> 'a'}, put(2, undefined), put(undefined, 'b') and get(undefined) are all undefined. That matches strict(). Map = undefined is false, and the translator's '=' is not strict.
- USE has only get, keys and put on Map (StandardOperationsMap). put copies the map. Map{} does not parse, so the literal is never empty.
