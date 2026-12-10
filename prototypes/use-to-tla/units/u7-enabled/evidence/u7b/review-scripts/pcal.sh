#!/usr/bin/env bash
# Retranslate the judge's PlusCal with the pinned pcal.trans and diff it with the committed translation.
r=$SCRATCH/u7/review-1
mkdir -p "$r/pcal"; cd "$r/pcal"
cp "$r/out/w/judge/Lock.tla" Lock.tla; cp Lock.tla orig.tla
java -cp "$TLA2TOOLS" pcal.trans -nocfg Lock.tla 2>&1 | tail -2
diff orig.tla Lock.tla
