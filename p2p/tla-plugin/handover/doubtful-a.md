# Doubtful judges in scope a

- `u5/MapAttr.tla`: keep. TLC compares its maps as function values, so any `put` that gives the same function passes, and its expected values are USE's `put`, `get` and `keys` rules, which USE's own check of `models/a/map.use` confirms. The check pinned to the translator's text form is the `grep` in the prototype's U5 run script, and that script stays behind.
