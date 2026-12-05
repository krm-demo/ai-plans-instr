package org.krmdemo.plansinstr.dashboard.web;

import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.dashboard.DashboardProperties;
import org.krmdemo.plansinstr.dashboard.board.DashboardEvent;
import org.krmdemo.plansinstr.dashboard.board.ExecutionBoard;
import org.krmdemo.plansinstr.dashboard.board.RowRenderer;
import org.krmdemo.plansinstr.dashboard.info.BuildInfo;
import org.krmdemo.plansinstr.dashboard.info.PageInfo;
import org.krmdemo.plansinstr.dashboard.model.ExecutionPhase;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import reactor.core.publisher.Flux;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

/**
 * The sse-live-page and its event stream. The page is named as its template, CSS and JS, and everything of it
 * lives under its own path, so more dashboards can share the sub-domain later.
 * <ul>
 *   <li>{@code GET /sse-live-page}: the live page, rendered by Thymeleaf with all four views and empty placeholders;
 *       the URL fragment ({@code #scale}) picks the view, in the browser alone;</li>
 *   <li>{@code GET /sse-live-page/events}: Server-Sent Events, a {@code snapshot} first, then the changes;</li>
 *   <li>{@code POST /sse-live-page} with {@code session=<id>}: the status of one SSE session, with the same
 *       build-info and runtime-info, as JSON;</li>
 *   <li>{@code GET /info}: the build-info and runtime-info of the app, as JSON;</li>
 *   <li>{@code GET /}: a redirect to the page (with the query, such as {@code ?range=week}).</li>
 * </ul>
 */
@Controller
public class SseLivePageController {

    /** The page. */
    public static final String PAGE = "/sse-live-page";
    /** Its event stream. */
    public static final String EVENTS = PAGE + "/events";

    /** A comment line this often, so proxies keep a quiet stream open. */
    static final Duration HEARTBEAT = Duration.ofSeconds(15);
    /** How long the browser waits before it reconnects. */
    static final Duration RECONNECT = Duration.ofSeconds(2);

    private final ExecutionBoard board;
    private final DashboardProperties props;
    private final StateChartSvg stateChart = new StateChartSvg();

    private final PageInfo pageInfo;

    private final SseSessions sessions;

    public SseLivePageController(ExecutionBoard board, DashboardProperties props, PageInfo pageInfo,
                               SseSessions sessions) {
        this.board = board;
        this.props = props;
        this.pageInfo = pageInfo;
        this.sessions = sessions;
    }

    /** The Time-Line's grid: a line every five minutes of the clock. */
    static final Duration TIME_LINE_GRID = Duration.ofMinutes(5);

    /** The root leads to the page, with the query (the fragment stays in the browser, which keeps it). */
    @GetMapping("/")
    public ResponseEntity<Void> root(ServerWebExchange exchange) {
        String query = exchange.getRequest().getURI().getRawQuery();
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(java.net.URI.create(query == null ? PAGE : PAGE + "?" + query)).build();
    }

    @GetMapping(PAGE)
    public String page(@RequestParam(name = "range", required = false) String range, Model model) {
        TimeRange chosen = TimeRange.parse(range);
        model.addAttribute("range", chosen);
        model.addAttribute("rangeFrom", pageInfo.whenShort(board.snapshot().clock().now().minus(chosen.duration())));
        model.addAttribute("ranges", List.of(TimeRange.values()));
        model.addAttribute("page", PAGE);
        model.addAttribute("events", EVENTS);
        model.addAttribute("views", List.of(DashboardView.values()));
        model.addAttribute("defaultView", DashboardView.DEFAULT);
        model.addAttribute("phases", List.of(ExecutionPhase.values()));
        model.addAttribute("statuses", List.of(AuditStatus.values()));
        model.addAttribute("lanes", board.lanes());
        model.addAttribute("stateChart", stateChart.svg());
        model.addAttribute("timeLineSpan", props.timeLineSpan().toSeconds());
        model.addAttribute("timeLineNow", props.timeLineNow());
        model.addAttribute("timeLineGrid", TIME_LINE_GRID.toSeconds());
        model.addAttribute("scaleTicks", ExecutionBoard.MAX_SCALE_STEPS);
        model.addAttribute("tick", props.mock().tick().toMillis());
        model.addAttribute("throttleSlots", RowRenderer.THROTTLE_SLOTS);
        model.addAttribute("retrySlots", RowRenderer.RETRY_SLOTS);
        return "sse-live-page";
    }

