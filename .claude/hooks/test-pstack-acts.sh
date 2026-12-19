#!/usr/bin/env bash
# Check that pstack-acts.py lets each act through when its leaf was read, and refuses it otherwise,
# on synthetic transcripts and a fake pstack install. When pstack is installed for this user, also
# check that the hook's tables match pstack's act table, path kinds and Principles section.
# Prints PASS or FAIL per case; exits non-zero on any FAIL.
set -u
# Under Bazel the JDK and Python of the build come first on PATH (build/junit/tool_path.sh).
# shellcheck source=/dev/null
[ -z "${JUNIT_TOOLS:-}" ] || . "$TEST_SRCDIR/_main/build/junit/tool_path.sh"
here="$(cd "${HOOKS_DIR:-$(dirname "${BASH_SOURCE[0]}")}" && pwd)"
hook="$here/pstack-acts.py"
real_home="$HOME"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
fails=0

home="$tmp/home"
skills="$home/.claude/plugins/synced/x/pstack/skills"
for leaf in poteto-mode principle-foundational-thinking principle-prove-it-works principle-laziness-protocol \
	principle-test-behavior-not-implementation technical-writing unslop; do
	mkdir -p "$skills/$leaf"
	echo "# $leaf" >"$skills/$leaf/SKILL.md"
done
mkdir -p "$tmp/empty" "$tmp/s/subagents"

read_of() { # <id> <leaf>: one Read tool_use and its result
	printf '{"type":"assistant","message":{"content":[{"type":"tool_use","id":"%s","name":"Read","input":{"file_path":"%s/%s/SKILL.md"}}]}}\n' "$1" "$skills" "$2"
	printf '{"type":"user","message":{"content":[{"type":"tool_result","tool_use_id":"%s","content":"x"}]}}\n' "$1"
}
transcript() { # <file> <leaf...>: a transcript that read each leaf
	local file="$1" n=0 leaf
	shift
	: >"$file"
	for leaf in "$@"; do n=$((n + 1)); read_of "t$n" "$leaf" >>"$file"; done
}
transcript "$tmp/none.jsonl"
transcript "$tmp/code.jsonl" principle-foundational-thinking
transcript "$tmp/doc-half.jsonl" technical-writing
transcript "$tmp/prove.jsonl" principle-prove-it-works
transcript "$tmp/prove-lazy.jsonl" principle-prove-it-works principle-laziness-protocol
transcript "$tmp/s/subagents/agent-a1.jsonl" principle-foundational-thinking
read_of t1 principle-foundational-thinking >"$tmp/failed.jsonl"
sed -i 's/"content":"x"/"content":"x","is_error":true/' "$tmp/failed.jsonl"
read_of t1 principle-foundational-thinking | sed 's/"input":{/"input":{"limit":5,/' >"$tmp/partial.jsonl"
transcript "$tmp/s.jsonl"

run() { # <name> <expected exit> <expect block: yes|no> <HOME> <stdin>
	local rc=0 out
	out="$(printf '%s' "$5" | HOME="$4" CLAUDE_PROJECT_DIR=/p python3 -I "$hook" 2>/dev/null)" || rc=$?
	local blocked=no
	case "$out" in *'"decision": "block"'*) blocked=yes ;; esac
	if [ "$rc" -eq "$2" ] && [ "$blocked" = "$3" ]; then echo "PASS $1 (exit $rc, block $blocked)"
	else echo "FAIL $1 (exit $rc, block $blocked; expected exit $2, block $3)"; fails=$((fails + 1)); fi
}
agent() { printf '{"hook_event_name":"PreToolUse","tool_name":"Agent","tool_input":{"prompt":"x"%s}}' "$1"; }
write() { # <transcript> <path> [agent id]
	printf '{"hook_event_name":"PreToolUse","tool_name":"Write","transcript_path":"%s","cwd":"/p","tool_input":{"file_path":"%s","content":""}%s}' \
		"$1" "$2" "${3:+,\"agent_id\":\"$3\"}"
}
stop() { # <event> <transcript> <message> [extra fields]
	printf '{"hook_event_name":"%s","transcript_path":"%s","last_assistant_message":"%s"%s}' "$1" "$2" "$3" "${4:-}"
}
handback() { printf '{"hook_event_name":"PreToolUse","tool_name":"SubagentHandback","transcript_path":"%s","tool_input":{"message":"%s"}}' "$1" "$2"; }

