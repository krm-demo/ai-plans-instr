# shellcheck shell=bash
# Shared by scripts/dashboard-wake-up.sh and scripts/dashboard-go-sleep.sh (sourced, not run). See scripts/README.md.

set -euo pipefail

DASHBOARD_URL="${DASHBOARD_URL:-https://plans-dashboard.krm-demo.org/}"
DASHBOARD_REPO=krm-demo/ai-plans-instr
# the workflows that share the concurrency group plans-dashboard-instance: at most one of them runs at a time
DASHBOARD_WORKFLOWS=(dashboard-wake-up.yml dashboard-go-sleep.yml dashboard-deploy.yml)

say()  { printf '%s\n' "$*"; }
fail() { printf '%s: %s\n' "$(basename "$0")" "$*" >&2; exit 1; }

# The page answers: print what runs (from /info) and return 0; otherwise return 1.
page_up() {
  local info
  info=$(curl -fsS --max-time 10 "${DASHBOARD_URL}info" 2>/dev/null) || return 1
  say "up: $DASHBOARD_URL"
  if command -v jq >/dev/null; then
    jq -r '"  build    \(.build.ref) @ \(.build.sha[0:7]) (\(.build.workflow) #\(.build.runNumber))",
           "  running  \(.runtime.platform) \(.runtime.nodeId) · \(.runtime.nodeType) · \(.runtime.zone)",
           "  up for   \(.uptime)"' <<<"$info"
  fi
}

# gh is installed and logged in (see scripts/README.md)
need_gh() {
  command -v gh >/dev/null || fail "needs the GitHub CLI 'gh': see scripts/README.md (https://cli.github.com/)"
  gh api "repos/$DASHBOARD_REPO" --jq .full_name >/dev/null 2>&1 \
    || fail "gh cannot reach $DASHBOARD_REPO: run 'gh auth login' (see scripts/README.md)"
}

# The id of a run of this workflow that has not finished yet (queued, waiting or in progress); empty if none.
unfinished_run() {
  gh run list -R "$DASHBOARD_REPO" --workflow "$1" --limit 10 --json databaseId,status \
    --jq '[.[] | select(.status != "completed")][0].databaseId // empty' 2>/dev/null || true
}

# Unfinished runs of the other dashboard workflows, one per line: "<workflow> <url>".
other_runs() {
  local wf id
  for wf in "${DASHBOARD_WORKFLOWS[@]}"; do
    [ "$wf" = "$1" ] && continue
    id=$(unfinished_run "$wf")
    [ -n "$id" ] && say "${wf%.yml} https://github.com/$DASHBOARD_REPO/actions/runs/$id"
  done
  return 0
}

# One script at a time on this machine may look for a run of $1 and start one: without it, two scripts started at the
# same moment both see no run under way and both start one. mkdir is atomic (macOS has no flock); a lock left behind
# by a script that died is taken over. Released when the script exits.
lock_dispatch() {
  DASHBOARD_LOCK="${TMPDIR:-/tmp}/${1%.yml}.lock"
  local pid
  for _ in $(seq 1 120); do
    if mkdir "$DASHBOARD_LOCK" 2>/dev/null; then
      echo $$ > "$DASHBOARD_LOCK/pid"
      trap 'unlock_dispatch' EXIT
      return 0
    fi
    pid=$(cat "$DASHBOARD_LOCK/pid" 2>/dev/null || true)
    if [ -n "$pid" ] && ! kill -0 "$pid" 2>/dev/null; then rm -rf "$DASHBOARD_LOCK"; continue; fi
    sleep 1
  done
  fail "another ${1%.yml} script holds $DASHBOARD_LOCK for 2 minutes: remove it if no such script runs"
}
unlock_dispatch() {
  [ -n "${DASHBOARD_LOCK:-}" ] && [ "$(cat "$DASHBOARD_LOCK/pid" 2>/dev/null)" = $$ ] && rm -rf "$DASHBOARD_LOCK"
  DASHBOARD_LOCK=
  return 0
}

# Runs a workflow and watches it to the end; if a run of it is already under way, watches that one instead of
# starting a second one. Returns the exit status of the run.
run_once() {
  local wf=$1 id last others
  lock_dispatch "$wf"
  id=$(unfinished_run "$wf")
  if [ -n "$id" ]; then
    say "${wf%.yml} is already under way: watching it instead of starting another one"
  else
    others=$(other_runs "$wf")
    if [ -n "$others" ]; then
      say "these dashboard workflows run first (they never run at the same time):"
      say "$others" | sed 's/^/  /'
    fi
    # run ids only grow: the new run is the first one above the newest id seen now (no clock of this machine involved)
    last=$(gh run list -R "$DASHBOARD_REPO" --workflow "$wf" --limit 1 --json databaseId --jq '.[0].databaseId // 0')
    gh workflow run "$wf" -R "$DASHBOARD_REPO" --ref main >/dev/null
    say "started ${wf%.yml}"
    for _ in $(seq 1 20); do
      id=$(gh run list -R "$DASHBOARD_REPO" --workflow "$wf" --limit 5 --json databaseId \
             --jq "[.[] | select(.databaseId > $last)] | last.databaseId // empty")
      [ -n "$id" ] && break
      sleep 3
    done
    [ -n "$id" ] || fail "the run of ${wf%.yml} did not show up: see https://github.com/$DASHBOARD_REPO/actions"
  fi
  unlock_dispatch   # the run is visible now: a script started from here on finds it
  say "https://github.com/$DASHBOARD_REPO/actions/runs/$id"
  gh run watch "$id" -R "$DASHBOARD_REPO" --interval 5 --exit-status >/dev/null && say "done: ${wf%.yml}"
}
