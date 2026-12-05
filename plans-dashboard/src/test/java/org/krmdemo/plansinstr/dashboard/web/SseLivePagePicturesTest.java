package org.krmdemo.plansinstr.dashboard.web;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.krmdemo.plansinstr.dashboard.PlansDashboardApplication;
import org.krmdemo.plansinstr.dashboard.web.PagePictures.Screen;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Duration;
import java.util.stream.Stream;

/**
 * The sse-live-page as a browser shows it, fed by the hollow mock as it runs: headless Chrome opens every view on a
 * wide screen and on a phone, waits for the live data, checks what can be checked by a program, and publishes a
 * picture of the whole page into the test report, to be checked by eye. Skipped where no Chrome is installed. The
 * same with fixed boards: {@link SseLivePageScenariosTest}.
 */
@SpringBootTest(classes = PlansDashboardApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "plans.dashboard.lookup-cloud=false")
@DisplayName("the sse-live-page as a browser shows it: one picture per view and screen")
class SseLivePagePicturesTest {

    private static PagePictures pictures;

    @Value("${local.server.port}")
    int port;

    @BeforeAll
    static void chrome() {
        pictures = PagePictures.start();
    }

    @AfterAll
    static void quit() {
        if (pictures != null) {
            pictures.close();
        }
    }

    static Stream<Arguments> viewsAndScreens() {
        return PagePictures.viewsAndScreens().map(Arguments::of);
    }

    @ParameterizedTest(name = "{0} on a {1} screen")
    @MethodSource("viewsAndScreens")
    void picture(DashboardView view, Screen screen, TestReporter reporter) {
        // a few clock ticks after the live data: the running bar has grown
        pictures.take("http://localhost:" + port + "/sse-live-page", view, screen, Duration.ofMillis(1500),
                view.id() + "-" + screen.name().toLowerCase(), reporter);
    }
}
