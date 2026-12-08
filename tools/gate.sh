#!/usr/bin/env bash
# The only entry point: tools/gate.sh fast|full|<check>|baseline. Prints one "FAIL <rule> <where>: <why>" line per failure.
# Hooks, pre-commit, pre-push and CI all call this. Exit 1 on any failure.
set -u
cd "$(git rev-parse --show-toplevel)" || exit 1
SRC=${GATE_SRC:-ornithe/src}
AN=${GATE_ANALYSIS:-analysis}
COST_RE='glDraw\w*|glMultiDraw\w*|glDispatch\w*|glBufferStorage|glBufferData|glNamedBufferStorage|glNamedBufferData|new Thread\(|Executors\.'
PROTECTED='docs/RULES.md docs/RULES-ENFORCED.md tools .github .githooks .claude analysis CODEOWNERS'
CHECKS="banned costs protected coverage compile tests oracle ratchet redgreen selftest"

base() { git merge-base HEAD origin/main 2>/dev/null || git merge-base HEAD main 2>/dev/null; }
val() { awk -v k="$2" '$1==k{print $NF}' "$1" 2>/dev/null; }

c_banned() {
  perl tools/banned.pl tools/banned-patterns.txt "$SRC" | while IFS=$'\t' read -r id n files; do
    b=$(val "$AN/banned-baseline.txt" "$id"); b=${b:-0}
    [ "$n" -gt "$b" ] && echo "FAIL $id $files: $n found, baseline $b"
  done
}

c_costs() { # R2/R3: a file with more GPU-pass/buffer/thread sites than baseline must be listed in docs/COSTS.md
  grep -rEc "$COST_RE" --include=*.java "$SRC" | awk -F: '$2>0' | while IFS=: read -r f n; do
    b=$(val "$AN/cost-baseline.txt" "$f"); b=${b:-0}
    [ "$n" -gt "$b" ] && ! grep -qF "$f" docs/COSTS.md && echo "FAIL R2/R3 $f: $n cost sites, baseline $b, not justified in docs/COSTS.md"
  done
}

c_protected() {
  local b; b=$(base) || { echo "FAIL protected -: no merge-base with main"; return; }
  [ -z "${CI:-}" ] && ! git cat-file -e "$b:tools/gate.sh" 2>/dev/null && { echo "gate not on base: bootstrap, protected-paths skipped (CI still requires owner-approved)" >&2; return; }
  [ -n "${OWNER_APPROVED:-}" ] && return
  # shellcheck disable=SC2086
  git diff --name-only "$b" -- $PROTECTED | sed 's/.*/FAIL protected &: protected path changed without owner-approved/'
}

c_coverage() { # every "## Rule N" in RULES.md is named by a row of RULES-ENFORCED.md; every row's check exists
  local f=docs/RULES-ENFORCED.md
  [ -f "$f" ] || { echo "FAIL coverage $f: missing"; return; }
  grep -oE '^## Rule [0-9]+' docs/RULES.md | while read -r _ _ n; do
    grep -qE "^\| .*\| *Rule $n *\|? *$" "$f" || echo "FAIL coverage docs/RULES.md: Rule $n has no row in $f"
  done
  grep -E '^\| *(R|G)[0-9]+ *\|' "$f" | while IFS='|' read -r _ id _ chk _; do
    for c in $(echo "$chk" | tr -d '` ' | tr ',' ' '); do
      case "$c" in reviewer-only|planned:*) ;; *) case " $CHECKS " in *" $c "*) ;; *) echo "FAIL coverage $id: check '$c' does not exist";; esac;; esac
    done
  done
  grep -cE 'planned:' "$f" | sed 's/^/rows with planned (not yet existing) checks: /' >&2
}

gr() { ./gradlew --console=plain -q ${GATE_GRADLE_ARGS:-} "$@" 2>&1 | tail -30 | sed 's/^/  /' >&2; return "${PIPESTATUS[0]}"; }
c_compile() { gr :ornithe:1.8.9:compileJava || echo "FAIL compile ornithe: build failed"; }
c_tests() { gr :ornithe:1.8.9:test || echo "FAIL tests ornithe: tests failed"; }
c_oracle() { gr :ornithe:1.8.9:oracle || echo "FAIL oracle: vanilla oracle tests failed"; }
c_ratchet() { tools/ratchet.sh; }
c_redgreen() { tools/red-green.sh; }
c_selftest() { tools/gate-tests/run.sh; }

# Not yet implemented (named in docs/RULES-ENFORCED.md as planned): spotless, ArchUnit, PIT, coverage, harness, parity.
c_baseline() { # writes baselines; existing keys only move down, new keys only when the file does not exist yet
  mkdir -p "$AN"
  { perl tools/banned.pl tools/banned-patterns.txt "$SRC" | cut -f1,2
  } > "$AN/.b"; { grep -rEc "$COST_RE" --include=*.java "$SRC" | awk -F: '$2>0{print $1" "$2}'; } > "$AN/.c"
  for p in banned-baseline:.b cost-baseline:.c; do
    f=$AN/${p%%:*}.txt; n=$AN/${p##*:}; tr '\t' ' ' < "$n" > "$n.2"
    if [ -f "$f" ]; then awk 'FILENAME==ARGV[1]{o[$1]=$2;next} ($1 in o){print $1, ($2<o[$1]?$2:o[$1])}' "$f" "$n.2" | sort > "$f.new"; else sort "$n.2" > "$f.new"; fi
    mv "$f.new" "$f"; rm -f "$n" "$n.2"
  done
}

run() { local out; out=$("c_$1"); [ -n "$out" ] && { echo "$out"; fails=$((fails + $(echo "$out" | grep -c '^FAIL'))); }; }
fails=0
case "${1:-}" in
  fast) for c in banned costs protected coverage compile; do run $c; done ;;
  full) for c in banned costs protected coverage compile tests oracle ratchet redgreen selftest; do run $c; done ;;
  baseline) c_baseline; exit 0 ;;
  *) case " $CHECKS " in *" ${1:-} "*) run "$1" ;; *) echo "usage: tools/gate.sh fast|full|baseline|$CHECKS" >&2; exit 2 ;; esac ;;
esac
[ "$fails" -eq 0 ] && { echo "gate ${1}: ok" >&2; exit 0; }
echo "gate ${1}: $fails failure(s)" >&2; exit 1