    /** The build-info and runtime-info of this sse-app, as JSON (what the footer shows, and the links). */
    @GetMapping(path = "/info", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public Map<String, Object> info() {
        BuildInfo b = pageInfo.getBuild();
        Map<String, Object> links = new LinkedHashMap<>();
        links.put("repository", b.repoUrl());
        links.put("source", b.refUrl());
        links.put("commit", b.commitUrl());
        links.put("workflowRun", b.runUrl());
        links.put("module", b.moduleUrl());
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("build", b);
        info.put("runtime", pageInfo.getRuntime());
        info.put("uptime", PageInfo.duration(pageInfo.getRuntime().uptime(Instant.now())));
        info.put("sseClients", board.subscribers());
        info.put("sseSessionsOpen", sessions.openCount());
        info.put("links", links);
        return info;
    }

    @GetMapping(path = EVENTS, produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @ResponseBody
    public Flux<ServerSentEvent<Object>> events() {
        return Flux.defer(() -> {
            SseSessions.Session session = sessions.open();
            Flux<ServerSentEvent<Object>> events = board.events()
                    .map(event -> forSession(event, session))
                    .map(SseLivePageController::toSse)
                    .doOnNext(sse -> session.sent(sse.event()));
            Flux<ServerSentEvent<Object>> heartbeat = Flux.interval(HEARTBEAT)
                    .map(n -> ServerSentEvent.builder().comment("heartbeat").build());
            return Flux.merge(events, heartbeat).doFinally(signal -> session.close(signal.toString()));
        });
    }

    /**
     * The status of one SSE session (one connection to {@code GET /sse-live-page/events}), with the build-info and
     * the runtime-info. {@code session} is required: the id the page shows in its footer, or the {@code session} of
     * the first event of the stream. As a query parameter or a form field:
     * {@code curl -X POST 'https://plans-dashboard.krm-demo.org/sse-live-page?session=<id>'}.
     * Later, the same request is where a page will change its own session.
     */
    @PostMapping(path = PAGE, produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public Mono<ResponseEntity<Map<String, Object>>> sessionStatus(
            @RequestParam(name = "session", required = false) String query, ServerWebExchange exchange) {
        Mono<String> id = query != null && !query.isBlank() ? Mono.just(query)
                : exchange.getFormData().mapNotNull(form -> form.getFirst("session")).filter(s -> !s.isBlank());
        return id.map(sid -> sessions.get(sid)
                        .map(session -> {
                            Map<String, Object> body = new LinkedHashMap<>();
                            body.put("session", session.status());
                            body.putAll(info());
                            return ResponseEntity.ok(body);
                        })
                        .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.<String, Object>of(
                                "error", "no SSE session " + sid + " (closed sessions are kept for "
                                        + SseSessions.RETAIN.toMinutes() + " minutes)",
                                "openSessions", sessions.openCount()))))
                .defaultIfEmpty(ResponseEntity.badRequest().body(Map.<String, Object>of(
                        "error", "the parameter 'session' is required: the id the page shows in its footer, "
                                + "or the 'session' of the first event of GET " + EVENTS,
                        "openSessions", sessions.openCount())));
    }

    /** The first event names the session; every clock event carries the session's own numbers for the footer. */
    private DashboardEvent forSession(DashboardEvent event, SseSessions.Session session) {
        if (event instanceof DashboardEvent.Snapshot snapshot) {
            return snapshot.forSession(session.id());
        }
        if (event instanceof DashboardEvent.Clock clock) {
            Map<String, String> text = new LinkedHashMap<>(clock.text());
            text.put("sseId", session.shortId());
            text.put("sseSince", pageInfo.time(session.connectedAt()));
            text.put("sseEvents", String.format(java.util.Locale.US, "%,d", session.events() + 1));
            text.put("sseLast", pageInfo.time(java.time.Instant.now()));
            return new DashboardEvent.Clock(clock.now(), text, clock.vars());
        }
        return event;
    }

    static ServerSentEvent<Object> toSse(DashboardEvent event) {
        ServerSentEvent.Builder<Object> sse = ServerSentEvent.builder((Object) event).event(event.eventName());
        if (event instanceof DashboardEvent.Snapshot) {
            sse.retry(RECONNECT);
        }
        return sse.build();
    }
}
