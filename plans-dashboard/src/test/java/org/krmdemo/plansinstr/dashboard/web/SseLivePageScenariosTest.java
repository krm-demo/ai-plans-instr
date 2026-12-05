package org.krmdemo.plansinstr.dashboard.web;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.krmdemo.plansinstr.dashboard.PlansDashboardApplication;
import org.krmdemo.plansinstr.dashboard.board.ExecutionBoard;
import org.krmdemo.plansinstr.dashboard.web.PagePictures.Screen;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.time.Duration;
import java.util.Arrays;
import java.util.stream.Stream;

/**
 * The layout of the sse-live-page with fixed, typical data ({@link LayoutScenario}): for every scenario the app runs
 * without the hollow mock, the scenario fills its board and stops its clock, and headless Chrome takes a picture of
 * every view on a wide screen and on a phone into the test report. The same data gives the same pictures, so they
 * can be compared by eye from one commit to the next: every status, amounts from cents to millions, every kind of
 * wait, and a full board. Skipped where no Chrome is installed.
 */
@DisplayName("the sse-live-page with fixed data: one picture per scenario, view and screen")
class SseLivePageScenariosTest {

    private static PagePictures pictures;
    /** The app of the scenario being pictured: one at a time, the arguments come scenario by scenario. */
    private static LayoutScenario running;
    private static ConfigurableApplicationContext app;

    @BeforeAll
    static void chrome() {
        pictures = PagePictures.start();
    }

    @AfterAll
    static void quit() {
        stopApp();
        if (pictures != null) {
            pictures.close();
        }
    }

    static Stream<Arguments> scenariosViewsAndScreens() {
        return Arrays.stream(LayoutScenario.values()).flatMap(scenario -> PagePictures.viewsAndScreens()
                .map(viewAndScreen -> Arguments.of(scenario, viewAndScreen[0], viewAndScreen[1])));
    }

    @ParameterizedTest(name = "{0}: {1} on a {2} screen")
    @MethodSource("scenariosViewsAndScreens")
    void picture(LayoutScenario scenario, DashboardView view, Screen screen, TestReporter reporter) {
        pictures.take(pageOf(scenario), view, screen, Duration.ofMillis(300),
                scenario.id() + "-" + view.id() + "-" + screen.name().toLowerCase(), reporter);
    }

    /** The page of the app that shows {@code scenario}; started on the first picture of the scenario. */
    private static String pageOf(LayoutScenario scenario) {
        if (running != scenario) {
            stopApp();
            // as arguments, not properties(): those are defaults, and application.yml would win over them
            app = new SpringApplicationBuilder(PlansDashboardApplication.class)
                    .run("--server.port=0", "--plans.dashboard.mock.enabled=false",
                            "--plans.dashboard.lookup-cloud=false", "--spring.main.banner-mode=off",
                            "--server.shutdown=immediate");   // graceful would wait 30 s for the open stream
            scenario.feed(app.getBean(ExecutionBoard.class));
            running = scenario;
        }
        return "http://localhost:" + app.getEnvironment().getProperty("local.server.port") + "/sse-live-page";
    }

    private static void stopApp() {
        if (app != null) {
            app.close();
            app = null;
            running = null;
        }
    }
}
