#!/usr/bin/env bash
# Check the state of a USE run against the bounds of the properties file it was solved with, a
# check USE's own check cannot make, or print the USE queries that this check needs.
# Usage: ci/oracle/bounds.sh queries <properties file> <model output>
#        ci/oracle/bounds.sh check [--counts] <properties file> <run output> [<model output>]
#   queries:      the "?" lines to run after "mv -validate" with the properties file, one per line
#   check:        one ERROR line per broken bound, sorted, on stdout; exit 1 if it printed any
#   --counts:     check only the class and association count bounds, from the run output's
#                 "info state", and skip every other key without a message (the default run)
#   run output:   holds "info state" and the answers of the queries, each query line "<name>> ?<query>"
#                 and the answer on the line after it
#   model output: holds "info model" of the same model (default: the run output)
# Only the first [section] of the properties file is read. A key that matches no class, association,
# attribute or named object is an ERROR line, never a silent skip.
# Uses awk and sort from PATH.
set -euo pipefail

usage() { sed -n '2,13p' "$0" >&2; exit 2; }

[ "$#" -ge 1 ] || usage
cmd="$1"
shift
counts=0
case "$cmd" in
  queries)
    [ "$#" -eq 2 ] || usage ;;
  check)
    if [ "${1:-}" = --counts ]; then counts=1; shift; fi
    # Reason: usage exits, so A && B || C is the intended test here
    # shellcheck disable=SC2015
    [ "$#" -ge 2 ] && [ "$#" -le 3 ] || usage ;;
  *) usage ;;
esac
for f in "$@"; do
  [ -f "$f" ] || { echo "bounds.sh: no such file: $f" >&2; exit 2; }
done

# Model facts of a USE output, with the tags in keep: "S" for a row of the class and association
# tables of "info state" (S, class|assoc, name, count), "M" for a class or an attribute of
# "info model" (M, class, name, superclasses; M, attr, class, name, type) and "H" when the output
# holds "info model" at all. Table rows are whitespace separated, so this program keeps the default FS.
read -r -d '' EXTRACT_MODEL <<'AWK' || true
{ sub(/\r$/, "") }
/^class +: #objects/ { tbl = "class"; next }
/^association +: #links/ { tbl = "assoc"; next }
tbl != "" && /^total/ { tbl = ""; next }
tbl != "" {
  if (NF >= 3 && $2 == ":" && index(keep, "S")) printf "S\t%s\t%s\t%s\n", tbl, $1, $3
  next
}
/^model / { if (index(keep, "H")) print "H"; next }
/^(abstract )?(class|associationclass) / {
  s = $0; sub(/^abstract /, "", s)
  sup = ""
  p = index(s, "<")
  if (p > 0) { sup = substr(s, p + 1); s = substr(s, 1, p - 1) }
  gsub(/[ \t]/, "", sup)
  split(s, w, " ")
  cls = w[2]
  inattr = 0
  if (index(keep, "M")) printf "M\tclass\t%s\t%s\n", cls, sup
  next
}
/^attributes$/ { inattr = 1; next }
/^[^ \t]/ { inattr = 0 }
inattr && /^[ \t]+[A-Za-z_][A-Za-z0-9_]*[ \t]*:/ {
  s = $0; sub(/^[ \t]+/, "", s)
  a = s; sub(/[ \t]*:.*$/, "", a)
  t = s; sub(/^[^:]*:[ \t]*/, "", t)
  split(t, tw, /[ \t]+/)
  if (index(keep, "M")) printf "M\tattr\t%s\t%s\t%s\t%s\n", cls, a, tw[1], tw[2]
  next
}
AWK

