#!/usr/bin/env python3
"""Hook registered in .claude/settings.json that refuses four acts pstack forbids.

1. PreToolUse Agent: a call with no `effort`.
2. PreToolUse Write, Edit, NotebookEdit: a write of a code, test or doc file before the acting
   agent read the leaf that pstack's act table names for that kind of file (WRITE_LEAVES).
3. Stop, SubagentStop and PreToolUse SubagentHandback: a finish before the agent read
   principle-prove-it-works.
4. The same events: a final message that names a pstack principle whose leaf the agent never read.

A read is a Read tool call, with no offset or limit and no error, of a pstack skills/<leaf>/SKILL.md
file in the agent's own transcript. Checks 2 to 4 need pstack installed under ~/.claude/plugins.
Input that cannot be read, or a transcript that does not exist, lets the act through: the agent
could not satisfy a refusal it cannot clear. A stop goes through when stop_hook_active is set and
no missing leaf exists on disk, so that a renamed leaf cannot loop the agent.
"""
import json
import os
import re
import sys
from pathlib import Path

ROLES = ".claude/skills/use-mode/reference/roles.md"
PROVE = "principle-prove-it-works"

# pstack's act table rows that every agent obeys for a file write, keyed by the kind of file.
# test-pstack-acts.sh compares this table with pstack's DEFAULTS when pstack is installed.
WRITE_LEAVES = {
	"code": ("principle-foundational-thinking",),
	"test": ("principle-test-behavior-not-implementation",),
	"doc": ("technical-writing", "unslop"),
}

# The Principles section of pstack's poteto-mode SKILL.md: title to leaf.
PRINCIPLES = {
	"Laziness Protocol": "principle-laziness-protocol",
	"Foundational Thinking": "principle-foundational-thinking",
	"Redesign from First Principles": "principle-redesign-from-first-principles",
	"Attack the Premise": "principle-attack-the-premise",
	"Subtract Before You Add": "principle-subtract-before-you-add",
	"Minimize Reader Load": "principle-minimize-reader-load",
	"Outcome-Oriented Execution": "principle-outcome-oriented-execution",
	"Experience First": "principle-experience-first",
	"Exhaust the Design Space": "principle-exhaust-the-design-space",
	"Build the Lever": "principle-build-the-lever",
	"Model the Domain": "principle-model-the-domain",
	"Boundary Discipline": "principle-boundary-discipline",
	"Type System Discipline": "principle-type-system-discipline",
	"Make Operations Idempotent": "principle-make-operations-idempotent",
	"Migrate Callers Then Delete Legacy APIs": "principle-migrate-callers-then-delete-legacy-apis",
	"Separate Before Serializing Shared State": "principle-separate-before-serializing-shared-state",
	"Prove It Works": "principle-prove-it-works",
	"Fix Root Causes": "principle-fix-root-causes",
	"Sequence Work into Verifiable Units": "principle-sequence-verifiable-units",
	"Test Behavior, Not Implementation": "principle-test-behavior-not-implementation",
	"Explain the Number": "principle-explain-the-number",
	"Guard the Context Window": "principle-guard-the-context-window",
	"Never Block on the Human": "principle-never-block-on-the-human",
	"Encode Lessons in Structure": "principle-encode-lessons-in-structure",
}
CITED = re.compile("|".join(rf"(?<![\w-]){re.escape(t)}(?![\w-])" for t in PRINCIPLES))

# Agent types that are not pstack workers. Checks 3 and 4 skip them.
NOT_WORKERS = frozenset({"claude-code-guide", "web-fetch", "statusline-setup", "Explore", "Plan"})

FILE_TOOLS = ("Write", "Edit", "NotebookEdit", "MultiEdit")

# pstack's PATH_KINDS: the first row whose patterns all match the project-relative path wins.
SOURCE = ["c", "h", "cc", "cpp", "cxx", "hpp", "hh", "hxx", "cs", "fs", "fsi", "fsx", "vb", "go", "java", "kt", "kts", "scala", "groovy", "clj", "cljs", "cljc", "js", "jsx", "mjs", "cjs", "ts", "tsx", "mts", "cts", "py", "pyi", "pyx", "ipynb", "rb", "rake", "rs", "php", "swift", "m", "mm", "sh", "bash", "zsh", "fish", "ps1", "psm1", "bat", "lua", "pl", "pm", "r", "jl", "dart", "ex", "exs", "erl", "hrl", "hs", "ml", "mli", "elm", "nim", "zig", "sol", "vue", "svelte", "astro", "html", "css", "scss", "sass", "less", "sql", "graphql", "proto", "ocl", "use", "soil"]
CONFIGURATION = ["json", "jsonc", "json5", "yaml", "yml", "toml", "xml", "properties", "ini", "cfg", "conf", "gradle", "env", "tf", "hcl", "nix", "cmake", "mk", "bazel", "bzl", "sbt"]
BUILD_FILES = ["Dockerfile", "Containerfile", "Makefile", "GNUmakefile", "CMakeLists.txt", "pom.xml", "Jenkinsfile", "Gemfile", "Rakefile", "Justfile", "go.mod", "requirements.txt", ".env"]
CODE = re.compile(
	rf"(?:^|/)(?:[^/]+\.(?:{'|'.join(SOURCE + CONFIGURATION)})|{'|'.join(map(re.escape, BUILD_FILES))})$", re.IGNORECASE
)
TEST_LIKE = re.compile(
	r"(?:^|/)(?:[Tt]ests?|[Ss]pecs?|__tests__|[Tt]esting)/|(?:[._](?:test|spec)|(?:^|/)test_[^/]*|Tests?|Spec|[a-z\d]IT)\.[^/]+$"
)
PATH_KINDS = (
	((re.compile(r"^[/$~]|(?:^|/)(?:vendor|node_modules|\.claude|\.git)/"),), ()),
	((re.compile(r"(?:^|/)PR\.md$"),), ("doc", "pr")),
	((re.compile(r"\.(?:md|mdx|markdown|rst|adoc)$", re.IGNORECASE),), ("doc",)),
	((CODE, TEST_LIKE), ("test",)),
	((CODE,), ("code",)),
)

