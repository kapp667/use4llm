"""Save a closed unit's hidden checks and evidence into the repository.

Usage: python3 -I prototypes/use-to-tla/ci/save-unit.py <unit scratch dir> <unit name> [decision log]

The unit scratch dir holds evidence/ and evidence/hidden/, as the lead keeps them while the unit
is open. Files land in prototypes/use-to-tla/units/<unit name>/ under hidden/ and evidence/.
The script does not save per-unit briefs. The role rules already live in use-mode's briefs/, and
a brief repeats them with machine-specific strings. From evidence/ the script saves the .md files,
and each file that the decision log names by its path units/<unit name>/evidence/<file>. Pass the
log as the optional third argument (p2p/tla-plugin/decisions.tsv for plugin units). Every other
raw output stays local.
Local paths become $SCRATCH, $FORK, $PLUGINS, $PSTACK, $CLAUDE_HOME, $HOME and $TMP. The value of
each -Dhttp(s).proxyHost and -Dhttp(s).proxyPort option becomes <proxy>. Logs, jars and files over
200 kB are skipped. Run it only after the unit is merged. Until then its hidden checks must stay
out of every checkout an implementer gets.
"""
import pathlib, re, sys

SUBS = [
    (rb"/root/\.claude/plugins/synced/[0-9a-f_-]+/pstack", b"$PSTACK"),
    (rb"/tmp/claude-[0-9]+/[^\s`'\")]*/scratchpad", b"$SCRATCH"),
    (rb"/tmp/claude-[0-9]+/[^\s`'\")]*", b"$SCRATCH"),
    (rb"/home/[^/\s]+/use4llm-plugins", b"$PLUGINS"),
    (rb"/home/[^/\s]+/use4llm", b"$FORK"),
    (rb"/root/\.claude", b"$CLAUDE_HOME"),
    (rb"/home/[^/\s`'\")]+", b"$HOME"),
    (rb"(?<![\w/])/tmp/", b"$TMP/"),
    (rb"(-Dhttps?\.proxy(?:Host|Port)=)[^\s`'\")]+", rb"\1<proxy>"),
]
SKIP = re.compile(r"(\.log|\.orig|\.bak|\.jar|\.class)$")
LEAK = re.compile((pathlib.Path(__file__).resolve().parents[3] / "ci/leak.pattern").read_bytes().strip())


def put(src, dst, root):
    data = src.read_bytes()
    for pat, rep in SUBS:
        data = re.sub(pat, rep, data)
    if LEAK.search(data.replace(b"noreply@anthropic.com", b"")):
        sys.exit(f"refused: {src} still holds a local path or an address")
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_bytes(data)
    print(dst.relative_to(root))


def main():
    src, name = pathlib.Path(sys.argv[1]), sys.argv[2]
    root = pathlib.Path(__file__).resolve().parents[3]
    out = root / "prototypes/use-to-tla/units" / name
    cited = pathlib.Path(sys.argv[3]).read_text() if len(sys.argv) > 3 else ""
    ev = src / "evidence"
    for f in sorted(ev.rglob("*")) if ev.is_dir() else []:
        if not f.is_file() or SKIP.search(f.name) or f.stat().st_size > 200_000:
            continue
        rel = f.relative_to(ev)
        if rel.parts[0] == "hidden":
            put(f, out / "hidden" / rel.relative_to("hidden"), root)
        elif f.suffix == ".md" or f"units/{name}/evidence/{rel}" in cited:
            put(f, out / "evidence" / rel, root)


if __name__ == "__main__":
    main()
