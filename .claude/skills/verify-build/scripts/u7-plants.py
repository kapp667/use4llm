"""Plants of the U7 journeys. Run in the clone: python3 -I u7-plants.py <name> [args].
Each plant edits the exact line of its target and exits 1 when it did not hit exactly the lines it expects."""
import re
import subprocess
import sys

MODEL = "build/model.toml"
X = "4561feb5a5318fe3aaf10ef55a685eb962d9bfdd"


def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True, check=True).stdout.strip()


def sub(path, pattern, repl, count=1):
    s = open(path).read()
    n, hits = re.subn(pattern, repl, s, flags=re.M)
    if hits != count:
        sys.exit(f"plant: {hits} hits of {pattern!r} in {path}, wanted {count}")
    open(path, "w").write(n)


def table_rows_to_x():
    """Control: the table rows hold the blobs that X leaves, as a correct import writes them."""
    for pom in ("use-core/pom.xml", "use-gui/pom.xml"):
        sub(MODEL, rf'^"{re.escape(pom)}" = "[0-9a-f]{{40}}"$', f'"{pom}" = "{git("rev-parse", f"{X}:{pom}")}"')


def bad_blob():
    sub(MODEL, r'^"use-gui/pom\.xml" = "[0-9a-f]{40}"$', '"use-gui/pom.xml" = "zz"')


def mvn_in_intake():
    """A line that runs Maven after the line that picks the commits, in the same run block."""
    sub(".github/workflows/upstream-intake.yml", r'^(\s+)(\S.*upstream-intake\.sh pick .*)$', r"\1\2\n\1./mvnw -B verify")


def edited_pom(kind):
    """Prints the blob of the row's POM with one edit: a comment (mapped) or another artifactId (outside the list)."""
    old = git("show", f"HEAD:{MODEL}")
    row = re.search(r'^"use-core/pom\.xml" = "([0-9a-f]{40})"$', old, re.M).group(1)
    text = subprocess.run(["git", "cat-file", "blob", row], capture_output=True, text=True, check=True).stdout
    if kind == "comment":
        new = re.sub(r"(<project[^>]*>)", r"\1\n  <!-- an upstream comment -->", text, count=1)
    else:
        new, n = re.subn(r"<artifactId>use-core</artifactId>", "<artifactId>use-corex</artifactId>", text, count=1)
        if n != 1:
            sys.exit("plant: no <artifactId>use-core</artifactId> in the POM of the row")
    if new == text:
        sys.exit("plant: the edit changed nothing")
    p = subprocess.run(["git", "hash-object", "-w", "--stdin"], input=new, capture_output=True, text=True, check=True)
    print(p.stdout.strip())


if __name__ == "__main__":
    name = sys.argv[1]
    if name == "edited_pom":
        edited_pom(sys.argv[2])
    else:
        {"table_rows_to_x": table_rows_to_x, "bad_blob": bad_blob, "mvn_in_intake": mvn_in_intake}[name]()
