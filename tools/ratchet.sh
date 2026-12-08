#!/usr/bin/env bash
# Nothing may get worse. Compares the tree with analysis/ratchet.txt and with the merge-base on main.
# `tools/ratchet.sh --update` rewrites ratchet.txt, and only in the improving direction.
set -u
cd "$(git rev-parse --show-toplevel)" || exit 1
SRC=${GATE_SRC:-ornithe/src}; AN=${GATE_ANALYSIS:-analysis}; RT=$AN/ratchet.txt
B=$(git merge-base HEAD origin/main 2>/dev/null || git merge-base HEAD main 2>/dev/null)
val() { awk -v k="$2" '$1==k{print $2}' "$1" 2>/dev/null; }
cnt() { grep -rEho "$1" "${@:2}" 2>/dev/null | wc -l; }
tests=$(cnt '@(Test|Property|ParameterizedTest|RepeatedTest)\b' "$SRC/test")
supp=$(cnt '@SuppressWarnings|@SuppressFBWarnings|NOSONAR|@Disabled|\bassume(True|False|That|NotNull)\b' "$SRC")
unst=0
for f in docs/SODIUM-LESSONS.md docs/FIX-LIST.md; do
  [ -f "$f" ] && unst=$((unst + $(grep -E '^\| *(P[0-9]|PR\.|[0-9]+\.[0-9]+)' "$f" | grep -vcE '\| *(checked|fixed|not applicable)[^|]*\| *$')))
done
if [ "${1:-}" = "--update" ]; then
  mkdir -p "$AN"; o_t=$(val "$RT" tests); o_s=$(val "$RT" suppress); o_u=$(val "$RT" unstatused)
  mx() { [ -n "$2" ] && [ "$2" -gt "$1" ] && echo "$2" || echo "$1"; }; mn() { [ -n "$2" ] && [ "$2" -lt "$1" ] && echo "$2" || echo "$1"; }
  printf 'tests %s\nsuppress %s\nunstatused %s\n' "$(mx "$tests" "$o_t")" "$(mn "$supp" "$o_s")" "$(mn "$unst" "$o_u")" > "$RT"; exit 0
fi
[ -f "$RT" ] || { echo "FAIL ratchet $RT: missing"; exit 0; }
[ "$tests" -lt "$(val "$RT" tests)" ] && echo "FAIL ratchet tests: $tests test methods, baseline $(val "$RT" tests)"
[ "$supp" -gt "$(val "$RT" suppress)" ] && echo "FAIL ratchet suppress: $supp suppressions/@Disabled/assume, baseline $(val "$RT" suppress)"
rows() { grep -E '^\| *(P[0-9]|PR\.|[0-9]+\.[0-9]+)' | awk -F'|' -v want="$1" '{id=$2; gsub(/[ \t]|✔/,"",id); st=($NF ~ /^ *$/ ? $(NF-1) : $NF); s=(st ~ /^ *(checked|fixed|not applicable)/); if (want=="all" || (want=="open" && !s)) print id}' | sort -u; }
for f in docs/SODIUM-LESSONS.md docs/FIX-LIST.md; do # R8: a row that exists on main may only gain a status, never lose it; new rows are allowed
  [ -f "$f" ] && [ -n "$B" ] && git cat-file -e "$B:$f" 2>/dev/null || continue
  comm -12 <(rows open < "$f") <(git show "$B:$f" | rows all) | comm -23 - <(git show "$B:$f" | rows open) | sed "s|^|FAIL ratchet R8 $f: row lost its status: |"
done
[ -z "$B" ] && { echo "FAIL ratchet -: no merge-base with main"; exit 0; }
if git cat-file -e "$B:$RT" 2>/dev/null; then
  bt=$(git show "$B:$RT"); g() { echo "$bt" | awk -v k="$1" '$1==k{print $2}'; }
  [ "$(val "$RT" tests)" -lt "$(g tests)" ] && echo "FAIL ratchet $RT: tests baseline lowered"
  [ "$(val "$RT" suppress)" -gt "$(g suppress)" ] && echo "FAIL ratchet $RT: suppress baseline raised"
fi
for f in banned-baseline cost-baseline; do # baselines may only shrink; new keys are not allowed
  git cat-file -e "$B:$AN/$f.txt" 2>/dev/null || continue
  git show "$B:$AN/$f.txt" > "${TMPDIR:-/tmp}/rb.$$"
  awk -v F="$AN/$f.txt" 'FILENAME==ARGV[1]{o[$1]=$2;next} !($1 in o){print "FAIL ratchet " F ": new entry " $1; next} $2>o[$1]{print "FAIL ratchet " F ": " $1 " raised " o[$1] " -> " $2}' "${TMPDIR:-/tmp}/rb.$$" "$AN/$f.txt"
  rm -f "${TMPDIR:-/tmp}/rb.$$"
done
git diff --name-only --diff-filter=M "$B" -- "$SRC/test" | while read -r t; do # per changed test file: assertions may not drop
  a=$(git show "$B:$t" | grep -o 'assert' | wc -l); n=$(grep -o 'assert' "$t" | wc -l)
  [ "$n" -lt "$a" ] && echo "FAIL ratchet $t: assertions $a -> $n"
done
exit 0
