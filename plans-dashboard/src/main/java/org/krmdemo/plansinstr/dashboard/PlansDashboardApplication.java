package org.krmdemo.plansinstr.dashboard;

import org.krmdemo.plansinstr.dashboard.board.ExecutionBoard;
import org.krmdemo.plansinstr.dashboard.info.BuildInfo;
import org.krmdemo.plansinstr.dashboard.info.PageInfo;
import org.krmdemo.plansinstr.dashboard.info.RuntimeInfo;
import org.krmdemo.plansinstr.dashboard.web.SseSessions;
import org.krmdemo.plansinstr.dashboard.web.TimeRange;
import org.krmdemo.plansinstr.dashboard.board.RowRenderer;
import org.krmdemo.plansinstr.dashboard.mock.HollowMockRunner;
import org.krmdemo.plansinstr.dashboard.mock.MockSimulation;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * The PlanExecutions dashboard: one page ({@code GET /sse-live-page}) with four live views, driven by
 * Server-Sent Events ({@code GET /sse-live-page/events}). For now a hollow mock feeds it.
 */
@SpringBootApplication
@EnableConfigurationProperties(DashboardProperties.class)
public class PlansDashboardApplication {

    public static void main(String[] args) {
        SpringApplication.run(PlansDashboardApplication.class, args);
    }

    @Bean
    RowRenderer rowRenderer(DashboardProperties props) {
        return new RowRenderer(props.zone(), props.mock().origin());
    }

    /** Where this jar comes from: th-tool's build-info, else the time Maven built it. */
    @Bean
    BuildInfo buildInfo() {
        return BuildInfo.fromClasspath(mavenBuildTime());
    }

    /** Where and since when it runs (EC2, ECS or local), read once. */
    @Bean
    RuntimeInfo runtimeInfo(DashboardProperties props) {
        return RuntimeInfo.detect(props.lookupCloud());
    }

    /** The footer of every page, as {@code @pageInfo} in the templates. */
    @Bean
    PageInfo pageInfo(BuildInfo build, RuntimeInfo runtime, DashboardProperties props) {
        return new PageInfo(build, runtime, props.zone());
    }

    /** The SSE connections of this sse-app ({@code GET /sse-live-page/events}), and their status ({@code POST /sse-live-page}). */
    @Bean
    SseSessions sseSessions() {
        return new SseSessions(java.time.Clock.systemUTC());
    }

    @Bean
    ExecutionBoard executionBoard(RowRenderer renderer, PageInfo pageInfo, DashboardProperties props) {
        return new ExecutionBoard(renderer, props.mock().origin(), props.keepExecuted(),
                props.timeLineSpan(), props.timeLineNow(), boardNow -> {
                    // the footer ages in real time; the left ends of the time ranges follow the board's time
                    Map<String, String> texts = new LinkedHashMap<>(pageInfo.liveTexts(Instant.now()));
                    for (TimeRange range : TimeRange.values()) {
                        texts.put(range.textKey(), pageInfo.whenShort(boardNow.minus(range.duration())));
                    }
                    return texts;
                });
    }

    /** {@code build.time} of Spring Boot's {@code META-INF/build-info.properties} (the build-info goal of the plugin). */
    static Instant mavenBuildTime() {
        try (InputStream in = PlansDashboardApplication.class.getResourceAsStream("/META-INF/build-info.properties")) {
            if (in == null) {
                return null;
            }
            Properties p = new Properties();
            p.load(in);
            String t = p.getProperty("build.time");
            return t == null ? null : Instant.parse(t);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    @Bean
    @ConditionalOnProperty(name = "plans.dashboard.mock.enabled", havingValue = "true", matchIfMissing = true)
    HollowMockRunner hollowMockRunner(ExecutionBoard board, DashboardProperties props) {
        DashboardProperties.Mock mock = props.mock();
        MockSimulation simulation = new MockSimulation(mock.seed(), mock.plans(), mock.origin(), mock.period(), board::upsert);
        return new HollowMockRunner(simulation, board, mock);
    }
}
