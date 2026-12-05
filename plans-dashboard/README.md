# plans-dashboard

**Live: https://plans-dashboard.krm-demo.org/** (redeployed on every push to `main` that touches it, by
[`dashboard-deploy`](../.github/workflows/dashboard-deploy.yml); the article: [A dashboard that the server keeps live](docs/article.en.md), a draft).

A live page of `PlanExecution`s: **executed**, **being executed** and **to be executed**, in four views, driven by
Server-Sent Events. For now a scripted *hollow mock* feeds it, so this module is about the layout only; the reactive
pipeline of `plans-exec` is not part of it yet.

```
mvn -pl plans-dashboard -am spring-boot:run     # or: java -jar plans-dashboard/target/plans-dashboard-*.jar
open http://localhost:8080/#timeline              # the fragment picks the view; none: Main
```

## Views

| View | Layout | Content | Built as |
|---|---|---|---|
| Main | static | live | an HTML table, one row per execution; swept amounts colored by direction |
| Amount-Scale | static | live | HTML; the threshold band, x, A and L as positions on one scale of 4–6 round steps (ticks and gridlines, a zero line), the balance x as a number on every row |
| Time-Line | moves | live | HTML; one lane per plan, moving right to left over a 5-minute grid |
| State-chart | static | live | the `AuditStatus` SVG of `plans-core`, with a count on every status, and the same counts as a list |

One view at a time, as tabs. A tab is a plain link to `#main`, `#scale`, `#timeline` or `#chart`; CSS `:target`
shows that view (`body:has(#scale:target) #scale { display: block }`), and with no fragment the default, Main. No
JavaScript, no cookie, nothing sent to the server: the fragment stays in the browser. So a view can be bookmarked
or shared, and Back returns to the previous view. All four views are in the page and get every event, so a switch
shows current data at once.

On a phone (up to 720 px) the header is compact, Main shows a card per execution, the Amount-Scale and the Time-Line
put each label above its track, and nothing is wider than the screen. With "reduce motion" set in the system or the
browser, values change without the split-flap turn and the Time-Line moves in steps.