# The keys of the first [section] of a properties file, "P<TAB>key<TAB>value" with the value as
# written after trimming. A line that is neither a key nor a section is "X<TAB>line<TAB>text".
# A "#" line and a blank line are ignored. A file with no section is read whole.
read -r -d '' EXTRACT_PROPS <<'AWK' || true
{ sub(/\r$/, "") }
/^[ \t]*#/ || /^[ \t]*$/ { next }
/^[ \t]*\[/ { nsec++; next }
{ n++; txt[n] = $0; ln[n] = FNR; sec[n] = nsec }
END {
  for (i = 1; i <= n; i++) {
    if (nsec > 0 && sec[i] != 1) continue
    t = txt[i]; gsub(/\t/, " ", t)
    p = index(t, "=")
    if (p == 0) { printf "X\t%d\t%s\n", ln[i], t; continue }
    k = substr(t, 1, p - 1); v = substr(t, p + 1)
    sub(/^[ \t]+/, "", k); sub(/[ \t]+$/, "", k)
    sub(/^[ \t]+/, "", v); sub(/[ \t]+$/, "", v)
    if (k == "") { printf "X\t%d\t%s\n", ln[i], t; continue }
    printf "P\t%s\t%s\n", k, v
  }
}
AWK

# The answers of a run output, "A<TAB>?<query><TAB>answer", where the answer is the line after the
# query line. A query with no line after it has no answer.
read -r -d '' EXTRACT_ANSWERS <<'AWK' || true
{ sub(/\r$/, "") }
match($0, /> \?/) {
  q = substr($0, RSTART + 2)
  pend = ""
  if (!(q in seen)) { seen[q] = 1; pend = q }
  next
}
pend != "" { answer[pend] = $0; pend = ""; next }
END { for (q in answer) printf "A\t%s\t%s\n", q, answer[q] }
AWK

# The judge reads the tagged lines above and either prints each query (mode queries) or prints
# each broken bound (mode check). Each key is classified by the names it matches, never by splitting
# it at "_": a count key matches a class, an association or an attribute of a class that is named.
read -r -d '' JUDGE <<'AWK' || true
BEGIN {
  FS = "\t"
  SORT = "LC_ALL=C sort -u"
  NOANS = "(no answer line)"
  quiet = (mode == "queries")
  cnt_only = (counts == 1)
}

function emit(line) { if (!quiet) print line | SORT }
function bad(k, v, found) { emit("ERROR: bound " k " = " v " broken: found " found) }
function noval(k, q, a) { emit("ERROR: bound " k ": USE gave no value for " substr(q, 2) ": " a) }
function cantval(k, v) { emit("ERROR: bounds.sh: cannot read the value of key " k ": " v) }
function cantkey(k) { emit("ERROR: bounds.sh: cannot read key " k) }

function isint(s) { return s ~ /^-?[0-9]+$/ }
function isnum(s) { return s ~ /^[-+]?([0-9]+(\.[0-9]*)?|\.[0-9]+)([eE][-+]?[0-9]+)?$/ }
function numeq(a, b,   d) { d = a - b; return d < 1e-9 && d > -1e-9 }
function unq(s) {
  if (length(s) >= 2 && substr(s, 1, 1) == "'" && substr(s, length(s), 1) == "'") return substr(s, 2, length(s) - 2)
  return s
}
function is_set(v) { return v ~ /^Set\{.*\}$/ }
# An element USE gives for an undefined value in a collection.
function is_undef(e) { return e == "undefined" || e == "oclUndefined" || e == "null" }
function is_type(t, b) { return t == b || t == "Set(" b ")" || t == "Bag(" b ")" || t == "Sequence(" b ")" || t == "OrderedSet(" b ")" }

# The items of a Set{...} value into arr, trimmed; returns their number.
function setitems(v, arr,   body, n, j, parts, s) {
  body = v; sub(/^Set\{/, "", body); sub(/\}$/, "", body)
  split("", arr)
  if (body ~ /^[ \t]*$/) return 0
  n = split(body, parts, ",")
  for (j = 1; j <= n; j++) { s = parts[j]; sub(/^[ \t]+/, "", s); sub(/[ \t]+$/, "", s); arr[j] = s }
  return n
}

# The value of an answer line "-> value : Type", with aok set; the line is not one otherwise.
function ansval(a,   s) {
  if (a !~ /^-> /) { aok = 0; return "" }
  s = substr(a, 4); sub(/ : [^ ]*$/, "", s)
  aok = 1
  return s
}

# The elements of a collection answer "Bag{...} : Bag(T)" into el, with cok set; returns the count.
function parse_coll(a,   v, body, j) {
  split("", el); ncoll = 0; cok = 0
  v = ansval(a)
  if (!aok || v !~ /^(Bag|Set|Sequence|OrderedSet)\{.*\}$/) { aok = 0; return 0 }
  body = v; sub(/^[A-Za-z]+\{/, "", body); sub(/\}$/, "", body)
  cok = 1
  if (body == "") return 0
  ncoll = split(body, el, ",")
  for (j = 1; j <= ncoll; j++) sub(/^[ \t]+/, "", el[j])
  return ncoll
}

# Whether e is in arr[1..n]: as numbers when num is set, else as text.
function in_list(e, arr, n, num,   j) {
  for (j = 1; j <= n; j++) {
    if (num) { if (isnum(e) && isnum(arr[j]) && numeq(e, arr[j])) return 1 }
    else if (unq(e) == unq(arr[j])) return 1
  }
  return 0
}

function add_attr(c, a, t, derived) {
  if ((c SUBSEP a) in own_type) return
  own_type[c SUBSEP a] = t
  own_list[c] = own_list[c] " " a
  if (!derived) { nd++; dcls[nd] = c; dattr[nd] = a; dtype[nd] = t }
}

# Gives root every attribute of its own and of its superclasses, the nearest declaration first.
function view(root,   qu, qn, qh, c, n, par, i, a, at, na, vis) {
  qn = 1; qu[1] = root; qh = 1
  while (qh <= qn) {
    c = qu[qh]; qh++
    if (c in vis) continue
    vis[c] = 1
    na = split(own_list[c], at, " ")
    for (i = 1; i <= na; i++) {
      a = at[i]
      if (!((root SUBSEP a) in has)) has[root SUBSEP a] = own_type[c SUBSEP a]
    }
    n = split(msup[c], par, ",")
    for (i = 1; i <= n; i++) if (par[i] != "") { qn++; qu[qn] = par[i] }
  }
}

function q_type(o, c) { return "?" o ".oclIsTypeOf(" c ")" }
function q_attr(o, a) { return "?" o "." a }
function q_count(c, a) { return "?" c ".allInstances()->select(o | o." a ".isDefined())->size()" }
function q_collect(c, a) { return "?" c ".allInstances()->collect(o | o." a ")->asBag()" }
function q_size(c, a) { return "?" c ".allInstances()->select(o | o." a ".isDefined())->collect(o | o." a "->size())->asBag()" }

# The answer to a query: in queries mode the query is printed and no answer is read.
function ask(q) {
  if (quiet) { if (!(q in asked)) { asked[q] = 1; print q }; return NOANS }
  if ((q in answer) && answer[q] != "") return answer[q]
  return NOANS
}

function bound_count(k, v, cnt) {
  if (!isint(v)) { cantval(k, v); return }
  if (k ~ /_min$/) { if (cnt + 0 < v + 0) bad(k, v, cnt) }
  else if (v + 0 >= 0 && cnt + 0 > v + 0) bad(k, v, cnt)
}

function attr_count(k, v, c, a,   q, ans, val) {
  q = q_count(c, a); ans = ask(q)
  if (quiet) return
  val = ansval(ans)
  if (!aok || !isint(val)) { noval(k, q, ans); return }
  bound_count(k, v, val)
}

function size_check(k, v, c, a,   q, ans, n, j, e) {
  q = q_size(c, a); ans = ask(q)
  if (quiet) return
  n = parse_coll(ans)
  if (!cok) { noval(k, q, ans); return }
  if (!isint(v)) { cantval(k, v); return }
  for (j = 1; j <= n; j++) {
    e = el[j]
    if (is_undef(e)) continue
    if (!isint(e)) { noval(k, q, ans); return }
    if (k ~ /_minSize$/ && e + 0 < v + 0) bad(k, v, e " in " c "::" a)
    else if (k ~ /_maxSize$/ && v + 0 >= 0 && e + 0 > v + 0) bad(k, v, e " in " c "::" a)
  }
}

# Each named object is an instance of the class it is named under.
function bind_objects(k, v,   n, j, o, q, ans, val) {
  n = setitems(v, bo)
  for (j = 1; j <= n; j++) {
    o = bo[j]; q = q_type(o, k); ans = ask(q)
    if (quiet) continue
    val = ansval(ans)
    if (!aok) {
      if (index(ans, "Undefined variable `" o "'") > 0) bad(k, v, "no object " o)
      else noval(k, q, ans)
    } else if (val == "true") continue
    else if (val == "false") bad(k, v, o " not of type " k)
    else noval(k, q, ans)
  }
}

# A named object's attribute equals the value: as text, or as a number for a Real.
function obj_attr(k, v, o, c, a,   q, ans, val, eq) {
  q = q_attr(o, a); ans = ask(q)
  if (quiet) return
  val = ansval(ans)
  if (!aok) {
    if (index(ans, "Undefined variable `" o "'") > 0) bad(k, v, "no object " o)
    else noval(k, q, ans)
    return
  }
  if (has[c SUBSEP a] == "Real") {
    if (!isnum(v)) { cantval(k, v); return }
    eq = isnum(val) && numeq(val, v)
  } else eq = (unq(val) == unq(v))
  if (!eq) bad(k, v, val)
}

# Every defined value of the attribute over the class's instances is in the set.
function attr_set(k, v, c, a,   q, ans, n, j, e, ni, ty) {
  q = q_collect(c, a); ans = ask(q)
  if (quiet) return
  n = parse_coll(ans)
  if (!cok) { noval(k, q, ans); return }
  ni = setitems(v, ts)
  ty = has[c SUBSEP a]
  for (j = 1; j <= n; j++) {
    e = el[j]
    if (is_undef(e)) continue
    if (!in_list(e, ts, ni, ty == "Real")) bad(k, v, e " in " c "::" a)
  }
}

function global_int(   d, q, ans, n, j, e, where, key) {
  key = imin_set ? "Integer_min" : "Integer_max"
  if (imin_set && !isint(imin)) { cantval("Integer_min", imin); imin_set = 0 }
  if (imax_set && !isint(imax)) { cantval("Integer_max", imax); imax_set = 0 }
  if (!imin_set && !imax_set) return
  if (!have_model) { emit("ERROR: bounds.sh: no info model to find the Integer attributes in the model output"); return }
  for (d = 1; d <= nd; d++) {
    if (!is_type(dtype[d], "Integer")) continue
    q = q_collect(dcls[d], dattr[d]); ans = ask(q)
    if (quiet) continue
    n = parse_coll(ans)
    if (!cok) { noval(key, q, ans); continue }
    where = dcls[d] "::" dattr[d]
    for (j = 1; j <= n; j++) {
      e = el[j]
      if (is_undef(e)) continue
      if (!isint(e)) { noval(key, q, ans); break }
      if (in_list(e, intx, nix, 0)) continue
      if (imin_set && e + 0 < imin + 0) bad("Integer_min", imin, e " in " where)
      else if (imax_set && e + 0 > imax + 0) bad("Integer_max", imax, e " in " where)
    }
  }
}

function global_real(   d, q, ans, n, j, e, where, q2, r, dd, key) {
  if (rmin_set && !isnum(rmin)) { cantval("Real_min", rmin); rmin_set = 0 }
  if (rmax_set && !isnum(rmax)) { cantval("Real_max", rmax); rmax_set = 0 }
  if (rstep_set && (!isnum(rstep) || rstep + 0 <= 0)) { cantval("Real_step", rstep); rstep_set = 0 }
  if (rstep_set && !rmin_set) { cantkey("Real_step"); rstep_set = 0 }
  if (!rmin_set && !rmax_set) return
  key = rmin_set ? "Real_min" : "Real_max"
  if (!have_model) { emit("ERROR: bounds.sh: no info model to find the Real attributes in the model output"); return }
  for (d = 1; d <= nd; d++) {
    if (!is_type(dtype[d], "Real")) continue
    q = q_collect(dcls[d], dattr[d]); ans = ask(q)
    if (quiet) continue
    n = parse_coll(ans)
    if (!cok) { noval(key, q, ans); continue }
    where = dcls[d] "::" dattr[d]
    for (j = 1; j <= n; j++) {
      e = el[j]
      if (is_undef(e)) continue
      if (!isnum(e)) { noval(key, q, ans); break }
      if (in_list(e, realx, nrx, 1)) continue
      if (rmin_set && e + 0 < rmin + 0) { bad("Real_min", rmin, e " in " where); continue }
      if (rmax_set && e + 0 > rmax + 0) { bad("Real_max", rmax, e " in " where); continue }
      if (rstep_set) {
        q2 = (e + 0 - rmin) / rstep
        r = (q2 < 0) ? -int(-q2 + 0.5) : int(q2 + 0.5)
        dd = q2 - r; if (dd < 0) dd = -dd
        if (dd > 1e-9) bad("Real_step", rstep, e " in " where)
      }
    }
  }
}

# The bound of one key, by the names it matches.
function check_key(k, v,   base, found, c, a, o, cs, n, j) {
  if (k == "Integer_min" || k == "Integer_max" || k == "Real_min" || k == "Real_max" || k == "Real_step" || k == "String_min" || k == "String_max") return
  if ((k == "Integer" || k == "Real" || k == "String") && is_set(v)) return
  if (k == "aggregationcyclefreeness" || k == "forbiddensharing") return
  if (v == "active" || v == "inactive" || v == "negate") return
  if (k ~ /_ac$/) { base = k; sub(/_ac$/, "", base); if (base in asc_n) return }

  if (cnt_only) {
    if (k ~ /_(min|max)$/) {
      base = k; sub(/_(min|max)$/, "", base)
      if (base in cls_n) bound_count(k, v, cls_n[base])
      if (base in asc_n) bound_count(k, v, asc_n[base])
    }
    return
  }

  if (is_set(v)) {
    found = 0
    if ((k in cls_n) || (k in mcls)) { found = 1; bind_objects(k, v) }
    for (c in mcls) if (index(k, c "_") == 1) {
      a = substr(k, length(c) + 2)
      if ((c SUBSEP a) in has) { found = 1; attr_set(k, v, c, a) }
    }
    if (!found) cantkey(k)
    return
  }

  if (k ~ /_(min|max)Size$/) {
    base = k; sub(/_(min|max)Size$/, "", base); found = 0
    for (c in mcls) if (index(base, c "_") == 1) {
      a = substr(base, length(c) + 2)
      if ((c SUBSEP a) in has) { found = 1; size_check(k, v, c, a) }
    }
    if (!found) cantkey(k)
    return
  }

  if (k ~ /_(min|max)$/) {
    base = k; sub(/_(min|max)$/, "", base); found = 0
    if (base in cls_n) { found = 1; bound_count(k, v, cls_n[base]) }
    if (base in asc_n) { found = 1; bound_count(k, v, asc_n[base]) }
    for (c in mcls) if (index(base, c "_") == 1) {
      a = substr(base, length(c) + 2)
      if ((c SUBSEP a) in has) { found = 1; attr_count(k, v, c, a) }
    }
    if (!found) cantkey(k)
    return
  }

  found = 0
  for (o in isobj) if (index(k, o "_") == 1) {
    a = substr(k, length(o) + 2)
    n = split(objc[o], cs, " ")
    for (j = 1; j <= n; j++) if ((cs[j] SUBSEP a) in has) { found = 1; obj_attr(k, v, o, cs[j], a) }
  }
  if (!found) cantkey(k)
}

$1 == "S" { if ($2 == "class") cls_n[$3] = $4; else asc_n[$3] = $4; next }
$1 == "M" && $2 == "class" { mcls[$3] = 1; msup[$3] = $4; next }
$1 == "M" && $2 == "attr" { add_attr($3, $4, $5, $6 == "derived"); next }
$1 == "H" { have_model = 1; next }
$1 == "P" { np++; pk[np] = $2; pv[np] = $3; next }
$1 == "X" { emit("ERROR: bounds.sh: cannot read line " $2 ": " $3); next }
$1 == "A" { q = $2; answer[q] = substr($0, length(q) + 4); next }

END {
  for (c in mcls) view(c)

  # Each object named under a class is an instance of it.
  for (i = 1; i <= np; i++) if (is_set(pv[i]) && ((pk[i] in cls_n) || (pk[i] in mcls))) {
    n = setitems(pv[i], it)
    for (j = 1; j <= n; j++) { isobj[it[j]] = 1; objc[it[j]] = objc[it[j]] " " pk[i] }
  }

  for (i = 1; i <= np; i++) {
    k = pk[i]; v = pv[i]
    if (k == "Integer_min") { imin_set = 1; imin = v }
    else if (k == "Integer_max") { imax_set = 1; imax = v }
    else if (k == "Real_min") { rmin_set = 1; rmin = v }
    else if (k == "Real_max") { rmax_set = 1; rmax = v }
    else if (k == "Real_step") { rstep_set = 1; rstep = v }
    else if (k == "Integer" && is_set(v)) nix = setitems(v, intx)
    else if (k == "Real" && is_set(v)) nrx = setitems(v, realx)
  }

  if (!cnt_only) {
    if (imin_set || imax_set) global_int()
    if (rmin_set || rmax_set || rstep_set) global_real()
  }

  for (i = 1; i <= np; i++) check_key(pk[i], pv[i])
  close(SORT)
}
AWK

extract_model() { awk -v keep="$2" "$EXTRACT_MODEL" "$1"; }

case "$cmd" in
  queries)
    props="$1"; model="$2"
    { extract_model "$model" SMH; awk "$EXTRACT_PROPS" "$props"; } | awk -v mode=queries "$JUDGE"
    ;;
  check)
    props="$1"; run="$2"; model="${3:-$2}"
    if [ "$counts" = 1 ]; then
      out="$({ extract_model "$run" S; awk "$EXTRACT_PROPS" "$props"; } | awk -v mode=check -v counts=1 "$JUDGE")"
    else
      out="$({ extract_model "$model" MH; extract_model "$run" S; awk "$EXTRACT_PROPS" "$props"; awk "$EXTRACT_ANSWERS" "$run"; } | awk -v mode=check -v counts=0 "$JUDGE")"
    fi
    if [ -n "$out" ]; then printf '%s\n' "$out"; exit 1; fi
    ;;
esac
