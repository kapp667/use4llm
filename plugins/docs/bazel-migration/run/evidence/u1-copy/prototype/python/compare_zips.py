"""W1c probe: compare release zips, and the use-gui.jar inside them, entry by entry (name, size, CRC)."""
import io, sys, zipfile
from collections import Counter

def entries(zf):
    return {i.filename: (i.file_size, i.CRC) for i in zf.infolist() if not i.filename.endswith('/')}

def gui(zf):
    name = next(n for n in zf.namelist() if n.endswith('lib/use-gui.jar'))
    return zipfile.ZipFile(io.BytesIO(zf.read(name)))

def ext(n):
    b = n.rsplit('/', 1)[-1]
    return b.rsplit('.', 1)[-1] if '.' in b else '(none)'

def diff(label, a, b, an, bn):
    only_a = sorted(set(a) - set(b)); only_b = sorted(set(b) - set(a))
    changed = sorted(n for n in set(a) & set(b) if a[n] != b[n])
    print(f"== {label}: {an}={len(a)} {bn}={len(b)} only-{an}={len(only_a)} only-{bn}={len(only_b)} changed={len(changed)}")
    for title, names in ((f"only {an}", only_a), (f"only {bn}", only_b), ("changed", changed)):
        if not names: continue
        top = Counter(n.split('/')[0] if '/' in n else ext(n) for n in names).most_common(8)
        print(f"  {title} by top dir/ext: {top}")
        for n in names[:12]: print(f"    {n} {a.get(n)} {b.get(n)}")

za, zb = zipfile.ZipFile(sys.argv[1]), zipfile.ZipFile(sys.argv[2])
an, bn = sys.argv[3], sys.argv[4]
diff("zip entries", entries(za), entries(zb), an, bn)
diff("use-gui.jar entries", entries(gui(za)), entries(gui(zb)), an, bn)
