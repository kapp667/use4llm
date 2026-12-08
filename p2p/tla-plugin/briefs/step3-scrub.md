# Step 3: remove prototype references from the handover's comments

Read `p2p/tla-plugin/briefs/common.md` first.

## Goal

The production plugin is written from the handover only, never from the prototype. Some comments in `p2p/tla-plugin/handover/models/` and `handover/judges/` name prototype scripts (`run-u8.sh`, `run-s5.sh`, ...) or say what "the translator" did. A production agent reading them would look for prototype files. Rewrite those comments so each one states the behavior in USE or TLA+ terms only.

## Do

1. List the lines with:

       grep -rnE 'run-[a-z0-9]+\.sh|translator|by sed|project\.py' p2p/tla-plugin/handover/models p2p/tla-plugin/handover/judges

2. Rewrite each listed comment line in place. Keep what the model or judge checks. Drop the script name and any step that a script did by hand, such as "sets the bound by sed". Where a comment said "the translator refuses", write "the plugin must refuse".
3. Change comments only. Do not change any USE statement, TLA+ definition, cfg line or file name.
4. Keep every file's line endings.

## Check

From `/home/user/w-p2p1`, the grep of step 1 prints nothing. `git diff --stat` shows only comment lines changed: run `git diff -U0 p2p/tla-plugin/handover | grep -E '^[-+][^-+]' | grep -vE '^[-+]\s*(--|\\\*|\(\*)'` and see it print nothing. Do not commit.

## Report

Under 100 words: files changed, both check outputs, and every bug found and not fixed.
