#!/usr/bin/env bash
# Wakes up the plans dashboard (https://plans-dashboard.krm-demo.org/) through the GitHub workflow dashboard-wake-up.
#
#   scripts/dashboard-wake-up.sh            up already? say so; else run dashboard-wake-up and wait for the page
#   scripts/dashboard-wake-up.sh --status   only tell whether it is up (exit code 1 when it is not)
#   scripts/dashboard-wake-up.sh --deploy   deploy the newest main instead (dashboard-deploy; it wakes it up too)
#
# A run that is already under way is watched, never started twice. Needs curl, and gh for waking (scripts/README.md).

source "$(dirname "$0")/dashboard-lib.sh"

case "${1:-}" in
  --status) page_up || { say "down: $DASHBOARD_URL"; exit 1; } ;;
  --deploy) need_gh; run_once dashboard-deploy.yml; page_up ;;
  "")       page_up && exit 0
            say "down: $DASHBOARD_URL"
            need_gh
            run_once dashboard-wake-up.yml
            page_up || fail "the workflow ended, but the page does not answer" ;;
  -h|--help) sed -n '2,9p' "$0" | sed 's/^# \{0,1\}//' ;;
  *) fail "unknown option $1 (see --help)" ;;
esac
