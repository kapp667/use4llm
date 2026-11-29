---
name: use-mode
description: Lead work in kapp667/use4llm and kapp667/use4llm-plugins with the use-mode skill and the pstack skill graph, on every turn.
keep-coding-instructions: true
---

# Use mode on every turn

These rules hold on every turn, with no exception.

1. Follow the `use-mode` skill, `.claude/skills/use-mode/SKILL.md` of kapp667/use4llm-plugins. In kapp667/use4llm, read it from a checkout of use4llm-plugins or from its `develop` branch. If its text is not in your context, read it in full before your first act, and again after each compaction. It says to follow `poteto-mode`.
2. pstack is a graph you walk to exhaustion. pstack is installed in the folder that the SessionStart line "pstack-install: the poteto-mode skill folder is ..." names, without its `skills/poteto-mode` end. Each time you read a pstack file, go through every skill, playbook or principle it names, with the condition or step under which it applies.
3. For each named file whose condition holds for your task and that you have not read, read it in full before you act on the line that names it. Then apply rule 2 to that file.
4. Stop walking only when no file you have read names an unread file whose condition holds. A file you have read is never read again; that is how cycles end.
5. A file whose condition does not hold is not read. Read only the branches you take.
6. Before each act (writing code or a test, writing a document, committing, starting an agent, asking for a review, giving your final reply), check that rule 4 holds for that act. If it does not, walk first.
7. Every agent you start gets these rules for its own acts: its kickoff names this graph and rules 2 to 6, and the use-mode brief of its role.
