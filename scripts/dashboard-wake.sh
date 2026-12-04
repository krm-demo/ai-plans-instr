#!/usr/bin/env bash
# Makes sure the plans dashboard (https://plans-dashboard.krm-demo.org/) is up, and wakes it when it sleeps.
#
#   scripts/dashboard-wake.sh            check the page; if it does not answer, wake it (with aws if it can, else gh)
#   scripts/dashboard-wake.sh --gh       wake it through the GitHub workflow dashboard-wake, and watch the run
#   scripts/dashboard-wake.sh --aws      wake it with the aws CLI (a profile for account 560574854768)
#   scripts/dashboard-wake.sh --deploy   deploy the newest main instead (workflow dashboard-deploy), and watch it
#   scripts/dashboard-wake.sh --status   only tell whether it is up; exit code 1 when it is not
#
# The instance stops itself after an hour with no page open (alarm plans-dashboard-idle-stop); the sse-app and Caddy
# start by themselves when it starts. Needs curl; gh (logged in) for --gh and --deploy; aws for --aws.
# Environment: AWS_PROFILE (for --aws), DASHBOARD_URL (default below).

set -euo pipefail

URL="${DASHBOARD_URL:-https://plans-dashboard.krm-demo.org/}"
REPO=krm-demo/ai-plans-instr
ACCOUNT=560574854768
REGION=us-east-1
STACK=plans-dashboard

say()  { printf '%s\n' "$*"; }
fail() { printf 'dashboard-wake: %s\n' "$*" >&2; exit 1; }

# the page answers: print what runs (from /info) and return 0
is_up() {
  local info
  info=$(curl -fsS --max-time 10 "${URL}info" 2>/dev/null) || return 1
  if command -v jq >/dev/null; then
    say "up: $URL"
    jq -r '"  build   \(.build.ref) @ \(.build.sha[0:7]) (\(.build.workflow) #\(.build.runNumber))",
           "  running \(.runtime.platform) \(.runtime.nodeId) · \(.runtime.nodeType) · \(.runtime.zone)",
           "  up for  \(.uptime)"' <<<"$info"
  else
    say "up: $URL"
  fi
}

# wait until the page answers (at most ~5 min)
wait_up() {
  local i
  for i in $(seq 1 60); do
    is_up && return 0
    printf '.'; sleep 5
  done
  echo; fail "$URL still does not answer"
}

wake_aws() {
  command -v aws >/dev/null || fail "no aws CLI; try --gh"
  local account
  account=$(aws sts get-caller-identity --query Account --output text 2>/dev/null) \
    || fail "aws is not logged in (set AWS_PROFILE to a profile of account $ACCOUNT); try --gh"
  [ "$account" = "$ACCOUNT" ] || fail "aws points at account $account, not $ACCOUNT; set AWS_PROFILE, or try --gh"
  local id state
  id=$(aws cloudformation describe-stacks --region "$REGION" --stack-name "$STACK" \
         --query "Stacks[0].Outputs[?OutputKey=='InstanceId'].OutputValue" --output text)
  state=$(aws ec2 describe-instances --region "$REGION" --instance-ids "$id" \
            --query 'Reservations[0].Instances[0].State.Name' --output text)
  say "instance $id: $state"
  case "$state" in
    stopped)  aws ec2 start-instances --region "$REGION" --instance-ids "$id" >/dev/null ;;
    stopping) aws ec2 wait instance-stopped --region "$REGION" --instance-ids "$id"
              aws ec2 start-instances --region "$REGION" --instance-ids "$id" >/dev/null ;;
  esac
  say "waiting for the instance to run…"
  aws ec2 wait instance-running --region "$REGION" --instance-ids "$id"
  say "instance $id: running; waiting for the page (boot, Caddy, the JVM: about a minute)"
  wait_up
}

# run a workflow of the repo and watch it until it ends
run_workflow() {
  local workflow=$1 before run
  command -v gh >/dev/null || fail "no gh CLI (https://cli.github.com/); try --aws"
  before=$(date -u +%Y-%m-%dT%H:%M:%SZ)
  gh workflow run "$workflow" -R "$REPO" --ref main
  say "started $workflow; looking for its run…"
  for _ in $(seq 1 20); do
    run=$(gh run list -R "$REPO" --workflow "$workflow" --limit 5 \
            --json databaseId,createdAt --jq "[.[] | select(.createdAt >= \"$before\")][0].databaseId // empty")
    [ -n "$run" ] && break
    sleep 3
  done
  [ -n "${run:-}" ] || fail "the run of $workflow did not show up; see https://github.com/$REPO/actions"
  say "https://github.com/$REPO/actions/runs/$run"
  gh run watch "$run" -R "$REPO" --interval 5 --exit-status
}

case "${1:-}" in
  --status) is_up || { say "down: $URL"; exit 1; } ;;
  --aws)    is_up || wake_aws ;;
  --gh)     is_up || { run_workflow dashboard-wake.yml; wait_up; } ;;
  --deploy) run_workflow dashboard-deploy.yml; wait_up ;;
  "")
    is_up && exit 0
    say "down: $URL"
    if command -v aws >/dev/null && [ "$(aws sts get-caller-identity --query Account --output text 2>/dev/null)" = "$ACCOUNT" ]; then
      wake_aws
    else
      run_workflow dashboard-wake.yml; wait_up
    fi ;;
  -h|--help) sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//' ;;
  *) fail "unknown option $1 (see --help)" ;;
esac
