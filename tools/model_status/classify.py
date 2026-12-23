"""classify(tool, transcript, timed_out) -> (status, detail): one verdict per run of one tool on one model.

The transcript is the whole output of a USE shell run whose command file ends with the sentinel
`? 'END-OF-RUN'`. The exit status is never read: a plugin that throws ends the shell with status 0 and
skips the remaining commands (issue #284), so a transcript without the sentinel result is a crash.
A detail is one short line without a path, a timing or a clock time, so that it only changes when the
behavior changes.
"""
import re

TOOLS = ("use", "mv", "filmstrip", "tla")
SENTINEL_COMMAND = "? 'END-OF-RUN'"
SENTINEL_RESULT = "-> 'END-OF-RUN' : String"
MAX_DETAIL = 300

PROMPT = re.compile(r"^\S+\.cmd> ")
SHELL_PROMPT = re.compile(r"^(?:\S+\.cmd|use)>")
FILMSTRIP_START = "Transforming model ..."
FRAME = re.compile(r"^\s+at [\w.$<>/]+\(.*\)\s*$")
EXCEPTION = re.compile(r"(?:[A-Za-z_][\w$]*\.)+[A-Z][\w$]*(?:Exception|Error|Throwable)(?::\s.*|\s*$)")
SHELL_ERROR = re.compile(r"^Error: (.*)$")
TOOL_ERROR = re.compile(r"^\d\d:\d\d:\d\d ERROR: (.*)$")
VERDICT = re.compile(r"^\d\d:\d\d:\d\d INFO: ((?:TRIVIALLY_)?(?:UN)?SATISFIABLE)\s*$")
CHECK_SUMMARY = re.compile(
    r"^checked (\d+) (invariants?) in [\d.]+m?s, (\d+) (failures?)(?:, (\d+) (structure violations?))?\.$"
)
TLA_SLICE = re.compile(r"^tla: (slice .*)$")
PATH_PREFIX = re.compile(r"(?<![\w.:])/(?:[^\s/'\"`]+/)+")
TIMING = re.compile(r"\s+in \d+(?:\.\d+)?m?s\b")


def scrub(text):
    """One TSV-safe line: no directory prefix, no timing, no control characters, at most MAX_DETAIL long."""
    text = PATH_PREFIX.sub("", text)
    text = TIMING.sub("", text)
    text = " ".join(text.split())
    return text[:MAX_DETAIL]


def body_lines(transcript):
    """The lines of the run without the USE banner and without the JVM's own `Picked up` notices."""
    return [
        line.rstrip()
        for line in transcript.splitlines()
        if not line.startswith("Picked up ") and not line.startswith("USE version ")
    ]


def has_stack_trace(lines):
    return any(FRAME.match(line) for line in lines) or any("INTERNAL ERROR in Plugin" in line for line in lines)


def is_load_failure(transcript):
    """True when the shell printed something and never reached the command file: the model does not load."""
    lines = [line for line in body_lines(transcript) if line.strip()]
    return bool(lines) and not any(PROMPT.match(line) for line in lines) and not has_stack_trace(lines)


def exception_detail(lines):
    for line in lines:
        if FRAME.match(line):
            continue
        found = EXCEPTION.search(line)
        if found:
            return found.group(0)
    return "stack trace in the output"


def first_error(lines):
    for line in lines:
        found = SHELL_ERROR.match(line) or TOOL_ERROR.match(line)
        if found:
            return found.group(1)
    return None


def last_check_summary(lines):
    """(text, failures) of the last `check` summary, or None. The text drops the timing.

    A structure violation is a failure of the check, so the count includes it. The text keeps it.
    """
    found = None
    for line in lines:
        match = CHECK_SUMMARY.match(line)
        if match:
            count, noun, failures, failure_noun, violations, violation_noun = match.groups()
            text = f"{count} {noun}, {failures} {failure_noun}"
            total = int(failures)
            if violations is not None:
                text += f", {violations} {violation_noun}"
                total += int(violations)
            found = (text, total)
    return found


def is_shell_line(line):
    """True for a prompt, the sentinel command's result or any other line the shell itself prints."""
    text = line.strip()
    return bool(SHELL_PROMPT.match(text)) or text == SENTINEL_RESULT


def filmstrip_verdict(lines):
    """Filmstrip passes only with its own `Done.` line after `Transforming model ...`.

    Without it the run failed, and the detail is the first line the tool printed after that line.
    A run that printed nothing of its own is a crash.
    """
    starts = [i for i, line in enumerate(lines) if line.strip() == FILMSTRIP_START]
    own = [line for line in (lines[starts[-1] + 1:] if starts else []) if line.strip() and not is_shell_line(line)]
    if any(line.strip() == "Done." for line in own):
        return "pass", ""
    if own:
        return "fail", scrub(own[0])
    return "crash", "no Done. line"


def classify(tool, transcript, timed_out):
    if tool not in TOOLS:
        raise ValueError(f"unknown tool {tool!r}, expected one of {', '.join(TOOLS)}")
    if timed_out:
        return "timeout", "timed out"
    lines = body_lines(transcript)
    content = [line for line in lines if line.strip()]
    if not content:
        return "crash", "empty transcript"
    if has_stack_trace(lines):
        return "crash", scrub(exception_detail(lines))
    if is_load_failure(transcript):
        detail = scrub(content[0])
        if tool == "use":
            return "fail", detail
        return "skip", scrub("model does not load: " + detail)

    error = first_error(lines)
    if SENTINEL_RESULT not in (line.strip() for line in lines):
        reached = any(PROMPT.match(line) and SENTINEL_COMMAND in line for line in lines)
        if reached and error is not None:
            # The shell ended on its own and refused the sentinel itself, as `tla` does while constants are unset.
            return "fail", scrub(error)
        return "crash", "END-OF-RUN line missing"
    if error is not None:
        return "fail", scrub(error)

    summary = last_check_summary(lines)
    if tool == "use":
        if summary is None:
            return "crash", "no check summary"
        return ("fail" if summary[1] else "pass"), summary[0]
    if tool == "mv":
        verdicts = [m.group(1) for m in map(VERDICT.match, lines) if m]
        if not verdicts:
            return "crash", "no verdict line"
        verdict = verdicts[-1]
        if verdict.endswith("UNSATISFIABLE"):
            return "pass", verdict
        if summary is None:
            return "crash", f"{verdict}, no check summary"
        # A SAT verdict counts only when USE's own check accepts the state.
        return ("wrong" if summary[1] else "pass"), f"{verdict}, {summary[0]}"
    if tool == "filmstrip":
        return filmstrip_verdict(lines)
    slices = [m.group(1) for m in map(TLA_SLICE.match, lines) if m]
    if not slices:
        return "crash", "no tla: slice line"
    # `tla` writes the spec and never runs TLC, so the pass says so.
    return "pass", scrub("spec generated, TLC not run; " + slices[-1])
