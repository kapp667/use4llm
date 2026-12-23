# Implementation task: USE refuses a repeated annotation name or key

Role brief, read it first: `.claude/skills/use-mode/briefs/brief-impl-use.md` in the worktree. This file wins where they differ.

- <worktree> = $SCRATCH/ua/wt, branch checked out, tests committed. Your inputs are the three files in $SCRATCH/ua/impl-in. Open no other folder of $SCRATCH.
- Apply fix-UA.diff first with `git apply`. The committed tests pass on it. Write your own change only where it does not apply or a test fails, and say so.
- `bazel` is on the PATH. One bazel at a time.
- Change only files under src/main. There is no issue number, so write no `Fixes` line.
- One commit. Subject: `fix(use): refuse a repeated annotation name or key`. The body says in plain sentences what was lost and what USE does now, and that annotations of an association class now reach the model. Last line, exactly: `Co-Authored-By: Claude Haiku 5.5 <noreply@anthropic.com>`. No local path.
- Done: `bazel test //use-core:unit //use-gui:it_ShellIT` exits 0, the changed files keep LF, and `git status --short` is empty.
