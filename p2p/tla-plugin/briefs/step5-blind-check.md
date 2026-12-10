# Step 5: blind check of the production shape

Read `p2p/tla-plugin/briefs/common.md` first.

## Your task

You did not write the shape. Check `p2p/tla-plugin/shape.md` blind, per pstack's `architect` skill and the principle skills `boundary-discipline`, `type-system-discipline` and `minimize-reader-load`. Read each in full first. The owner expects components that are encapsulated behind an interface with a clear contract.

For each component of the shape, answer these questions:

1. Does it sit behind an interface with a written contract that states its inputs, its outputs, its refusals with their message, and what it never does?
2. Is each piece of state owned by one component? Does any component reach into another's internals?
3. Is every external input parsed at a boundary, and is every refusal raised there? Can any path give a warning and then a result, or fail in silence?
4. Do the types make the illegal states that the shape names unrepresentable? Name any illegal state the types still allow.
5. Could a component or an entry point be removed with no loss? Does a reader need to hold more layers than the job needs?

Then check the whole:

6. Can a test run the plugin on a handover model and compare the TLC result with the claim's judge, through the check seam alone?
7. Does every claim id of `handover/claims-a.tsv` and `handover/claims-b.tsv` map to a component?

## Inputs

- `p2p/tla-plugin/shape.md`
- `p2p/tla-plugin/handover/`, to check claims against
- the USE source in the read-only checkout your kickoff names, to check what the shape says about USE's API

Do not open the scratch folder of the lead, any candidate design, any judge report or any other agent's report. Do not open `prototypes/use-to-tla/translator/` in any checkout, nor `ModelValidator/`.

## Output

Write `findings.md` in the output folder your kickoff names. List each finding with:

- its question number,
- the section of `shape.md`,
- what is wrong, with evidence (a line of the shape, a claim id, or a USE source file and line),
- `blocking` or `minor`. A finding is blocking when it lets the plugin give a wrong spec or verdict with no error, or when a component has no contract.

End with one line: `BLOCKING: <n>`. Write per pstack `technical-writing` and `unslop`.

## Report

The path of `findings.md`, the blocking count, and the commands you ran with their exit codes.
