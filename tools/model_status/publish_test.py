"""Tests of publish.py, the program that reads and writes the branch model-status.

Each test runs the real program as a subprocess against real git repositories (a bare origin and a checkout of TLA+) and
a small HTTP server on 127.0.0.1 that plays the GitHub issues API and records every request. The program gets an explicit
environment with an empty HOME and no system git config, so no git identity exists for it.
"""
import http.server
import json
import os
import shutil
import subprocess
import sys
import tempfile
import threading
import unittest
import urllib.parse

PUBLISH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "publish.py")
BRANCH = "refs/heads/model-status"
BOT = "github-actions[bot]"
IDENTITY = f"{BOT} <41898283+{BOT}@users.noreply.github.com>"
TITLE = "Models got worse in the nightly model status"
REPO, SERVER_URL, RUN_ID, TOKEN = "owner/name", "https://github.example", "4242", "secret-token"
ISSUES = f"/api/v3/repos/{REPO}/issues"

OLD_HISTORY = b"## 2026-12-01, TLA+ 0000000a, run 1\nNo status change.\r\n"
OLD_TSV = b"path\ttool\tstatus\tdetail\na.use\tuse\tpass\tnot UTF-8 \xff\n"
NEW_TSV = b"path\ttool\tstatus\tdetail\na.use\tuse\tcrash\tboom\n"
WORSE = "Now worse, 1: `a.use` use pass to crash."


def entry(head="1a2b3c4d", worse=WORSE):
    """An entry of history.md as history.py writes it; worse=None is the short form for an unchanged night."""
    heading = f"## 2026-12-20, TLA+ {head}, run 123\n"
    if worse is None:
        return (heading + "No status change.\n").encode()
    return f"{heading}\n{worse}\nNow better, 0.\nNew models, 0. Removed models, 0.\n".encode()


def read(path):
    with open(path, "rb") as f:
        return f.read()


def write(path, data):
    with open(path, "wb") as f:
        f.write(data)


class FakeGitHub(http.server.BaseHTTPRequestHandler):
    """The three calls of the issues API. GET filters on creator and pages as GitHub does."""

    def log_message(self, *args):
        pass

    def reply(self, status, value):
        body = json.dumps(value).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def handle_call(self):
        url = urllib.parse.urlsplit(self.path)
        query = {k: v[0] for k, v in urllib.parse.parse_qs(url.query).items()}
        length = int(self.headers.get("Content-Length") or 0)
        body = json.loads(self.rfile.read(length)) if length else None
        self.server.calls.append((self.command, url.path, query, self.headers.get("Authorization"), body))
        if self.command in self.server.failing:
            self.reply(500, {"message": "Server Error"})
        elif self.command == "POST":
            self.reply(201, {"number": 999})
        else:
            found = [i for i in self.server.issues if query.get("creator") in (None, i["user"]["login"])]
            size, page = int(query.get("per_page", 30)), int(query.get("page", 1))
            self.reply(200, found[(page - 1) * size:page * size])

    do_GET = do_POST = handle_call


def issue(number, title=TITLE, login=BOT, **extra):
    return {"number": number, "title": title, "state": "open", "user": {"login": login}, **extra}


def setUpModule():
    global API
    API = http.server.ThreadingHTTPServer(("127.0.0.1", 0), FakeGitHub)
    threading.Thread(target=API.serve_forever, kwargs={"poll_interval": 0.02}, daemon=True).start()


def tearDownModule():
    API.shutdown()
    API.server_close()


