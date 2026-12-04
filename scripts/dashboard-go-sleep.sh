#!/usr/bin/env bash
# Puts the plans dashboard to sleep: stops its EC2 instance through the GitHub workflow dashboard-go-sleep.
#
#   scripts/dashboard-go-sleep.sh            run dashboard-go-sleep and wait until the instance is stopped
#
# An instance that is already stopped stays as it is, and a run that is already under way is watched, never started
# twice. The stack, the address and the deployed jar stay; dashboard-wake-up brings it back.
# The instance also goes to sleep by itself after an hour with no page open. Needs gh (see scripts/README.md).

source "$(dirname "$0")/dashboard-lib.sh"

case "${1:-}" in
  "")       need_gh
            page_up >/dev/null || say "the page does not answer already; making sure the instance is stopped"
            run_once dashboard-go-sleep.yml ;;
  -h|--help) sed -n '2,8p' "$0" | sed 's/^# \{0,1\}//' ;;
  *) fail "unknown option $1 (see --help)" ;;
esac
