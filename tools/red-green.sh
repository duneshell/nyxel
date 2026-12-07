#!/usr/bin/env bash
# Every commit "fix(...)" on the branch must ship a test file whose tests FAIL on the parent (with only that
# commit's test files applied) and PASS on the commit. RG_TEST_CMD (used by the gate self-test) replaces
# the Gradle call; it receives the test class names as arguments.
set -u
cd "$(git rev-parse --show-toplevel)" || exit 1
B=$(git merge-base HEAD origin/main 2>/dev/null || git merge-base HEAD main 2>/dev/null)
[ -z "$B" ] && { echo "FAIL red-green -: no merge-base with main"; exit 0; }
run() { # dir, classes...
  local d=$1; shift
  if [ -n "${RG_TEST_CMD:-}" ]; then (cd "$d" && $RG_TEST_CMD "$@") >/dev/null 2>&1
  else (cd "$d" && ./gradlew --console=plain -q ${GATE_GRADLE_ARGS:-} :ornithe:1.8.9:test $(for c in "$@"; do echo --tests "*$c"; done)) >/dev/null 2>&1; fi
}
W=$(mktemp -d); trap 'git worktree remove --force "$W/p" 2>/dev/null; git worktree remove --force "$W/c" 2>/dev/null; rm -rf "$W"' EXIT
for c in $(git rev-list --reverse "$B..HEAD"); do
  git log -1 --format=%s "$c" | grep -q '^fix(' || continue
  files=$(git diff-tree --no-commit-id --name-only -r "$c" | grep -E '/src/test/.*\.java$')
  s=$(git log -1 --format='%h %s' "$c")
  [ -z "$files" ] && { echo "FAIL red-green $s: fix commit has no test file"; continue; }
  cls=$(echo "$files" | xargs -n1 basename | sed 's/\.java$//')
  git worktree add -q --detach "$W/p" "$c^" && git worktree add -q --detach "$W/c" "$c" || { echo "FAIL red-green $s: worktree"; continue; }
  for f in $files; do mkdir -p "$W/p/$(dirname "$f")"; git show "$c:$f" > "$W/p/$f"; done
  # shellcheck disable=SC2086
  run "$W/p" $cls && echo "FAIL red-green $s: tests pass on the parent (they prove nothing)"
  # shellcheck disable=SC2086
  run "$W/c" $cls || echo "FAIL red-green $s: tests fail on the commit"
  git worktree remove --force "$W/p"; git worktree remove --force "$W/c"
done
exit 0
