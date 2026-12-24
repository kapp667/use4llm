# Regenerate the CI map

The CI map lists every action and every branch decision of the CI of this repository, and which
decisions a real run reaches. `findings.md` holds the results. This page says how to rebuild each
data file. The committed files were made at `origin/TLA+` 78c82915.

## Before you start

- Install `strace`, `shfmt`, Python 3.11 or later, and `coverage` 7.18 (`pip install --user coverage`).
- Make a worktree of the commit you want to map, outside this repository's checkout.
- Make a work folder named `ci-map`, outside the checkout, and export it:

	```
	export CI_MAP_WORK=<some folder>/ci-map
	mkdir -p "$CI_MAP_WORK"/{use,mv,tla,cross,final}
	```

- Make `$CI_MAP_WORK/<zone>/wt` a link to the worktree for the zones `mv` and `tla`. Their trace
  scripts run from that link.
- Run the commands below from `plugins/docs/ci-map`. `D` is the absolute path of that folder and
  `WT` the absolute path of the worktree.

## Rebuild the zone studies

Each zone writes `closure.txt`, `branches.tsv` and `actions.tsv` into `$CI_MAP_WORK/<zone>/`. The
closure and branch steps parse the sources and take a few seconds. The action steps need traces
of real runs, which take as long as the CI jobs they trace.

1. Build the closures, the scripts that each zone's CI entry points reach:

	```
	python3 zones/use/closure.py "$WT" >"$CI_MAP_WORK/use/closure.txt"
	python3 zones/mv/closure.py "$WT" >"$CI_MAP_WORK/mv/closure.txt"
	python3 zones/tla/closure.py "$WT" >"$CI_MAP_WORK/tla/closure.txt"
	python3 zones/cross/closure.py "$WT" "$CI_MAP_WORK/cross"
	```

2. Build the branch nodes of each zone:

	```
	python3 zones/use/branches.py "$WT" "$CI_MAP_WORK/use/closure.txt" >"$CI_MAP_WORK/use/branches.tsv"
	python3 zones/mv/branches.py "$WT" "$CI_MAP_WORK/mv/closure.txt" zones/mv/drives.tsv >"$CI_MAP_WORK/mv/branches.tsv"
	python3 zones/tla/branches.py "$WT" "$CI_MAP_WORK/tla/closure.txt" >"$CI_MAP_WORK/tla/branches.tsv"
	python3 zones/cross/branches.py "$WT" "$CI_MAP_WORK/cross/closure.txt" "$CI_MAP_WORK/cross/branches.tsv"
	```

3. Trace the runs and build the action rows. Each script prints its usage line.
   - `mv`: `zones/mv/runall.sh` runs every entry point under `zones/mv/trace.sh`, about 20 minutes.
     Then run `zones/mv/actions.py`.
   - `tla`: run each step with `zones/tla/trace-step.sh <name> <command>`, then `zones/tla/actions.py "$CI_MAP_WORK/tla"`.
     `fill-rows.py`, `fill-steps.py` and `tla-ci-steps.py` add the timings from the CI job logs.
   - `use`: trace `ci/skill-checks.sh` under `strace -f`, then run `zones/use/rw_from_strace.py` and `zones/use/make_actions.py`.
   - `cross`: `zones/cross/run-all.sh "$WT" "$CI_MAP_WORK/cross/raw"`, then `zones/cross/actions.py`.

## Rerun the CI jobs under coverage

`cov/run.sh` reruns the jobs of `pr.yml` and `oracle.yml` on the worktree. Every bash process
writes an xtrace with `${BASH_SOURCE}:${LINENO}`, and every Python process runs under coverage.py.

1. Copy `cov/zz-ci-cov.pth` into the `site-packages` folder of the Python that runs the checks.
   The hook reaches scripts started with `python3 -I`, and it acts only while
   `COVERAGE_PROCESS_START` is set. Remove it when you are done.
2. Run the jobs. Measured times at 78c82915 on 4 CPUs: `light` 53 s, `maven` 762 s,
   `use-skills` 369 s, `oracle` 699 s. `tla` was stopped after 924 s, and its full CI job takes
   about 1,225 s.

	```
	bash cov/run.sh "$WT" "$CI_MAP_WORK/cov" light maven use-skills oracle tla
	bash cov/reduce.sh "$CI_MAP_WORK/cov"
	```

`cov/bashenv.sh` sets `PS4` inside each bash process. Bash running as root ignores a `PS4` taken
from the environment, so `env PS4=... bash -x` prints no source line.

## Merge the zones

`merge.py` writes `map.tsv` and `branches.tsv` into `$CI_MAP_WORK/final/` and prints the counts.
It takes about 10 seconds. `gha-if-outcomes.tsv` gives the outcome of each workflow `if:` from
the CI runs 48548153004 and 48555149326.

```
python3 merge.py "$CI_MAP_WORK" "$WT" "$CI_MAP_WORK/cov" >"$CI_MAP_WORK/final/counts.txt"
python3 entry.py "$CI_MAP_WORK/final/map.tsv" >"$CI_MAP_WORK/final/entry-points.tsv"
awk -F'\t' 'NR==1 || ($6=="decision" && $8=="no" && $9=="no")' "$CI_MAP_WORK/final/branches.tsv" | cut -f1-4,10 >"$CI_MAP_WORK/final/never-executed.tsv"
```

Copy the five files into this folder. Replace each local path with `<worktree>`, `<scratch>` or
`<tmpdir>`. Then check that no file names a local folder. This command must print nothing:

```
grep -rnE '/(tmp|home|root)/' plugins/docs/ci-map
```
