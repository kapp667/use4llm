#!/usr/bin/env bash
# TLC on the failing-step variant with the tautology NoStuck only, which USE reads as N/A.
cd $SCRATCH/u7/review-1/fail/gen
grep -v '^INVARIANT' UseOps.cfg > ns.cfg; echo 'INVARIANT Inv_Lock_NoStuck' >> ns.cfg
timeout 300 java -cp "$TLA2TOOLS" tlc2.TLC -workers 1 -config ns.cfg UseOps </dev/null 2>&1 | grep -E 'violated|No error|distinct states found'
