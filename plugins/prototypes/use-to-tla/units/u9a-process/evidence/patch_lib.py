#!/usr/bin/env python3
# patch.py <root>: applies the tried U9a change to a copy of the fork, keeping each file's line endings.
import sys, re
J = root + '/use-core/src/main/java/org/tzi/use/'

def patch(path, pairs):
    raw = open(path, 'rb').read().decode('utf-8')
    crlf = '\r\n' in raw
    text = raw.replace('\r\n', '\n')
    for old, new in pairs:
        if callable(old):
            text = old(text)
            continue
        if text.count(old) != 1:
            sys.exit('%s: %d matches for %r' % (path, text.count(old), old[:60]))
        text = text.replace(old, new)
    if crlf:
        text = text.replace('\n', '\r\n')
    open(path, 'wb').write(text.encode('utf-8'))

def before_last_brace(members):
    def f(text):
        i = text.rstrip().rfind('}')
        return text[:i] + members + text[i:]
    return f

