# Notes for agents working in this repository

## The USE to TLA+ prototype must not be lost

The branch `claude/brave-gauss-m0bmj8` exists in two repositories, and both copies are archives:

- In kapp667/use4llm-plugins, it holds the first USE to TLA+ prototype, under `prototypes/use-to-tla/`. It is about 80 files and 7,400 lines that exist on no other branch. Draft PR #43 of that repository shows it, marked "do not merge". Merging `develop` into it is the only update it has had.
- In kapp667/use4llm, the branch of the same name is a separate piece of work, shown by draft PR #3.

The same rules hold for both copies:

- Never delete, force-push, rebase or reset `claude/brave-gauss-m0bmj8`.
- Never close or merge PR #43 of kapp667/use4llm-plugins or PR #3 of kapp667/use4llm. Only the owner decides what happens to them.
- Do not push to either branch unless the owner asks for it.
- Branch cleanups and stale-branch sweeps skip both branches.

## kapp667/use4llm-plugins is archived

Everything moved into this repository: the plugins live under `plugins/`, with their history. kapp667/use4llm-plugins is archived and read-only. Open every PR of the TLA+ work in this repository, to `TLA+`. `.claude/hooks/tla-pr-target.py` refuses a PR created, changed or merged in the archived repository.
