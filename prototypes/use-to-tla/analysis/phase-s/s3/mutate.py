"""Patch a copy of the translator source: replace the text OLD by NEW, or exit 1 if OLD is absent."""
import sys

path, old, new = sys.argv[1:4]
src = open(path).read()
if old not in src:
    sys.exit("the mutant does not apply")
open(path, "w").write(src.replace(old, new))
