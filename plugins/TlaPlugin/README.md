# TlaPlugin

To run the plugin in the CI of your own project, follow [Check a USE model in your CI](../docs/tla-plugin-in-ci/check-a-model-in-ci.md).

The plugin adds one command to the USE shell:

```
tla [-check] [-tlc <jar>] [-timeout <seconds>] [-expect <file>] <outDir>
```

- `-check` runs TLC on the generated spec. It needs `-tlc <jar>`, because the plugin brings no jar.
- A relative path is resolved against the folder where USE was started. Put a path with a space in double quotes.
- Every error is one line, `tla: <CODE> <element>: <message>`. A `-q` run prints these lines on stderr and nothing else.
- A run with a correct line leaves `tla-verdict.json` in `<outDir>`. A usage error leaves none.
- `exit_status` in that file is the plugin's own status. The `-q` process can end with another one: USE returns 2 when any
  other command of the script failed, for example `constants K = 0` against `assume K > 0`.
- `other_annotations` in that file lists each annotation that is not `@tla` and that the plugin left alone. Read it when you
  expect a setting to act and it does not.

This folder holds the production code of the USE to TLA+ plugin. The production run in
`p2p/tla-plugin/` builds it from the handover in `p2p/tla-plugin/handover/`.

The code here never copies the prototype's code. A production agent works in a worktree where
`prototypes/use-to-tla/translator/` is absent, and each run of
`.claude/skills/verify-prototype-to-production/scripts/check-run.py` compares this folder with the
prototype using jscpd.
