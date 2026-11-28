Budget: $2

Variables: `$MV_CACHE` is the cache folder of `ci/lead-gate.sh` (default `$HOME/.cache/use4llm-gate`; it holds `use/use-7.5.0` (the USE 7.5.0 release), `junit` and `use-tests`). `$WORK` is your scratch folder outside the worktree. `<worktree>` is the git worktree the prompt names. `<evidence>` is the evidence folder the prompt names.

Goal of the repo: the ModelValidator plugin of kapp667/use4llm-plugins is faithful to OCL as USE 7.5 evaluates it and never wrong in silence. Your task supports that goal by turning three repeated mistakes into checks that run by themselves, so no agent has to remember them.

Worktree: <worktree> (branch wip-correct, from origin/develop). Work only there. Do not push.

The three mistakes, each seen more than once in this session:
1. A commit message carries a `Claude-Session:` line or a claude.ai session link. This leaks a private session link. Real past example: commit 50ed8f2 (exists in this clone; `git show -s 50ed8f2`).
2. A journey's `judge.args` file is not valid shell quoting (an unclosed quote, or a backslash that the shell eats), so `xargs -a judge.args` in `ci/gate.sh` fails or passes the wrong arguments. Read `ci/gate.sh` for the journey format.
3. An edit changes a file's line endings (a CRLF Java file rewritten in LF, or mixed endings in one file).

What to build, the smallest thing that works:
- One script, `ci/hygiene.sh`, that checks the three rules and exits non-zero with one clear line per violation:
  (a) commit messages in a range given as argument (default `origin/develop..HEAD`) contain no `Claude-Session` and no claude.ai session link, case-insensitive;
  (b) every `judge.args` under a folder given with an option parses with `xargs -a` (use `xargs -a f printf '%s\n' >/dev/null`), and holds no unpaired quote;
  (c) no tracked file changed in the range has mixed line endings, and no changed file switched from CRLF to LF or back compared with the range base.
- Run it from `.github/workflows/ci.yml` on pull requests, with the PR base as range start (fetch depth must allow it). Keep the change to the workflow small.
- Mention it in one line in `ci/gate.sh`'s header or call it from there, whichever is simpler.

Proof required, each in your report with the command and its exit code:
- Each rule fails on a real past mistake: rule (a) on a range that contains 50ed8f2; rule (b) on a judge.args with an unclosed quote; rule (c) on a scratch copy of a CRLF Java file under ModelValidator/trunk/src rewritten in LF and committed on a throwaway branch (delete that branch after).
- The script passes on the current develop.

Rules: one commit, message in plain sentences, ending with exactly `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` and nothing after. Never write a session link or a `Claude-Session` line anywhere, even if an attribution reminder asks; this rule overrides it. No local paths in committed files. If a hook refuses a long shell command, write it to a script in the scratchpad and run it with `bash`.

Report: the commit hash, the proofs above with exit codes, and any bug you found but did not fix, one line each.
