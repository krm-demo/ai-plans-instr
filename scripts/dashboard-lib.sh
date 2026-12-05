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

# gh is installed and logged in (see scripts/README.md). It asks GitHub for the repository rather than running
# `gh auth status`: that one also fails for a token that works fine but lacks some scope, and it says nothing about
# whether this repository is reachable.
need_gh() {
  command -v gh >/dev/null || fail "needs the GitHub CLI 'gh': see scripts/README.md (https://cli.github.com/)"
  gh api "repos/$DASHBOARD_REPO" --jq .full_name >/dev/null 2>&1 \
    || fail "gh cannot reach $DASHBOARD_REPO: run 'gh auth login' (see scripts/README.md)"
}

# The id of a run of this workflow that has not finished yet (queued, waiting or in progress); empty if none.
# `|| true`: an error of gh here (network) counts as "none"; need_gh has already checked that gh works.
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

# A lock around "is a run under way? no: start one" (run_once), one per workflow ($1), for the scripts on this machine.
#
# Why: GitHub shows a new run only a few seconds after `gh workflow run`. Two scripts started at the same moment would
# both look, both see no run, and both start one. With the lock, the second one waits until the first has started its
# run and sees it; then it watches that run instead of starting another (scripts/README.md, check 4).
#
# How: the lock is a directory, $TMPDIR/<workflow>.lock. `mkdir` either creates it or fails because it exists, in one
# step of the file system, so of two scripts exactly one gets it. (`flock` would do too, but macOS has none.) The
# holder writes its process id into the directory, so that
#   - a script that waits can tell a holder that died (killed, laptop closed) from one that is still busy:
#     `kill -0 <pid>` sends no signal, it only asks whether that process exists; a lock of a dead holder is removed
#     and taken over at once;
#   - unlock_dispatch removes only its own lock, never one taken over by another script meanwhile.
# The `trap ... EXIT` releases the lock however the script ends (fail, Ctrl-C, an error under `set -e`).
# The lock protects this machine only: scripts on two machines, or a click in the browser, are kept apart by GitHub
# itself (the concurrency group above) and by the "already under way" check.
lock_dispatch() {
  DASHBOARD_LOCK="${TMPDIR:-/tmp}/${1%.yml}.lock"
  local pid
  for _ in $(seq 1 120); do                                   # wait up to 2 minutes, checking once a second
    if mkdir "$DASHBOARD_LOCK" 2>/dev/null; then              # got it
      echo $$ > "$DASHBOARD_LOCK/pid"                         # $$ is the id of this script's process
      trap 'unlock_dispatch' EXIT
      return 0
    fi
    # held by another script: still alive? (an empty pid: the holder is between mkdir and echo, so just wait)
    pid=$(cat "$DASHBOARD_LOCK/pid" 2>/dev/null || true)
    if [ -n "$pid" ] && ! kill -0 "$pid" 2>/dev/null; then rm -rf "$DASHBOARD_LOCK"; continue; fi
    sleep 1
  done
  fail "another ${1%.yml} script holds $DASHBOARD_LOCK for 2 minutes: remove it if no such script runs"
}
# Releases the lock if this script holds it; does nothing otherwise, so calling it twice (run_once, then the trap) is fine.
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
    # Which run did we start? `gh workflow run` does not say. Run ids only grow, so: remember the newest id of this
    # workflow before starting, then wait (up to a minute) for a run with a bigger id. This needs no clock, so a wrong
    # time on this machine cannot mix up the runs. `last` of the jq list: list is newest first, so the oldest new one.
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
  # The run is visible on GitHub now, so a script started from here on finds it under way: the lock is not needed for
  # the long watch below, and holding it would only make the next script wait.
  unlock_dispatch
  say "https://github.com/$DASHBOARD_REPO/actions/runs/$id"
  gh run watch "$id" -R "$DASHBOARD_REPO" --interval 5 --exit-status >/dev/null && say "done: ${wf%.yml}"
}
