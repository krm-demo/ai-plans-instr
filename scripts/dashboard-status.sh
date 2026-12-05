#!/usr/bin/env bash
# Tells what the plans dashboard (https://plans-dashboard.krm-demo.org/) runs and which URLs it serves, from its
# Spring Boot actuator. Only reads: a sleeping dashboard is not woken (use scripts/dashboard-wake-up.sh).
#
#   scripts/dashboard-status.sh            build, health and the endpoints, one line each with what it is for
#   scripts/dashboard-status.sh --raw      the whole /actuator/mappings as JSON (pipe it into jq yourself)
#
# Exit code 1 when the page does not answer. Needs curl and jq. DASHBOARD_URL=http://localhost:8080/ for a local app.

source "$(dirname "$0")/dashboard-lib.sh"

# What each path is for: the mappings tell the method, the path and the media type, not the purpose.
# Keep in step with DashboardController and application.yml (management.endpoints.web.exposure).
HELP='{
  "/":                         "the live page; ?range=hour|day|week|month picks the range, #main|#scale|#timeline|#chart the view",
  "/events":                   "Server-Sent Events of the page: a snapshot first, then clock, execution and summary events",
  "/info":                     "build-info and runtime-info of the app, uptime, SSE clients, links (the footer of the page)",
  "/actuator":                 "the links to the actuator endpoints below",
  "/actuator/health":          "UP or DOWN (liveness, readiness)",
  "/actuator/health/{*path}":  "one group of the health: /actuator/health/liveness or /actuator/health/readiness",
  "/actuator/info":            "build (from the jar), java, os",
  "/actuator/mappings":        "every URL the app serves: what this script lists",
  "/**":                       "static files: /sse-live-page.css, /sse-live-page.js",
  "/webjars/**":               "webjars (none packaged)"
}'

get() { curl -fsS --max-time 10 "${DASHBOARD_URL%/}$1"; }

case "${1:-}" in
  "")
    command -v jq >/dev/null || fail "needs jq: https://jqlang.org/ (brew install jq)"
    page_up || { say "down: $DASHBOARD_URL (wake it up with scripts/dashboard-wake-up.sh)"; exit 1; }
    health=$(get /actuator/health 2>/dev/null | jq -r '.status') \
      || fail "no /actuator on this build: it is older than the actuator (deploy the newest main)"
    say "  health   $health"
    say ""
    say "endpoints (GET; from ${DASHBOARD_URL%/}/actuator/mappings):"
    get /actuator/mappings | jq -r --argjson help "$HELP" '
      [ .contexts[].mappings.dispatcherHandlers.webHandler[]
        | (.details.requestMappingConditions // {}) as $c
        | ($c.patterns[0]? // (.predicate | select(startswith("/")))) as $path   # static files: only a predicate
        | select($path != null)
        | { path: $path,
            type: ($c.produces // [] | map(.mediaType) | map(select(startswith("application/vnd.") | not)) | first // ""),
            help: ($help[$path] // "(no description: add it to HELP in scripts/dashboard-status.sh)") } ]
      | sort_by((.path | startswith("/actuator")), (.path | startswith("/**") or startswith("/webjars")), .path)
      | .[] | "  \(.path | . + " " * ([26 - length, 1] | max))\(.help)\(if .type != "" then "  [\(.type)]" else "" end)"'
    ;;
  --raw)  get /actuator/mappings ;;
  -h|--help) sed -n '2,9p' "$0" | sed 's/^# \{0,1\}//' ;;
  *) fail "unknown option $1 (see --help)" ;;
esac