class PublishCase(unittest.TestCase):
    def setUp(self):
        API.calls, API.issues, API.failing = [], [], set()
        root = tempfile.mkdtemp(prefix="pub-test-")
        self.addCleanup(shutil.rmtree, root, ignore_errors=True)
        self.origin, self.checkout, self.out, home, self.output, self.summary = (
            os.path.join(root, n) for n in ("origin.git", "checkout", "runner/out", "home", "output", "summary"))
        os.mkdir(home)
        write(self.output, b"earlier=1\n")
        write(self.summary, b"earlier step\n")
        self.env = {"PATH": os.environ.get("PATH", os.defpath), "HOME": home, "GIT_CONFIG_NOSYSTEM": "1",
                    "BUILD_WORKSPACE_DIRECTORY": self.checkout, "GITHUB_OUTPUT": self.output,
                    "GITHUB_STEP_SUMMARY": self.summary, "GITHUB_SERVER_URL": SERVER_URL, "GITHUB_REPOSITORY": REPO,
                    "GITHUB_API_URL": f"http://127.0.0.1:{API.server_port}/api/v3", "GITHUB_RUN_ID": RUN_ID,
                    "GH_TOKEN": TOKEN}
        self.fixture_env = {**self.env, "GIT_AUTHOR_NAME": "Dev", "GIT_AUTHOR_EMAIL": "dev@example.invalid",
                            "GIT_COMMITTER_NAME": "Dev", "GIT_COMMITTER_EMAIL": "dev@example.invalid"}
        self.git(None, "init", "-q", "--bare", "-b", "TLA+", self.origin)
        self.git(None, "init", "-q", "-b", "TLA+", self.checkout)
        for message in ("first", "second"):
            self.git(self.checkout, "commit", "-q", "--allow-empty", "-m", message)
        self.git(self.checkout, "remote", "add", "origin", self.origin)
        self.git(self.checkout, "push", "-q", "origin", "TLA+")
        self.head = self.git(self.checkout, "rev-parse", "HEAD")

    def git(self, repo, *args, data=None):
        done = subprocess.run(["git", *args], cwd=repo, env=self.fixture_env, input=data, capture_output=True)
        self.assertEqual(done.returncode, 0, f"git {args}: {done.stderr.decode(errors='replace')}")
        return done.stdout.decode(errors="replace").strip()

    def blob(self, commit, name):
        return subprocess.run(["git", "cat-file", "blob", f"{commit}:{name}"], cwd=self.origin, env=self.fixture_env,
                              check=True, capture_output=True).stdout

    def tip(self, ref=BRANCH):
        return self.git(self.origin, "for-each-ref", "--format=%(objectname)", ref)

    def push_branch(self, history=OLD_HISTORY, tsv=OLD_TSV, ref=BRANCH):
        """What an earlier or a concurrent run leaves on origin: a commit of the two files on top of the branch."""
        files = {"history.md": history, "latest.tsv": tsv}
        tree = "".join(f"100644 blob {self.git(self.origin, 'hash-object', '-w', '--stdin', data=data)}\t{name}\n"
                       for name, data in files.items())
        tree = self.git(self.origin, "mktree", data=tree.encode())
        parent = self.tip(ref)
        commit = self.git(self.origin, "commit-tree", tree, "-m", "earlier run", *(["-p", parent] if parent else []))
        self.git(self.origin, "update-ref", ref, commit)
        return commit

    def run_publish(self, command):
        return subprocess.run([sys.executable, PUBLISH, command, "--out", self.out], cwd=self.env["HOME"],
                              env=self.env, capture_output=True, text=True, errors="replace", timeout=60)

    def ok(self, command):
        done = self.run_publish(command)
        self.assertEqual(done.returncode, 0, done.stderr)

    def refused(self, command):
        self.assertTrue(os.path.isfile(PUBLISH), f"{PUBLISH} is missing")  # or python's own error would pass
        done = self.run_publish(command)
        self.assertNotEqual(done.returncode, 0, done.stdout)
        self.assertTrue(done.stderr.strip(), "refused with no message")
        return done.stderr

    def path(self, name):
        return os.path.join(self.out, name)

    def run_models(self, new_entry, tsv=NEW_TSV):
        """What run.py does to the two files of --out."""
        os.makedirs(self.out, exist_ok=True)
        old = read(self.path("history.md")) if os.path.exists(self.path("history.md")) else b""
        write(self.path("history.md"), old + (b"\n" if old else b"") + new_entry)
        write(self.path("latest.tsv"), tsv)

    def night(self, new_entry=None):
        """A branch from an earlier run, then prepare and a new entry, ready to publish."""
        base = self.push_branch()
        self.ok("prepare")
        self.run_models(new_entry or entry())
        return base