**Pictures in the test report.** `SseLivePagePicturesTest` opens every view in headless Chrome, on a wide screen
(1440 px) and on a phone (390 px), and publishes a picture of the whole page into the test report of `main`
([plans-dashboard tests](https://krm-demo.github.io/ai-plans-instr/main/plans-dashboard/tests/)), to be checked by eye
after a change of the layout. It also checks what a program can: only that view shown, its tab marked, no `NaN` or
`undefined`, nothing wider than the screen. Skipped where no Chrome is installed.

`SseLivePagePicturesTest` shows the hollow mock as it happens to run. `SseLivePageScenariosTest` takes the same
pictures of fixed boards (`LayoutScenario`, the clock stopped), so they are the same on every build and can be
compared from one commit to the next. There are four boards: `all-statuses` has every `AuditStatus` in every phase it
can be in; `amounts` runs from $0.00 to $1,234,567.89, including a sweep of 0.01 and of 0.00, a sweep capped by A
and by L, and a plan without a lower threshold; `timing` has quick and slow runs, full wait slots and one retry too
many, waits that reach past now, and due times overdue and beyond the Time-Line; `many-rows` is a full board
(24 plans for an hour).

## How it is built: Java renders, CSS positions, a little JavaScript binds

Names: the Spring Boot application is the **sse-app**; the page it serves at `/` is the **sse-live-page**
(`templates/sse-live-page.html`, with `static/sse-live-page.css` and `static/sse-live-page.js`): it opens the SSE
stream and keeps its own elements current from the events.

- **Thymeleaf** renders the whole layout with empty placeholders: `[data-text=k]` for texts and one `<template>` per
  view for new rows. The Time-Line's per-slot CSS rules are generated too.
- **Java** computes everything an event shows (`RowRenderer`): formatted texts, and plain numbers for positions.
- **CSS** turns numbers into positions, for example
  `left: calc((var(--x) - var(--min)) / var(--range) * 100%)` on the Amount-Scale.
- **`sse-live-page.js`** (about 120 lines) only opens the `EventSource` and copies texts and CSS custom properties into
  the placeholders. A changed text turns briefly, like a split-flap board.

**Time-Line: HTML, not SVG.** Every bar is placed once, in seconds since the origin (`--s`, `--e`, `--due`). Its lane's
track then moves as a whole with `transform: translateX(…var(--now)…)`. A transform is done by the compositor, with
no layout, so one `--now` per tick moves every bar smoothly (with `transition: linear` over one tick). In SVG, the
same thing needs either a `transform` attribute updated per lane, or geometry as CSS properties (`x`, `width`), and
browsers don't support those equally well. HTML is as simple, and it's portable.

**Scaling with many rows** (not built): `RowModel` is only text plus numbers, so a later SVG view (a row becomes a
line, focus + context) can bind the same events.

## Awake or asleep

After an hour with no page open, the instance stops itself (the alarm `plans-dashboard-idle-stop`). The workflows
[`dashboard-wake-up`](../.github/workflows/dashboard-wake-up.yml) and
[`dashboard-go-sleep`](../.github/workflows/dashboard-go-sleep.yml) start and stop it, from the browser (Actions → the
workflow → *Run workflow*) or from a terminal with [`scripts/dashboard-wake-up.sh`](../scripts/dashboard-wake-up.sh)
and [`scripts/dashboard-go-sleep.sh`](../scripts/dashboard-go-sleep.sh); nothing runs twice. How, and how to set up
`gh` for the scripts: [scripts/README.md](../scripts/README.md).

```
scripts/dashboard-wake-up.sh --status                  # up? (build, instance, uptime)
scripts/dashboard-status.sh                            # what runs, health, every URL it serves
scripts/dashboard-wake-up.sh                           # wake it up if it sleeps
scripts/dashboard-go-sleep.sh                          # put it to sleep
curl -N https://plans-dashboard.krm-demo.org/sse-live-page/events    # the raw SSE stream (text/event-stream)
```

## The page tells about itself

- **Header:** "Plan-Execution Dashboard (powered by SSE)", the clock, the counters, the tabs.
- **Time range**, right under it: *AuditEvents from … to now (live)*, with the last hour, day (the default), week
  or month (`?range=hour|day|week|month`). The left end moves with the clock. The range will filter the executions
  once the reactive pipeline feeds the page.
- **Footer** (`templates/fragments/page.html`, on every page, the error page too): one line at the bottom with the
  repository, `branch @ commit`, how long ago it was built, how long it has run, where (EC2 instance, later the ECS
  task), and **up to date** or **new version deployed · reload**. A click slides up the details. As JSON:
  [`/info`](https://plans-dashboard.krm-demo.org/info).
- **Build-info** comes from [th-tool](https://github.com/krm-demo/core-utils/blob/main/docs/th-tool.md): the
  workflow renders the template `src/build/build-info.properties` (`cu.env`, `cu.rt`, `cu.now`) into the jar.
  **Runtime-info** is read at start: the JVM, the host, and the EC2 instance metadata (IMDSv2) or the ECS task
  metadata.

## Endpoints

All public (Caddy passes everything through). The page is named as its template, CSS and JS, and everything of
it lives under `/sse-live-page`, so more dashboards can share the sub-domain later; `/` only leads to it.

| Method | Path | What |
|---|---|---|
| `GET` | `/` | a redirect to `/sse-live-page`, with the query |
| `GET` | `/sse-live-page` | the live page; `?range=hour\|day\|week\|month`, the view by `#main\|#scale\|#timeline\|#chart` |
| `POST` | `/sse-live-page` | the status of one SSE session as JSON, `session=<id>` (query or form): [below](#the-sse-session-of-a-page-post-sse-live-page) |
| `GET` | `/sse-live-page/events` | Server-Sent Events of the page (below); every connection is an SSE session |
| `GET` | `/info` | build-info, runtime-info, uptime, SSE clients, links: the footer as JSON |
| `GET` | `/sse-live-page.css`, `/sse-live-page.js` | static files |
| `GET` | `/actuator/health` (`/liveness`, `/readiness`) | Spring Boot Actuator: `UP` or `DOWN` |
| `GET` | `/actuator/info` | Actuator: the build from the jar, java, os |
| `GET` | `/actuator/mappings` | Actuator: every endpoint above, as the app itself sees it |

Only these three actuator endpoints are exposed (`management.endpoints.web.exposure` in `application.yml`); `env`,
`beans`, `heapdump` and the rest are not. No OpenAPI/Swagger: one HTML page, one SSE stream and one JSON document
are described better by this table and the events below than by a generated spec. The list from the live app, one
line per method and path:

```
scripts/dashboard-status.sh                  # with a description of each endpoint
scripts/dashboard-status.sh --session new    # POST / for a fresh SSE session
curl -s https://plans-dashboard.krm-demo.org/actuator/mappings | jq -r '
  .contexts[].mappings.dispatcherHandlers.webHandler[]
  | (.details.requestMappingConditions // {}) as $c
  | "\($c.methods // ["GET"] | join(","))\t\($c.patterns[0]? // .predicate)\t\($c.produces[0].mediaType? // "")"'
```

## Events (`GET /sse-live-page/events`)

Every event fixes part of the page completely, so **the last event received wins**:

| Event | Data | Fixes |
|---|---|---|
| `snapshot` | the clock, the summary, all rows | the whole page; sent first on every (re)connect |
| `execution` | `seq`, `execution` (the full `ExecutionView`), `row` (what the page binds) | one row in every view |
| `evicted` | `seq`, `key` | removes an old executed row (only the newest `keep-executed` stay) |
| `summary` | counts per status and phase, the amount scale | the counters, the state-chart badges, the scale |
| `clock` | the time | the Time-Line's `--now` |

`ExecutionView` is the first draft of what the real pipeline will emit. It has fields `PlanExecution` doesn't have
yet, which the mock invents: `startedAt`, `finishedAt`, `retries`, `delays` (throttle and retry waits), and the three
amounts the retrievers report (`currentBalance` x, `sweptInMax` A, `sweptOutMax` L).

`ExecutionBoard` takes the snapshot and subscribes to the live changes under one lock, so nothing is lost or
repeated between them. A subscriber that falls 4096 events behind is dropped. Its browser reconnects and gets a
fresh snapshot.

## The hollow mock

`MockSimulation` plays a few plans on a simulated clock. It's deterministic for a seed. Each execution goes
through `AuditStatus`'s own transitions (`balance`, `checkPassed`, `swept`, `failure`), with random throttle waits,
retries with back-off, and a few failures and timeouts. When one ends, the next one of its plan is scheduled.
`HollowMockRunner` moves the clock every `tick` by `tick × speed`, and on start it plays a `warmup` at once.
The settings are in `application.yml` under `plans.dashboard`.

## The SSE session of a page: `POST /sse-live-page`

Every connection to `GET /sse-live-page/events` is an **SSE session** with its own id. The first event (`snapshot`) carries it as
`session`; the footer shows it (panel *SSE session*: since when, how many events, the last one) and the request that
returns its status:

```
curl -s -X POST 'https://plans-dashboard.krm-demo.org/sse-live-page?session=<id>' | jq        # or: -d session=<id>
scripts/dashboard-status.sh --session <id>      # the same; --session new opens a short SSE connection first
```

```json
{
  "session": { "id": "…", "open": true, "connectedAt": "…", "connectedFor": "3m 12s", "eventsSent": 812,
               "lastEventAt": "…", "lastEvent": "clock", "eventsByName": { "clock": 790, "execution": 14, … } },
  "build": { … }, "runtime": { … }, "uptime": "…", "sseClients": 1, "sseSessionsOpen": 1, "links": { … }
}
```

`session` is required (400 without it); an unknown id gives 404, and a closed session stays known for 10 minutes
(`"open": false`, with `closedAt` and `closedBy`). The same `POST /` with the same id is where a page will later
change its own session (how often the clock ticks, which events it wants).
