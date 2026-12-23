"""Publish the nightly model status to the branch model-status of origin.

`publish.py prepare --out DIR` reads the branch before the run. It writes DIR/latest.tsv, DIR/history.md and DIR/base,
the commit the two files came from (empty when the branch does not exist). When the last entry names HEAD, it writes
skip=true to $GITHUB_OUTPUT, so the run is skipped.

`publish.py publish --out DIR` commits the two files on top of that commit and pushes without force. Then it appends
the new entry to $GITHUB_STEP_SUMMARY and reports a model that got worse in an issue.
"""
import argparse
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

BRANCH = "model-status"
ISSUE_TITLE = "Models got worse in the nightly model status"
BOT = "github-actions[bot]"
# The identity is set in the environment of commit-tree, so that no git config of the runner is read.
BOT_EMAIL = "41898283+github-actions[bot]@users.noreply.github.com"
HEADING_HASH = re.compile(r"TLA\+ ([0-9a-f]{8,40})(?![0-9a-f])")
WORSE = re.compile(r"(?m)^Now worse, ([0-9]+): .*$")
SHA = re.compile(r"[0-9a-f]{40}")


def workspace():
    root = os.environ.get("BUILD_WORKSPACE_DIRECTORY")
    if not root:
        sys.exit("publish: run it with `bazel run`, which sets BUILD_WORKSPACE_DIRECTORY")
    return root


def need(name):
    value = os.environ.get(name)
    if not value:
        sys.exit(f"publish: {name} is not set")
    return value


def git(root, *args, **kwargs):
    """The stdout of one git command. A failure ends the run and names the command."""
    done = subprocess.run(["git", *args], cwd=root, capture_output=True, **kwargs)
    if done.returncode != 0:
        sys.exit(f"publish: git {' '.join(args)} failed: {done.stderr.decode(errors='replace').strip()}")
    return done.stdout


def read_bytes(path):
    with open(path, "rb") as f:
        return f.read()


def write_bytes(path, data):
    with open(path, "wb") as f:
        f.write(data)


def append_output(name, data):
    """Appends to the file that the runner names in the variable `name`. Without it, the text goes to stdout."""
    path = os.environ.get(name)
    if path:
        with open(path, "ab") as f:
            f.write(data)
    else:
        sys.stdout.buffer.write(data)
        sys.stdout.flush()


def last_heading(history):
    headings = [line for line in history.decode("utf-8", errors="replace").split("\n") if line.startswith("## ")]
    return headings[-1] if headings else None


def prepare(root, out):
    head = git(root, "rev-parse", "HEAD").decode().strip()
    base_file = os.path.join(out, "base")
    os.makedirs(out, exist_ok=True)
    # ls-remote fails when origin cannot be read. Only an empty answer means that the branch does not exist.
    listed = git(root, "ls-remote", "origin", f"refs/heads/{BRANCH}").decode()
    if not listed.strip():
        write_bytes(base_file, b"")
        for name in ("latest.tsv", "history.md"):
            if os.path.exists(os.path.join(out, name)):
                os.remove(os.path.join(out, name))
        return
    git(root, "fetch", "--no-tags", "--quiet", "origin", f"refs/heads/{BRANCH}")
    base = git(root, "rev-parse", "FETCH_HEAD").decode().strip()
    if not SHA.fullmatch(base):
        sys.exit(f"publish: the fetched {BRANCH} is not a commit: {base!r}")
    latest = git(root, "cat-file", "blob", f"{base}:latest.tsv")
    history = git(root, "cat-file", "blob", f"{base}:history.md")

    heading = last_heading(history)
    match = HEADING_HASH.search(heading) if heading else None
    if not match:
        sys.exit(f"publish: the last heading of history.md on {BRANCH} names no commit: {heading!r}")
    # A run for a commit that the branch already reports has nothing to add.
    if head.startswith(match.group(1)):
        append_output("GITHUB_OUTPUT", b"skip=true\n")
        append_output("GITHUB_STEP_SUMMARY", b"no new commit\n")

    write_bytes(os.path.join(out, "latest.tsv"), latest)
    write_bytes(os.path.join(out, "history.md"), history)
    write_bytes(base_file, (base + "\n").encode())