class Prepare(PublishCase):
    def test_the_branch_files_come_byte_for_byte_with_their_commit(self):
        # The branch is pushed after the checkout was made, so prepare has to fetch it.
        base = self.push_branch()
        self.ok("prepare")
        self.assertEqual(read(self.path("history.md")), OLD_HISTORY)
        self.assertEqual(read(self.path("latest.tsv")), OLD_TSV)
        self.assertEqual(read(self.path("base")).decode().strip(), base)

    def assert_no_branch(self):
        self.ok("prepare")
        self.assertEqual(os.listdir(self.out), ["base"])
        self.assertEqual(read(self.path("base")), b"")
        self.assertEqual(read(self.output), b"earlier=1\n")

    def test_no_branch_gives_an_empty_base_and_no_files(self):
        self.assert_no_branch()

    def test_another_branch_whose_name_ends_in_model_status_is_not_the_branch(self):
        self.push_branch(ref="refs/heads/claude/model-status")
        self.assert_no_branch()

    def test_a_branch_deleted_on_origin_is_gone_even_if_the_checkout_still_tracks_it(self):
        self.push_branch()
        self.git(self.checkout, "fetch", "-q", "origin")
        self.git(self.origin, "update-ref", "-d", BRANCH)
        self.assert_no_branch()

    def test_an_unreadable_origin_is_an_error_and_not_a_first_run(self):
        self.git(self.checkout, "remote", "set-url", "origin", self.origin + ".missing")
        self.refused("prepare")
        self.assertFalse(os.path.exists(self.path("base")))

    def test_an_unreadable_origin_is_an_error_even_with_the_branch_already_fetched(self):
        self.push_branch()
        self.git(self.checkout, "fetch", "-q", "origin")
        shutil.rmtree(self.origin)
        self.refused("prepare")


class Skip(PublishCase):
    def prepare_with(self, history):
        self.push_branch(history)
        self.ok("prepare")
        return read(self.output), read(self.summary)

    def test_the_last_heading_naming_head_skips(self):
        for length in (8, 40):
            with self.subTest(length=length):
                write(self.output, b"earlier=1\n")
                write(self.summary, b"earlier step\n")
                output, summary = self.prepare_with(OLD_HISTORY + b"\n" + entry(self.head[:length]))
                self.assertEqual(output, b"earlier=1\nskip=true\n")
                self.assertEqual(summary, b"earlier step\nno new commit\n")

    def test_an_older_entry_that_names_head_does_not_skip(self):
        output, summary = self.prepare_with(entry(self.head[:8]) + b"\n" + entry("0000000b"))
        self.assertEqual((output, summary), (b"earlier=1\n", b"earlier step\n"))

    def test_a_history_with_no_heading_is_refused(self):
        self.push_branch(b"No status change.\n")
        self.refused("prepare")
        self.assertEqual(read(self.output), b"earlier=1\n")


class Publish(PublishCase):
    def assert_commit(self, commit, parents):
        self.assertEqual(self.git(self.origin, "rev-list", "--parents", "-n", "1", commit).split()[1:], parents)
        self.assertEqual(self.git(self.origin, "ls-tree", "-r", "--name-only", commit).split(),
                         ["history.md", "latest.tsv"])
        for name in ("history.md", "latest.tsv"):
            self.assertEqual(self.blob(commit, name), read(self.path(name)), name)
        self.assertEqual(self.git(self.origin, "log", "-1", "--format=%B", commit), f"model status at TLA+ {self.head}")
        self.assertEqual(self.git(self.origin, "log", "-1", "--format=%an <%ae>%n%cn <%ce>", commit),
                         f"{IDENTITY}\n{IDENTITY}")

    def test_the_first_run_creates_the_branch_and_the_next_run_skips(self):
        self.ok("prepare")
        first = entry(self.head[:8], "Now worse, 0.")
        self.run_models(first)
        self.ok("publish")
        self.assert_commit(self.tip(), [])
        self.assertEqual(read(self.summary), b"earlier step\n" + first)
        self.assertEqual(API.calls, [])
        shutil.rmtree(self.out)
        self.ok("prepare")
        self.assertEqual(read(self.path("history.md")), first)
        self.assertEqual(read(self.output), b"earlier=1\nskip=true\n")

    def test_a_later_run_adds_one_commit_on_the_base_and_leaves_the_checkout_alone(self):
        base = self.night()
        self.ok("publish")
        self.assert_commit(self.tip(), [base])
        self.assertEqual(self.git(self.checkout, "rev-parse", "HEAD"), self.head)
        self.assertEqual(self.git(self.checkout, "symbolic-ref", "HEAD"), "refs/heads/TLA+")
        self.assertEqual(self.git(self.checkout, "status", "--porcelain", "--untracked-files=all"), "")

    def test_the_bot_identity_wins_over_a_git_config(self):
        for key in ("user", "author", "committer"):
            self.git(self.checkout, "config", f"{key}.name", "Somebody Else")
            self.git(self.checkout, "config", f"{key}.email", "else@example.invalid")
        base = self.night()
        self.ok("publish")
        self.assert_commit(self.tip(), [base])

    def test_the_new_entry_alone_is_added_to_the_step_summary(self):
        self.night()
        self.ok("publish")
        self.assertEqual(read(self.summary), b"earlier step\n" + entry())

    def assert_not_published(self, tip):
        stderr = self.refused("publish")
        self.assertEqual(self.tip(), tip)
        self.assertEqual(read(self.summary), b"earlier step\n")
        self.assertEqual(API.calls, [])
        return stderr

    def test_a_rewritten_history_is_refused(self):
        base = self.night()
        write(self.path("history.md"), read(self.path("history.md")).replace(b"2026-12-01", b"2026-12-02"))
        self.assertIn("history.md", self.assert_not_published(base))

    def test_a_history_that_did_not_grow_is_refused(self):
        base = self.night()
        write(self.path("history.md"), OLD_HISTORY)
        self.assertIn("history.md", self.assert_not_published(base))

    def test_a_push_is_refused_when_the_branch_moved_after_prepare(self):
        self.night()
        other = self.push_branch(OLD_HISTORY + b"\n" + entry("0000000b"))
        self.assertIn("model-status", self.assert_not_published(other))

    def test_a_push_is_refused_when_another_run_created_the_branch_after_a_first_prepare(self):
        self.ok("prepare")
        self.run_models(entry())
        other = self.push_branch()
        self.assertIn("model-status", self.assert_not_published(other))


