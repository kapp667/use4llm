"""Plants of the U8 journey. Run in the clone: python3 -I u8-plants.py <name>.
Each plant edits the exact line of its target and exits 1 unless it hit exactly one line per file."""
import re
import sys

OLD = "https://github.com/kapp667/use4llm" + "-plugins/releases/download/tla2tools-2.0-2026-11-28/tla2tools.jar"
URL_LINE = re.compile(r'^(\s*url = ")https://github\.com/kapp667/use4llm(?:-plugins)?/releases/download/tla2tools-2\.0-2026-11-28/tla2tools\.jar(",?)$', re.M)


def archived_url():
    """The url line of tla2tools.jar in build/model.toml and in the generated MODULE.bazel names the archived repository."""
    for path in ("build/model.toml", "MODULE.bazel"):
        s = open(path).read()
        n, hits = URL_LINE.subn(lambda m: m.group(1) + OLD + m.group(2), s)
        if hits != 1:
            sys.exit(f"plant: {hits} url lines of tla2tools in {path}, wanted 1")
        open(path, "w").write(n)


{"archived_url": archived_url}[sys.argv[1]]()
