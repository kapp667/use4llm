"""history_entry(previous_tsv, current_tsv, heading) -> str: the entry that one run appends to history.md.

latest.tsv is `path<TAB>tool<TAB>status<TAB>detail`, a header line, then one row per model and tool.
"""
TOOLS = ("use", "mv", "filmstrip", "tla")
# From best to worst. A status that moves to the right got worse.
STATUSES = ("pass", "skip", "fail", "timeout", "crash", "wrong")
TABLE_ORDER = ("pass", "fail", "wrong", "crash", "timeout", "skip")
CAP = 20


def parse(tsv):
    """{(path, tool): status} of a latest.tsv. An empty text is no run."""
    rows = {}
    for line in tsv.splitlines()[1:]:
        if not line.strip():
            continue
        fields = line.split("\t")
        if len(fields) < 3:
            raise ValueError(f"bad row in latest.tsv: {line!r}")
        path, tool, status = fields[:3]
        if tool not in TOOLS:
            raise ValueError(f"unknown tool {tool!r} in latest.tsv")
        if status not in STATUSES:
            raise ValueError(f"unknown status {status!r} in latest.tsv")
        rows[(path, tool)] = status
    return rows


def listing(label, changes):
    if not changes:
        return f"{label}, 0.\n"
    text = "; ".join(f"`{path}` {tool} {old} to {new}" for path, tool, old, new in changes[:CAP])
    if len(changes) > CAP:
        text += f"; and {len(changes) - CAP} more"
    return f"{label}, {len(changes)}: {text}.\n"


def history_entry(previous_tsv, current_tsv, heading):
    previous = parse(previous_tsv)
    current = parse(current_tsv)
    worse, better = [], []
    for key in sorted(set(previous) & set(current)):
        old, new = previous[key], current[key]
        if old == new:
            continue
        change = (key[0], key[1], old, new)
        (worse if STATUSES.index(new) > STATUSES.index(old) else better).append(change)
    previous_paths = {path for path, _ in previous}
    current_paths = {path for path, _ in current}
    new_models = len(current_paths - previous_paths)
    removed_models = len(previous_paths - current_paths)
    if not worse and not better and not new_models and not removed_models:
        return heading + "\nNo status change.\n"

    table = "| tool | " + " | ".join(TABLE_ORDER) + " |\n| --- | " + " | ".join("---" for _ in TABLE_ORDER) + " |\n"
    for tool in TOOLS:
        counts = [sum(1 for (_, t), s in current.items() if t == tool and s == status) for status in TABLE_ORDER]
        table += f"| {tool} | " + " | ".join(str(n) for n in counts) + " |\n"
    return (
        heading + "\n\n" + table + "\n"
        + listing("Now worse", worse)
        + listing("Now better", better)
        + f"New models, {new_models}. Removed models, {removed_models}.\n"
    )