LEAF_PATH = re.compile(r"/pstack/(?:[^/]+/)*?skills/([^/]+)/SKILL\.md$")


def file_kinds(path, project):
	own = path[len(project) + 1:] if path.startswith(project + "/") else path
	return next((kinds for patterns, kinds in PATH_KINDS if all(p.search(own) for p in patterns)), ())


def read_leaf(block):
	"""The leaf a Read tool_use block reads in full, or None."""
	inp = block.get("input") or {}
	if block.get("name") != "Read" or "offset" in inp or "limit" in inp:
		return None
	match = LEAF_PATH.search(os.path.normpath(str(inp.get("file_path") or "")))
	return match.group(1) if match else None


def blocks(record):
	content = (record.get("message") or {}).get("content") if isinstance(record.get("message"), dict) else None
	return [b for b in content if isinstance(b, dict)] if isinstance(content, list) else []


def leaves_read(transcript):
	uses, failed = {}, set()
	with open(transcript, encoding="utf-8", errors="replace") as lines:
		for line in lines:
			if "SKILL.md" not in line and '"is_error":true' not in line:
				continue
			try:
				record = json.loads(line)
			except ValueError:
				continue
			for block in blocks(record):
				if block.get("type") == "tool_use" and (leaf := read_leaf(block)):
					uses[block.get("id")] = leaf
				elif block.get("type") == "tool_result" and block.get("is_error") is True:
					failed.add(block.get("tool_use_id"))
	return {leaf for use, leaf in uses.items() if use not in failed}


def cited(text):
	return [PRINCIPLES[m.group(0)] for m in CITED.finditer(text or "")]


def stop_needs(agent_type, text):
	return [] if agent_type in NOT_WORKERS else list(dict.fromkeys([PROVE, *cited(text)]))


def transcript_of(event):
	path, agent = event.get("transcript_path"), event.get("agent_id")
	if not path:
		return None
	own = Path(path)
	if agent and own.name != f"agent-{agent}.jsonl":
		own = own.parent / own.stem / "subagents" / f"agent-{agent}.jsonl"
	return own if own.is_file() else None


def pstack_root():
	plugins = Path.home() / ".claude" / "plugins"
	found = [
		p.parents[2]
		for depth in range(1, 5)
		for p in plugins.glob("*/" * depth + "skills/poteto-mode/SKILL.md")
		if "pstack" in p.relative_to(plugins).parts
	]
	return max(found, key=lambda root: (root / "skills/poteto-mode/SKILL.md").stat().st_mtime, default=None)


def leaf_file(root, leaf):
	return root / "skills" / leaf / "SKILL.md"


def refuse(message):
	print("pstack-acts: " + message, file=sys.stderr)
	sys.exit(2)


def read_list(root, leaves):
	return "\n".join(f"- {leaf_file(root, leaf)}" for leaf in leaves)


def main():
	try:
		event = json.load(sys.stdin)
		hook, tool = event.get("hook_event_name"), event.get("tool_name")
		tool_input = event.get("tool_input") or {}
	except (ValueError, AttributeError):
		return
	if hook == "PreToolUse" and tool in ("Agent", "Task"):
		if not tool_input.get("effort"):
			refuse(f"this {tool} call has no effort parameter. Pass effort, and model, as {ROLES} gives them for the role.")
		return
	stop = hook in ("Stop", "SubagentStop")
	if not (stop or (hook == "PreToolUse" and tool in (*FILE_TOOLS, "SubagentHandback"))):
		return
	root, transcript = pstack_root(), transcript_of(event)
	if root is None or transcript is None:
		return
	read = leaves_read(transcript)
	if hook == "PreToolUse" and tool in FILE_TOOLS:
		path = str(tool_input.get("file_path") or tool_input.get("notebook_path") or "")
		project = os.environ.get("CLAUDE_PROJECT_DIR") or event.get("cwd") or os.getcwd()
		kinds = file_kinds(path, project)
		need = [leaf for kind in kinds for leaf in WRITE_LEAVES.get(kind, ())]
		missing = [leaf for leaf in dict.fromkeys(need) if leaf not in read and leaf_file(root, leaf).is_file()]
		if missing:
			refuse(
				f"pstack's act table requires these leaves before writing a {'/'.join(kinds)} file. Read each "
				f"in full with the Read tool, then make this call again.\n{read_list(root, missing)}"
			)
		return
	text = tool_input.get("message") if tool == "SubagentHandback" else event.get("last_assistant_message")
	missing = [leaf for leaf in stop_needs(event.get("agent_type"), text) if leaf not in read]
	readable = [leaf for leaf in missing if leaf_file(root, leaf).is_file()]
	if not missing or (stop and event.get("stop_hook_active") and not readable) or (not stop and not readable):
		return
	reason = (
		"before you finish, read these leaves in full with the Read tool. Check your report against "
		"principle-prove-it-works, and cite only principles whose leaf you read. Then finish again.\n"
		+ read_list(root, missing)
	)
	if stop:
		print(json.dumps({"decision": "block", "reason": "pstack-acts: " + reason}))
		return
	refuse(reason)


if __name__ == "__main__":
	main()