# 1. Agent started without effort.
run effort-given 0 no "$home" "$(agent ',"effort":"high"')"
run effort-missing 2 no "$home" "$(agent '')"
# 2. Write before the required leaf is read.
run code-after-leaf 0 no "$home" "$(write "$tmp/code.jsonl" /p/src/App.java)"
run code-before-leaf 2 no "$home" "$(write "$tmp/none.jsonl" /p/src/App.java)"
run test-before-leaf 2 no "$home" "$(write "$tmp/code.jsonl" /p/src/AppTest.java)"
run doc-half-read 2 no "$home" "$(write "$tmp/doc-half.jsonl" /p/README.md)"
run outside-project 0 no "$home" "$(write "$tmp/none.jsonl" /tmp/x.py)"
run failed-read 2 no "$home" "$(write "$tmp/failed.jsonl" /p/a.py)"
run partial-read 2 no "$home" "$(write "$tmp/partial.jsonl" /p/a.py)"
run subagent-transcript 0 no "$home" "$(write "$tmp/s.jsonl" /p/a.py a1)"
run no-pstack 0 no "$tmp/empty" "$(write "$tmp/none.jsonl" /p/a.py)"
# 3. principle-prove-it-works never read.
run prove-read 0 no "$home" "$(stop SubagentStop "$tmp/prove.jsonl" finished ',"agent_type":"pstack:poteto-agent"')"
run prove-unread 0 yes "$home" "$(stop SubagentStop "$tmp/none.jsonl" finished ',"agent_type":"pstack:poteto-agent"')"
run prove-unread-lead 0 yes "$home" "$(stop Stop "$tmp/none.jsonl" finished)"
run prove-unread-active 0 yes "$home" "$(stop Stop "$tmp/none.jsonl" finished ',"stop_hook_active":true')"
run not-a-worker 0 no "$home" "$(stop SubagentStop "$tmp/none.jsonl" finished ',"agent_type":"Explore"')"
run handback-unread 2 no "$home" "$(handback "$tmp/none.jsonl" finished)"
run handback-read 0 no "$home" "$(handback "$tmp/prove.jsonl" finished)"
# 4. Principle cited without its leaf read.
run cite-read 0 no "$home" "$(stop Stop "$tmp/prove-lazy.jsonl" 'Laziness Protocol cut the flag.')"
run cite-unread 0 yes "$home" "$(stop Stop "$tmp/prove.jsonl" 'Laziness Protocol cut the flag.')"
run cite-lowercase 0 no "$home" "$(stop Stop "$tmp/prove.jsonl" 'a laziness protocol')"
run cite-unread-handback 2 no "$home" "$(handback "$tmp/prove.jsonl" 'Laziness Protocol cut it.')"
run cite-no-file-active 0 no "$home" "$(stop Stop "$tmp/prove.jsonl" 'Build the Lever.' ',"stop_hook_active":true')"
run cite-no-file 0 yes "$home" "$(stop Stop "$tmp/prove.jsonl" 'Build the Lever.')"

# The committed tables match the installed pstack's, when pstack is installed.
if HOME="$real_home" python3 -I - "$hook" "$(cd "$here/../.." && pwd)" <<'EOF'; then echo "PASS pstack-tables"; else fails=$((fails + 1)); fi
import importlib.util, json, re, subprocess, sys
sys.dont_write_bytecode = True
spec = importlib.util.spec_from_file_location("acts", sys.argv[1])
acts = importlib.util.module_from_spec(spec)
spec.loader.exec_module(acts)
root, repo = acts.pstack_root(), sys.argv[2]
if root is None:
	print("SKIP pstack-tables (pstack is not installed)")
	sys.exit(0)
source = (root / "hooks/pstack-install-hook.mjs").read_text()
names = [n for a in ("SOURCE", "CONFIGURATION", "BUILD_FILES") for n in re.findall(r"'([^']+)'", source.split(f"const {a} = [", 1)[1].split("];", 1)[0])]
probes = [f"x.{n}" for n in names] + names + ["PR.md", "a/tests/x.py", "b_test.go", "CIT.java", "y.md"]
paths = subprocess.run(["git", "-C", repo, "ls-files"], capture_output=True, text=True, check=True).stdout.split()
paths = [f"{repo}/{p}" for p in paths + probes] + ["/tmp/x.py"]
js = """
import { DEFAULTS, actsOf } from %s;
const paths = JSON.parse(require_stdin());
""" % json.dumps("file://" + str(root / "hooks/pstack-install-hook.mjs"))
js = js.replace("require_stdin()", "(await import('node:fs')).readFileSync(0, 'utf8')")
js += "console.log(JSON.stringify({rows: Object.values(DEFAULTS).map((d) => d.trigger).filter(Boolean), acts: paths.map((p) => actsOf('Write', { file_path: p }, %s))}));" % json.dumps(repo)
out = json.loads(subprocess.run(["node", "--input-type=module", "-e", js], input=json.dumps(paths), capture_output=True, text=True, check=True).stdout)
bad = []
table = {k: tuple(t["need"].split("/")[1] for t in out["rows"] if t.get("any") and k in t["acts"]) for k in ("code", "test", "doc")}
if table != acts.WRITE_LEAVES:
	bad.append(f"WRITE_LEAVES {acts.WRITE_LEAVES} != pstack {table}")
bad += [f"path kind of {p}: {acts.file_kinds(p, repo)} != pstack {a}" for p, a in zip(paths, out["acts"]) if list(acts.file_kinds(p, repo)) != a]
mode = (root / "skills/poteto-mode/SKILL.md").read_text()
section = mode.split("\n## Principles\n", 1)[1].split("\n## ", 1)[0]
kebab = lambda t: "principle-" + re.sub(r"[^a-z0-9 -]", "", t.lower()).replace(" ", "-")
found = {m["title"]: m["leaf"] or kebab(m["title"]) for m in re.finditer(r"^- \*\*(?P<title>[^*]+?)\.?\*\*(?: \(\*\*(?P<leaf>[\w-]+)\*\*\))?", section, re.M)}
if found != acts.PRINCIPLES:
	bad.append(f"PRINCIPLES differ from pstack: {set(found.items()) ^ set(acts.PRINCIPLES.items())}")
for line in bad[:20]:
	print("FAIL pstack-tables:", line)
sys.exit(1 if bad else 0)
EOF
[ "$fails" -eq 0 ]
