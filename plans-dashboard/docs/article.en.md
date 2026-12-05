# A dashboard that the server keeps live

> **A draft, kept here.** This article was on [krm-demo.org](https://krm-demo.org) until 2026-12-05. It came off the site because the model under it (`plans-core`) is not finished yet. It returns there once it is. [Русская версия](article.ru.md).

*PlanExecutions in four views (a table, a scale of amounts, a moving time line and a state chart), kept current by Server-Sent Events. Java renders the page, CSS places everything, and the JavaScript fits on one screen.*

**The short version.** Open [plans-dashboard.krm-demo.org](https://plans-dashboard.krm-demo.org/) and watch executions of cash-sweep plans come, run and finish. For now a scripted mock plays them, so the page itself can be tuned. The code is the module [`plans-dashboard`](https://github.com/krm-demo/ai-plans-instr/tree/main/plans-dashboard) of the repository [ai-plans-instr](https://github.com/krm-demo/ai-plans-instr). Every push to `main` redeploys it within a few minutes.

## 1. What the page shows

A `PlanExecution` is one run of a plan's instructions: read the balance, compare it with the thresholds, read how much may move, move it. The page shows executions in three groups: **to be executed**, **being executed**, **executed**. It has five views, four of them ready, one shown at a time:

| View | Open it | What it shows |
| --- | --- | --- |
| Main | [`#main`](https://plans-dashboard.krm-demo.org/#main) | one row per execution: plan, audit status, total swept, retries, duration |
| Amount-Scale | [`#scale`](https://plans-dashboard.krm-demo.org/#scale) | the same rows, with amounts as positions on one scale: the threshold band, the balance $x$, the limits $A$ and $L$ |
| Time-Line | [`#timeline`](https://plans-dashboard.krm-demo.org/#timeline) | one lane per plan; each execution is a bar, with its throttle and retry waits drawn inside; it moves right to left |
| State-chart | [`#chart`](https://plans-dashboard.krm-demo.org/#chart) | the `AuditStatus` state machine, with a live count on every status |
| Stage activity | not yet | what each saga stage is doing right now; it comes once its diagram is drawn |

The tabs are plain links. CSS `:target` shows the view named after `#`, and Main is shown when there is no `#`. There's no JavaScript and no cookie, and the server never learns which view is open. A view can be bookmarked or sent as a link, and Back returns to the previous one.

## 2. The events

The browser opens one [Server-Sent Events](https://developer.mozilla.org/en-US/docs/Web/API/Server-sent_events) stream, `GET /events`, and keeps it. The server is a [Spring Boot](https://spring.io/projects/spring-boot) 4 application on [WebFlux](https://docs.spring.io/spring-framework/reference/web/webflux.html); the stream is a `Flux` of [Project Reactor](https://projectreactor.io/).

| Event | Carries | Fixes |
| --- | --- | --- |
| `snapshot` | every row, the counts, the time | the whole page; always the first event of a connection |
| `execution` | the full state of **one** execution | that row, in every view |
| `summary` | the counts per status, the edges of the amount scale | the counters, the state-chart badges, the scale |
| `clock` | the time | the Time-Line |
| `evicted` | a row key | removes an old executed row |

The rule behind it: **the last event wins**. An `execution` event carries all the fields of its row, not just the one that changed. So a lost or repeated event can't leave a row wrong: the next one fixes it. A page that connects late, or reconnects after a redeploy, gets a `snapshot` first and is correct at once. For the same reason, several servers behind a load balancer won't need sticky sessions.

## 3. Java renders, CSS places, JavaScript only binds

The Spring Boot application is called the **sse-app**, and the page it serves is the **sse-live-page**. [Thymeleaf](https://www.thymeleaf.org/) renders the whole page once, with empty placeholders. Java formats every text the page shows ("$12,500.00", "3m 05s", "due 09:10:00") and sends positions as plain numbers. CSS turns the numbers into places. On the Amount-Scale, the mark of the balance is just

```css
.sc-mark.x { left: calc((var(--x) - var(--min)) / var(--range) * 100%); }
```

The script sets `--x` on the row and `--min`, `--range` on the page, and does nothing else. It opens the `EventSource` and copies texts and numbers into their places. When a text changes, it turns over briefly, like a split-flap board at a station. The whole script is about 120 lines.

The State-chart is the very SVG drawing of the state machine from the project's documentation, rendered from the same template. The server finds the box of every status in it and adds a count badge, so there is only one drawing to keep up to date.

## 4. The Time-Line moves by one number

Each bar is placed once, in seconds since the start: `--s` and `--e` for start and end, plus the waits inside. The lane's track then moves as a whole:

```css
.tl-track { transform: translateX(calc((var(--anchor) - var(--now) / var(--span)) * 100%));
            transition: transform var(--tick) linear; }
```

A `clock` event sets one number, `--now`, and every lane slides. A `transform` is done by the graphics card without new layout, so the motion stays smooth however many bars there are. A running execution has no end yet; its bar reaches to `var(--e, var(--now))`, so it grows with the clock.

## 5. Where it runs

- One small [Amazon EC2](https://aws.amazon.com/ec2/) instance (ARM, Amazon Linux). It's described in one [AWS CloudFormation](https://aws.amazon.com/cloudformation/) template, [`infra/plans-dashboard-ec2.yaml`](https://github.com/krm-demo/ai-plans-instr/blob/main/infra/plans-dashboard-ec2.yaml).
- [Caddy](https://caddyserver.com/) in front gets the [Let's Encrypt](https://letsencrypt.org/) certificate and passes the event stream through unbuffered.
- [GitHub Actions](https://github.com/features/actions) redeploy it on every push. The workflow updates the stack, builds the jar, restarts the service and waits until the page answers. It uses no stored AWS keys: it signs in through GitHub's OIDC.
- After an hour with no page open, the instance stops itself. The next push starts it again.

## 6. What's next

- Real executions instead of the mock. The event schema the mock defines (`ExecutionView`) is the first draft of what the saga pipeline will publish.
- Several servers, with Postgres `LISTEN/NOTIFY` passing every change to all of them.
- `admin.plans-dashboard.krm-demo.org`, showing the health of those servers.
- `plans-instr.krm-demo.org`, to create and edit plan instructions and to schedule, pause and resume their executions.

## References

1. [Server-sent events](https://developer.mozilla.org/en-US/docs/Web/API/Server-sent_events). MDN Web Docs.
2. [HTML Living Standard: Server-sent events](https://html.spec.whatwg.org/multipage/server-sent-events.html). WHATWG.
3. [`:target`](https://developer.mozilla.org/en-US/docs/Web/CSS/:target). MDN Web Docs.
4. [Using CSS custom properties](https://developer.mozilla.org/en-US/docs/Web/CSS/Using_CSS_custom_properties). MDN Web Docs.
5. [krm-demo/ai-plans-instr](https://github.com/krm-demo/ai-plans-instr), module `plans-dashboard`. GitHub.
