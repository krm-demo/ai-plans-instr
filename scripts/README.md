# scripts

Command-line helpers of this repository.

| Script | What it does |
| --- | --- |
| [`dashboard-wake-up.sh`](dashboard-wake-up.sh) | Is https://plans-dashboard.krm-demo.org/ up? If not, runs the workflow `dashboard-wake-up` and waits for the page. `--status` only checks; `--deploy` deploys the newest `main` instead. |
| [`dashboard-go-sleep.sh`](dashboard-go-sleep.sh) | Runs the workflow `dashboard-go-sleep`: stops the dashboard's EC2 instance and waits until it is stopped. |
| [`dashboard-status.sh`](dashboard-status.sh) | What the dashboard runs, its health, and every endpoint it serves, one line per method and path (from the Spring Boot actuator). Only reads; `--raw` prints `/actuator/mappings` as JSON; `--session <id>` asks `POST /` for one SSE session (`--session new` opens a short one first). Needs `jq`. |
| [`dashboard-lib.sh`](dashboard-lib.sh) | What the dashboard scripts share (sourced, not run). |

```
scripts/dashboard-wake-up.sh --status     # up: https://plans-dashboard.krm-demo.org/  (build, instance, uptime)
scripts/dashboard-status.sh               # the same, the health, and the endpoints (GET /, POST /, …)
scripts/dashboard-status.sh --session new # POST /: the status of a fresh SSE session
scripts/dashboard-wake-up.sh              # wake it up if it sleeps
scripts/dashboard-go-sleep.sh             # put it to sleep
```

## The dashboard's instance: awake or asleep

The dashboard runs on one EC2 instance (stack `plans-dashboard`, AWS account 560574854768). Three workflows change it,
each one also from the browser (Actions → the workflow → *Run workflow*):

| Workflow | Does |
| --- | --- |
| [`dashboard-wake-up`](../.github/workflows/dashboard-wake-up.yml) | the page answers: says so; the instance sleeps: starts it and waits for the page |
| [`dashboard-go-sleep`](../.github/workflows/dashboard-go-sleep.yml) | stops the instance (an instance already stopped stays as it is) |
| [`dashboard-deploy`](../.github/workflows/dashboard-deploy.yml) | deploys a commit of `main` (on every push that touches the dashboard); starts a sleeping instance first |

**Nothing happens twice.** The three workflows share one concurrency group, `plans-dashboard-instance`: they never run
at the same time, and a request made while one runs waits for it (GitHub keeps one waiting run per group: a newer
request replaces an older one that is still waiting). Each one first looks at the state (an awake page is
not woken again, a stopped instance not stopped again). The scripts add their own check: if a run of the same workflow
is already queued or running, they watch that run instead of starting another one, and they say which other dashboard
workflow runs first. Two scripts started at the same moment on one machine take turns (a lock in `$TMPDIR`):
the first starts the run, the second finds it and watches it too.

The instance also goes to sleep by itself after an hour with no page open (the alarm `plans-dashboard-idle-stop`).

## Checking the scripts

`mvn test` runs the scripts in two JUnit classes of the module `plans-dashboard` (package `…dashboard.scripts`):

- `DashboardScriptsTest` starts the sse-app on a random port and runs `dashboard-status.sh` (with `--session new`
  and an unknown session too) and `dashboard-wake-up.sh --status` against it, and both against a port nobody listens on;
- `DashboardScriptsGuardTest` puts a fake `gh` first on the `PATH`, which answers as GitHub would and writes down what
  it was asked; it checks that `dashboard-go-sleep.sh` and `dashboard-wake-up.sh` start one run, watch a run that is
  already under way instead of starting a second one, name the other dashboard workflows under way, and stop when
  `gh` cannot reach the repository.

Nothing reaches GitHub or AWS, and each script's output is printed into the test report. A test is skipped when its
commands (`bash`, `curl`, `jq`, `sed`) are missing.

After a change to the scripts or the three workflows, also run these against the live dashboard (about 5 minutes):

| # | Run | Expect |
| --- | --- | --- |
| 1 | `scripts/dashboard-wake-up.sh --status` | `up: …` with build, instance, uptime; exit 0 |
| 2 | `scripts/dashboard-go-sleep.sh`, then `--status` | the run stops the instance; then `down: …`, exit 1 |
| 3 | `scripts/dashboard-wake-up.sh` | wakes it; ends with `up: …` |
| 4 | 3 twice at the same moment (after 2 again) | one run only: the second says `already under way` and watches the same run |
| 5 | `scripts/dashboard-status.sh` | `up: …`, `health UP`, then one line per method and path, `GET /` and `POST /` among them; no line says `(no description …)` |
| 6 | `scripts/dashboard-status.sh --session new` | `a new SSE session …`, then its JSON: `eventsSent` > 0, `"open": false`, `"closedBy": "cancel"` |

For 4: `scripts/dashboard-wake-up.sh & scripts/dashboard-wake-up.sh & wait`. Last passed on 4 Dec 2026 (PR #17).

## The GitHub CLI (`gh`)

The scripts start and watch the workflows with [`gh`](https://cli.github.com/), the GitHub CLI; `curl` checks the
page, and [`jq`](https://jqlang.org/), if installed, prints the build and the instance from `/info`.

1. Install it ([all the ways](https://github.com/cli/cli#installation)):
   - macOS: `brew install gh`
   - Windows: `winget install --id GitHub.cli`
   - Linux: the package of your distribution, see [Installing gh on Linux](https://github.com/cli/cli/blob/trunk/docs/install_linux.md)
2. Log in once: `gh auth login` → *GitHub.com* → *HTTPS* → *Login with a web browser*, and sign in as an account that
   may run the workflows of `krm-demo/ai-plans-instr`
   ([Quickstart](https://docs.github.com/en/github-cli/github-cli/quickstart)).
3. Check: `gh auth status` shows the account; `gh workflow list -R krm-demo/ai-plans-instr` lists the workflows.
