# Source wave for verify-use: one feature file

Goal: keep the `verify-use` skill's feature map true to USE's source, so an LLM that drives the
real USE shell gets the right expectations. Read only: do not edit any file, do not run USE.

Repo: $SCRATCH/tla-use (branch `TLA+` of the USE fork).
Skill: `.claude/skills/verify-use/` (read SKILL.md and features/README.md first).

Explain from source how your feature works for a user of the shell, check each claim of your
feature file against the code (grammar `*.gpart`, `use-core/src/main/java/org/tzi/use/...`,
the shell in `use-gui`), and return exactly:
1. Feature summary (3 lines).
2. Source entry points (file:line, at most 6).
3. Likely drift: each claim of the feature file the source contradicts or no longer supports,
   with file:line; or "none".
4. One live-verification recipe: a tiny `model.use` and `commands.cmd` (ending with `exit`)
   that exercises every sub-feature of the file, and the lines the transcript must show.
Keep the reply under 60 lines.
