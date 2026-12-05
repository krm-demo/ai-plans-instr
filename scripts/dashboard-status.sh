#!/usr/bin/env bash
# Tells what the plans dashboard (https://plans-dashboard.krm-demo.org/) runs and which URLs it serves, from its
# Spring Boot actuator. Only reads: a sleeping dashboard is not woken (use scripts/dashboard-wake-up.sh).
#
#   scripts/dashboard-status.sh                 build, health and the endpoints, one line each (method, path, purpose)
#   scripts/dashboard-status.sh --raw           the whole /actuator/mappings as JSON (pipe it into jq yourself)
#   scripts/dashboard-status.sh --session <id>  POST /sse-live-page for one SSE session: since when, events sent, the last one
#                                               (the id is in the page's footer, or in the first event of /sse-live-page/events)
#   scripts/dashboard-status.sh --session new   opens an SSE connection for a few seconds, then asks for its status
#
# Exit code 1 when the page does not answer. Needs curl and jq. DASHBOARD_URL=http://localhost:8080/ for a local app.

source "$(dirname "$0")/dashboard-lib.sh"

# What each endpoint is for: the mappings tell the method, the path and the media type, not the purpose.
# Keys are "METHOD path" where one path has several methods, else the path alone.
# Keep in step with SseLivePageController and application.yml (management.endpoints.web.exposure).
HELP='{
  "/":                         "a redirect to /sse-live-page (with the query)",
  "GET /sse-live-page":        "the live page; ?range=hour|day|week|month picks the range, #main|#scale|#timeline|#chart the view",
  "POST /sse-live-page":       "the status of one SSE session as JSON: session=<id> (query or form); 400 without it, 404 unknown",
  "/sse-live-page/events":     "Server-Sent Events of the page: a snapshot first, then clock, execution and summary events",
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
    say "endpoints (from ${DASHBOARD_URL%/}/actuator/mappings):"
    # One line per method and path. In /actuator/mappings of a WebFlux app every mapping sits under
    # .contexts[].mappings.dispatcherHandlers.webHandler[]:
    #   - a controller method has details.requestMappingConditions: patterns (the paths), methods (empty: any method,
    #     shown as GET), produces (media types; the actuator's own application/vnd.* ones are left out);
    #   - a static-file handler has no details, only a predicate such as "/**".
    # Order: the page's own endpoints first, then the static files, then the actuator; within each, by path and method.
    # The last line pads method and path to fixed widths (5 and 26 characters, at least one space) to make columns.
    get /actuator/mappings | jq -r --argjson help "$HELP" '
      [ .contexts[].mappings.dispatcherHandlers.webHandler[]
        | (.details.requestMappingConditions // {}) as $c
        | ($c.patterns[0]? // (.predicate | select(startswith("/")))) as $path   # static files: only a predicate
        | select($path != null)
        | ($c.methods // [] | if length == 0 then "GET" else join(",") end) as $method
        | { method: $method, path: $path,
            type: ($c.produces // [] | map(.mediaType) | map(select(startswith("application/vnd.") | not)) | first // ""),
            help: ($help["\($method) \($path)"] // $help[$path]
                   // "(no description: add it to HELP in scripts/dashboard-status.sh)") } ]
      | sort_by((.path | startswith("/actuator")), (.path | startswith("/**") or startswith("/webjars")), .path, .method)
      | .[] | "  \(.method | . + " " * ([5 - length, 1] | max))\(.path | . + " " * ([26 - length, 1] | max))\(.help)\(if .type != "" then "  [\(.type)]" else "" end)"'
    ;;
  --raw)  get /actuator/mappings ;;
  --session)
    command -v jq >/dev/null || fail "needs jq: https://jqlang.org/ (brew install jq)"
    id=${2:-}
    [ -n "$id" ] || fail "--session needs an id (the page's footer shows it), or 'new'"
    if [ "$id" = new ]; then
      # A short SSE connection: its first event (the snapshot) names the session, in a line such as
      #   data:{"clock":…,"session":"3f2c…"}
      # -N: no output buffering, events pass through as they come. --max-time 4 ends the connection (an SSE stream
      # never ends by itself); curl then exits with 28 (timeout), which is expected, hence `|| true`. sed prints only
      # the session id of a matching data: line. When the connection ends the server closes the session, so the status
      # below shows it closed ("open": false, "closedBy": "cancel").
      id=$(curl -sN --max-time 4 "${DASHBOARD_URL%/}/sse-live-page/events" 2>/dev/null \
             | sed -n 's/^data:.*"session":"\([0-9a-f-]*\)".*/\1/p' | head -1) || true
      [ -n "$id" ] || fail "no SSE session: is the dashboard up? (scripts/dashboard-wake-up.sh --status)"
      say "a new SSE session for 4 seconds: $id"
    fi
    curl -sS --max-time 10 -X POST "${DASHBOARD_URL%/}/sse-live-page" --data-urlencode "session=$id" \
      | jq '.session // .' ;;
  -h|--help) sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//' ;;
  *) fail "unknown option $1 (see --help)" ;;
esac
