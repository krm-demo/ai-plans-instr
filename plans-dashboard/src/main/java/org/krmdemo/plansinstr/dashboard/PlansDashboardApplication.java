package org.krmdemo.plansinstr.dashboard;

import org.krmdemo.plansinstr.dashboard.board.ExecutionBoard;
import org.krmdemo.plansinstr.dashboard.board.RowRenderer;
import org.krmdemo.plansinstr.dashboard.mock.HollowMockRunner;
import org.krmdemo.plansinstr.dashboard.mock.MockSimulation;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * The PlanExecutions dashboard: one page ({@code GET /}) with four live views, driven by
 * Server-Sent Events ({@code GET /events}). For now a hollow mock feeds it.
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

    @Bean
    ExecutionBoard executionBoard(RowRenderer renderer, DashboardProperties props) {
        return new ExecutionBoard(renderer, props.mock().origin(), props.keepExecuted(),
                props.timeLineSpan(), props.timeLineNow());
    }

    @Bean
    @ConditionalOnProperty(name = "plans.dashboard.mock.enabled", havingValue = "true", matchIfMissing = true)
    HollowMockRunner hollowMockRunner(ExecutionBoard board, DashboardProperties props) {
        DashboardProperties.Mock mock = props.mock();
        MockSimulation simulation = new MockSimulation(mock.seed(), mock.plans(), mock.origin(), mock.period(), board::upsert);
        return new HollowMockRunner(simulation, board, mock);
    }
}
