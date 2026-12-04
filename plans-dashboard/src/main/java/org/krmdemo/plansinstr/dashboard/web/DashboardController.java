package org.krmdemo.plansinstr.dashboard.web;

import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.dashboard.DashboardProperties;
import org.krmdemo.plansinstr.dashboard.board.DashboardEvent;
import org.krmdemo.plansinstr.dashboard.board.ExecutionBoard;
import org.krmdemo.plansinstr.dashboard.board.RowRenderer;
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
import java.util.List;

/**
 * The page and its event stream.
 * <ul>
 *   <li>{@code GET /}: the layout, rendered by Thymeleaf with empty placeholders;</li>
 *   <li>{@code GET /events}: Server-Sent Events, a {@code snapshot} first, then the changes.</li>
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

    public DashboardController(ExecutionBoard board, DashboardProperties props) {
        this.board = board;
        this.props = props;
    }

    @GetMapping("/")
    public String page(@RequestParam(name = "views", required = false) String views, Model model) {
        model.addAttribute("views", List.of(DashboardView.values()));
        model.addAttribute("shown", DashboardView.parse(views));
        model.addAttribute("phases", List.of(ExecutionPhase.values()));
        model.addAttribute("statuses", List.of(AuditStatus.values()));
        model.addAttribute("lanes", board.lanes());
        model.addAttribute("stateChart", stateChart.svg());
        model.addAttribute("timeLineSpan", props.timeLineSpan().toSeconds());
        model.addAttribute("timeLineNow", props.timeLineNow());
        model.addAttribute("tick", props.mock().tick().toMillis());
        model.addAttribute("throttleSlots", RowRenderer.THROTTLE_SLOTS);
        model.addAttribute("retrySlots", RowRenderer.RETRY_SLOTS);
        return "dashboard";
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
