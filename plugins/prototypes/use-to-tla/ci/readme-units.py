#!/usr/bin/env python3
"""Check that the root README.md mentions every unit folder of the USE to TLA+ prototype.

Usage: python3 -I readme-units.py [readme]   (default: README.md at the repository root)

A unit counts as mentioned when the README holds `units/<folder>/`. Prints each folder under
prototypes/use-to-tla/units/ that the README does not mention and exits 1, or exits 0.
"""
import os, sys

here = os.path.dirname(os.path.abspath(__file__))
units = os.path.join(here, "..", "units")
readme = sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, "..", "..", "..", "README.md")
with open(readme, encoding="utf-8") as f:
    text = f.read()
missing = sorted(d for d in os.listdir(units)
                 if os.path.isdir(os.path.join(units, d)) and f"units/{d}/" not in text)
for d in missing:
    print(f"README.md does not mention units/{d}/")
sys.exit(1 if missing else 0)
