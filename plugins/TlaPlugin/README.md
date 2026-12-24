# TlaPlugin

To run the plugin in the CI of your own project, follow [Check a USE model in your CI](../docs/tla-plugin-in-ci/check-a-model-in-ci.md).

This folder holds the production code of the USE to TLA+ plugin. The production run in
`p2p/tla-plugin/` builds it from the handover in `p2p/tla-plugin/handover/`.

The code here never copies the prototype's code. A production agent works in a worktree where
`prototypes/use-to-tla/translator/` is absent, and each run of
`.claude/skills/verify-prototype-to-production/scripts/check-run.py` compares this folder with the
prototype using jscpd.