class Issue(PublishCase):
    def publish(self):
        self.night()
        self.ok("publish")

    def posts(self):
        return [(path, body) for method, path, _, _, body in API.calls if method == "POST"]

    def assert_body(self, body):
        for text in (WORSE, f"{SERVER_URL}/{REPO}/blob/model-status/history.md",
                     f"{SERVER_URL}/{REPO}/actions/runs/{RUN_ID}"):
            self.assertIn(text, body)

    def assert_opened(self):
        [(path, body)] = self.posts()
        self.assertEqual((path, body["title"]), (ISSUES, TITLE))
        self.assert_body(body["body"])

    def assert_commented(self, number):
        [(path, body)] = self.posts()
        self.assertEqual(path, f"{ISSUES}/{number}/comments")
        self.assert_body(body["body"])

    def test_a_worse_model_opens_an_issue(self):
        self.publish()
        self.assertEqual([call[:3] for call in API.calls if call[0] == "GET"],
                         [("GET", ISSUES, {"state": "open", "creator": BOT, "per_page": "100", "page": "1"})])
        self.assertEqual({call[3] for call in API.calls}, {f"Bearer {TOKEN}"})
        self.assert_opened()

    def test_an_open_issue_gets_a_comment_and_no_second_issue(self):
        API.issues = [issue(7)]
        self.publish()
        self.assert_commented(7)

    def test_an_issue_with_another_title_is_not_the_issue(self):
        API.issues = [issue(7, TITLE + " (old)"), issue(8, TITLE.lower())]
        self.publish()
        self.assert_opened()

    def test_an_issue_that_a_person_opened_is_not_the_issue(self):
        API.issues = [issue(7, login="someone")]
        self.publish()
        self.assert_opened()

    def test_a_pull_request_is_not_the_issue(self):
        API.issues = [issue(7, pull_request={"url": "x"})]
        self.publish()
        self.assert_opened()

    def test_the_issue_is_found_on_the_second_page(self):
        API.issues = [issue(n, f"other {n}") for n in range(1, 101)] + [issue(101)]
        self.publish()
        self.assertEqual([c[2]["page"] for c in API.calls if c[0] == "GET"], ["1", "2"])
        self.assert_commented(101)

    def test_no_worse_model_makes_no_api_call_even_when_an_older_entry_had_one(self):
        for new_entry in (entry(worse="Now worse, 0."), entry(worse=None)):
            with self.subTest(new_entry=new_entry):
                self.push_branch(entry("0000000a"))
                self.ok("prepare")
                self.run_models(new_entry)
                self.ok("publish")
                self.assertEqual(API.calls, [])

    def assert_api_failure(self, method):
        API.failing = {method}
        base = self.night()
        self.refused("publish")
        self.assertEqual(self.git(self.origin, "rev-parse", BRANCH + "^"), base)

    def test_a_failed_search_fails_the_run_and_opens_nothing(self):
        self.assert_api_failure("GET")
        self.assertEqual(self.posts(), [])

    def test_a_failed_write_to_the_issue_fails_the_run_and_keeps_the_push(self):
        self.assert_api_failure("POST")


if __name__ == "__main__":
    unittest.main()
