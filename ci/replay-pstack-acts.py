#!/usr/bin/env python3
"""Replay .claude/hooks/pstack-acts.py over past Claude Code transcripts.

Usage: python3 -I ci/replay-pstack-acts.py <transcript or folder>...

For each class of the hook, prints how many past calls or stops it would refuse, how many
agents made at least one, and three examples as transcript file name and line number. It never
prints transcript text. A folder is searched for .jsonl files. A subagent's type comes from the
agent-<id>.meta.json file next to its transcript. A write's project folder is the record's cwd.
The main session stops at each assistant record whose stop_reason is end_turn. A subagent stops
at its SubagentHandback call, or at its last assistant record when it made none.
Local only: CI has no transcripts.
"""
import importlib.util
import json
import sys
from collections import Counter, defaultdict
from pathlib import Path

sys.dont_write_bytecode = True
spec = importlib.util.spec_from_file_location("acts", Path(__file__).resolve().parent.parent / ".claude/hooks/pstack-acts.py")
acts = importlib.util.module_from_spec(spec)
spec.loader.exec_module(acts)

CLASSES = ("1 agent without effort", "2 write before its leaf", "3 finish before prove-it-works", "4 principle cited unread")


def transcripts(args):
	for arg in map(Path, args):
		yield from sorted(arg.rglob("*.jsonl")) if arg.is_dir() else [arg]


def agent_type(path):
	meta = path.with_suffix(".meta.json")
	return json.loads(meta.read_text()).get("agentType") if meta.is_file() else None


def text_of(record):
	return "\n".join(str(b.get("text") or "") for b in acts.blocks(record) if b.get("type") == "text")


def replay(path, tally):
	records = []
	for number, line in enumerate(path.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
		try:
			records.append((number, json.loads(line)))
		except ValueError:
			continue
	failed = {b.get("tool_use_id") for _, r in records for b in acts.blocks(r) if b.get("type") == "tool_result" and b.get("is_error") is True}
	subagent, kind = path.name.startswith("agent-"), agent_type(path)
	read, texts = set(), defaultdict(str)
	assistant = [n for n, r in records if r.get("type") == "assistant"]
	handback = any(b.get("name") == "SubagentHandback" for _, r in records for b in acts.blocks(r))

	def event(cls, number, refused, leaves=()):
		tally[cls]["events"] += 1
		if refused:
			tally[cls]["refused"] += 1
			tally[cls]["agents"].add(path)
			tally[cls]["leaves"].update(leaves)
			if len(tally[cls]["examples"]) < 3:
				tally[cls]["examples"].append(f"{path.name}:{number}")

	def finish(number, text):
		missing = [leaf for leaf in acts.stop_needs(kind, text) if leaf not in read]
		if kind not in acts.NOT_WORKERS:
			event(CLASSES[2], number, acts.PROVE not in read)
		cited = [leaf for leaf in missing if leaf in acts.cited(text)]
		if acts.cited(text):
			event(CLASSES[3], number, bool(cited), cited)

	for number, record in records:
		if record.get("type") != "assistant":
			continue
		message = record.get("message") or {}
		texts[message.get("id")] += text_of(record)
		for block in acts.blocks(record):
			if block.get("type") != "tool_use":
				continue
			name, inp = block.get("name"), block.get("input") or {}
			if name in ("Agent", "Task"):
				event(CLASSES[0], number, not inp.get("effort"))
			elif name in acts.FILE_TOOLS:
				kinds = acts.file_kinds(str(inp.get("file_path") or inp.get("notebook_path") or ""), str(record.get("cwd") or ""))
				need = [leaf for k in kinds for leaf in acts.WRITE_LEAVES.get(k, ())]
				if need:
					missing = [leaf for leaf in dict.fromkeys(need) if leaf not in read]
					event(CLASSES[1], number, bool(missing), missing)
			elif name == "SubagentHandback":
				finish(number, str(inp.get("message") or ""))
			if (leaf := acts.read_leaf(block)) and block.get("id") not in failed:
				read.add(leaf)
		if (not handback and number == assistant[-1]) if subagent else message.get("stop_reason") == "end_turn":
			finish(number, texts[message.get("id")])


def main(args):
	if not args:
		sys.exit(__doc__)
	tally = {c: {"events": 0, "refused": 0, "agents": set(), "leaves": Counter(), "examples": []} for c in CLASSES}
	files = list(transcripts(args))
	for path in files:
		replay(path, tally)
	print(f"transcripts {len(files)}")
	for cls, t in tally.items():
		print(f"class {cls}: refused {t['refused']} of {t['events']} events, in {len(t['agents'])} transcripts")
		for leaf, n in t["leaves"].most_common():
			print(f"  {leaf}: {n}")
		for example in t["examples"]:
			print(f"  example {example}")


if __name__ == "__main__":
	main(sys.argv[1:])