def find_open_issue(api, repo, token):
    """The number of the open issue with the title, or None. Several matches: the lowest number."""
    found = []
    page = 1
    while True:
        query = urllib.parse.urlencode({"state": "open", "creator": BOT, "per_page": 100, "page": page})
        items = api_call("GET", f"{api}/repos/{repo}/issues?{query}", token)
        found += [
            item for item in items
            if item.get("title") == ISSUE_TITLE and "pull_request" not in item
            and item.get("user", {}).get("login") == BOT
        ]
        if len(items) < 100:
            break
        page += 1
    return min((item["number"] for item in found), default=None)


def api_call(method, url, token, payload=None):
    data = json.dumps(payload).encode() if payload is not None else None
    headers = {
        "Authorization": f"Bearer {token}",
        "Accept": "application/vnd.github+json",
        "User-Agent": "model-status-publish",
    }
    if data is not None:
        headers["Content-Type"] = "application/json"
    request = urllib.request.Request(url, data=data, method=method, headers=headers)
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            return json.loads(response.read() or b"null")
    except urllib.error.HTTPError as e:
        sys.exit(f"publish: {method} {url} failed with HTTP {e.code}")
    except urllib.error.URLError as e:
        sys.exit(f"publish: {method} {url} failed: {e.reason}")


def report_worse(line):
    api = need("GITHUB_API_URL").rstrip("/")
    repo = need("GITHUB_REPOSITORY")
    server = need("GITHUB_SERVER_URL").rstrip("/")
    run_id = need("GITHUB_RUN_ID")
    token = need("GH_TOKEN")
    body = (
        f"{line}\n\n"
        f"History: {server}/{repo}/blob/{BRANCH}/history.md\n"
        f"Run: {server}/{repo}/actions/runs/{run_id}\n"
    )
    number = find_open_issue(api, repo, token)
    if number is None:
        api_call("POST", f"{api}/repos/{repo}/issues", token, {"title": ISSUE_TITLE, "body": body})
    else:
        api_call("POST", f"{api}/repos/{repo}/issues/{number}/comments", token, {"body": body})


def publish(root, out):
    head = git(root, "rev-parse", "HEAD").decode().strip()
    base = read_bytes(os.path.join(out, "base")).decode().strip()
    old = git(root, "cat-file", "blob", f"{base}:history.md") if base else b""
    latest = read_bytes(os.path.join(out, "latest.tsv"))
    new = read_bytes(os.path.join(out, "history.md"))
    if not (new.startswith(old) and len(new) > len(old)):
        sys.exit("publish: history.md does not extend the history on the branch; nothing is pushed")

    env = {
        **os.environ,
        "GIT_AUTHOR_NAME": BOT, "GIT_AUTHOR_EMAIL": BOT_EMAIL,
        "GIT_COMMITTER_NAME": BOT, "GIT_COMMITTER_EMAIL": BOT_EMAIL,
    }
    latest_sha = git(root, "hash-object", "-w", "--no-filters", "--stdin", input=latest).decode().strip()
    history_sha = git(root, "hash-object", "-w", "--no-filters", "--stdin", input=new).decode().strip()
    tree_listing = f"100644 blob {latest_sha}\tlatest.tsv\n100644 blob {history_sha}\thistory.md\n"
    tree = git(root, "mktree", input=tree_listing.encode()).decode().strip()
    parents = ["-p", base] if base else []
    commit = git(root, "commit-tree", tree, *parents, "-m", f"model status at TLA+ {head}", env=env).decode().strip()

    # A plain push: a refusal means the branch moved after prepare, or another run created it.
    if subprocess.run(["git", "push", "origin", f"{commit}:refs/heads/{BRANCH}"], cwd=root).returncode != 0:
        sys.exit(f"publish: the push to {BRANCH} was refused; the branch keeps the commit it has")

    entry = new[len(old):].lstrip(b"\n")
    append_output("GITHUB_STEP_SUMMARY", entry)
    worse = WORSE.search(entry.decode("utf-8", errors="replace"))
    if base and worse and int(worse.group(1)) > 0:
        report_worse(worse.group(0))


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    commands = parser.add_subparsers(dest="command", required=True)
    for name in ("prepare", "publish"):
        commands.add_parser(name).add_argument("--out", required=True, help="folder of the two files and of base")
    args = parser.parse_args(argv)
    root = workspace()
    out = os.path.abspath(args.out)
    if args.command == "prepare":
        prepare(root, out)
    else:
        publish(root, out)


if __name__ == "__main__":
    main()
