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

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

/**
 * The page and its event stream.
 * <ul>
 *   <li>{@code GET /}: the live page, rendered by Thymeleaf with all four views and empty placeholders; the URL
 *       fragment ({@code #scale}) picks the view, in the browser alone;</li>
 *   <li>{@code GET /events}: Server-Sent Events, a {@code snapshot} first, then the changes;</li>
 *   <li>{@code GET /info}: the build-info and runtime-info of the app, as JSON.</li>
 * </ul>
 */
@Controller
public class DashboardController {

    /** A comment line this often, so proxies keep a quiet stream open. */
    static final Duration HEARTBEAT = Duration.ofSeconds(15);
    /** How long the browser waits before it reconnects. */
    static final Duration RECONNECT = Duration.ofSeconds(2);

    private final ExecutionBoard board;
    private final DashboardProperties props;
    private final StateChartSvg stateChart = new StateChartSvg();

    private final PageInfo pageInfo;

    public DashboardController(ExecutionBoard board, DashboardProperties props, PageInfo pageInfo) {
        this.board = board;
        this.props = props;
        this.pageInfo = pageInfo;
    }

    @GetMapping("/")
    public String page(@RequestParam(name = "range", required = false) String range, Model model) {
        TimeRange chosen = TimeRange.parse(range);
        model.addAttribute("range", chosen);
        model.addAttribute("rangeFrom", pageInfo.whenShort(board.snapshot().clock().now().minus(chosen.duration())));
        model.addAttribute("ranges", List.of(TimeRange.values()));
        model.addAttribute("views", List.of(DashboardView.values()));
        model.addAttribute("defaultView", DashboardView.DEFAULT);
        model.addAttribute("phases", List.of(ExecutionPhase.values()));
        model.addAttribute("statuses", List.of(AuditStatus.values()));
        model.addAttribute("lanes", board.lanes());
        model.addAttribute("stateChart", stateChart.svg());
        model.addAttribute("timeLineSpan", props.timeLineSpan().toSeconds());
        model.addAttribute("timeLineNow", props.timeLineNow());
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
        info.put("links", links);
        return info;
    }

    @GetMapping(path = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @ResponseBody
    public Flux<ServerSentEvent<Object>> events() {
        Flux<ServerSentEvent<Object>> events = board.events().map(DashboardController::toSse);
        Flux<ServerSentEvent<Object>> heartbeat = Flux.interval(HEARTBEAT)
                .map(n -> ServerSentEvent.builder().comment("heartbeat").build());
        return Flux.merge(events, heartbeat);
    }

    static ServerSentEvent<Object> toSse(DashboardEvent event) {
        ServerSentEvent.Builder<Object> sse = ServerSentEvent.builder((Object) event).event(event.eventName());
        if (event instanceof DashboardEvent.Snapshot) {
            sse.retry(RECONNECT);
        }
        return sse.build();
    }
}
