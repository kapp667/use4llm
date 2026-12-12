#!/usr/bin/env bash
# Shows what a test sees at the root of its sandbox, and whether the local JDK starts there.
echo "root: $(ls / | tr '\n' ' ')"
java -version 2>&1 | head -1
echo "java exit ${PIPESTATUS[0]}"
