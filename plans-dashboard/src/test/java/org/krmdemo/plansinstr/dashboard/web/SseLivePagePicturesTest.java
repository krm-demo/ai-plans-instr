package org.krmdemo.plansinstr.dashboard.web;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MediaType;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.krmdemo.plansinstr.dashboard.PlansDashboardApplication;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Value;

import java.nio.file.Files;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The sse-live-page as a browser shows it: headless Chrome opens every view on a wide screen and on a phone, waits
 * for the live data, checks what can be checked by a program, and publishes a picture of the whole page into the test
 * report, to be checked by eye. Skipped where no Chrome is installed.
 */
@SpringBootTest(classes = PlansDashboardApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "plans.dashboard.lookup-cloud=false")
@DisplayName("the sse-live-page as a browser shows it: one picture per view and screen")
class SseLivePagePicturesTest {

    /** The screens of the pictures: CSS pixels, and device pixels per CSS pixel (sharp text in the report). */
    enum Screen {
        WIDE(1440, 900, 1, false),
        PHONE(390, 844, 2, true);

        final int width, height, scale;
        final boolean mobile;

        Screen(int width, int height, int scale, boolean mobile) {
            this.width = width;
            this.height = height;
            this.scale = scale;
            this.mobile = mobile;
        }

        @Override
        public String toString() {
            return name().toLowerCase() + " " + width + "px";
        }
    }

    private static ChromeDriver chrome;

    @Value("${local.server.port}")
    int port;

    @BeforeAll
    static void chrome() {
        ChromeOptions options = new ChromeOptions().addArguments("--headless=new", "--hide-scrollbars",
                "--force-color-profile=srgb", "--lang=en-US", "--no-sandbox", "--disable-dev-shm-usage");
        try {
            chrome = new ChromeDriver(options);
        } catch (RuntimeException noChrome) {
            assumeTrue(false, "no Chrome to take the pictures: " + noChrome.getMessage().lines().findFirst().orElse(""));
        }
    }

    @AfterAll
    static void quit() {
        if (chrome != null) {
            chrome.quit();
        }
    }

    static Stream<Arguments> viewsAndScreens() {
        return Arrays.stream(DashboardView.values())
                .flatMap(view -> Arrays.stream(Screen.values()).map(screen -> Arguments.of(view, screen)));
    }

    @ParameterizedTest(name = "{0} on a {1} screen")
    @MethodSource("viewsAndScreens")
    void picture(DashboardView view, Screen screen, TestReporter reporter) {
        chrome.executeCdpCommand("Emulation.setDeviceMetricsOverride", Map.of(
                "width", screen.width, "height", screen.height, "deviceScaleFactor", screen.scale,
                "mobile", screen.mobile));
        // "reduce motion": no value is caught in the middle of its split-flap turn, no bar in the middle of growing
        chrome.executeCdpCommand("Emulation.setEmulatedMedia", Map.of("features",
                List.of(Map.of("name", "prefers-reduced-motion", "value", "reduce"))));
        chrome.get("http://localhost:" + port + "/#" + view.id());
        long until = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (!live(view)) {
            assertTrue(System.nanoTime() < until, view + ": no live data in 20 s");
            sleep(100);
        }
        sleep(1500);   // a few clock ticks: the running bar has grown

        // the picture first, so a failed check below still has one: the whole page, as tall as its content
        long height = Math.max(screen.height, (Long) js("return document.documentElement.scrollHeight"));
        chrome.executeCdpCommand("Emulation.setDeviceMetricsOverride", Map.of(
                "width", screen.width, "height", height, "deviceScaleFactor", screen.scale, "mobile", screen.mobile));
        sleep(100);
        Map<String, Object> shot = chrome.executeCdpCommand("Page.captureScreenshot", Map.of("format", "png"));
        byte[] png = Base64.getDecoder().decode((String) shot.get("data"));
        reporter.publishFile(view.id() + "-" + screen.name().toLowerCase() + ".png", MediaType.parse("image/png"),
                file -> Files.write(file, png));

        // what a program can check: this view only, its tab marked, numbers everywhere, nothing wider than the screen
        for (DashboardView other : DashboardView.values()) {
            assertEquals(other == view, chrome.findElement(By.id(other.id())).isDisplayed(), other + " displayed");
        }
        WebElement tab = chrome.findElement(By.cssSelector(".tabs a[href='#" + view.id() + "']"));
        assertEquals("rgba(255, 255, 255, 1)", tab.getCssValue("color"), "the tab of the view is marked");
        String text = chrome.findElement(By.id(view.id())).getText() + "\n" + chrome.findElement(By.tagName("header")).getText();
        for (String broken : List.of("NaN", "undefined", "null", "Infinity")) {
            assertFalse(text.contains(broken), "\"" + broken + "\" on the page:\n" + text);
        }
        // a phone shows a page wider than its screen smaller, so window.innerWidth grows with it: measure by the screen
        long overflow = (Long) js("return document.documentElement.scrollWidth") - screen.width;
        assertTrue(overflow <= 0, "the page is " + overflow + "px wider than the screen: it scrolls sideways");
    }

    /** The view shows live data: the stream is open and the view has its rows (the state chart: its badges). */
    private boolean live(DashboardView view) {
        return (Boolean) js("""
                const v = document.getElementById(arguments[0]);
                return document.querySelector('.conn[data-conn=live]') !== null
                    && v.querySelectorAll('[data-key], .sc-count:not([data-zero])').length > 0
                    && !document.querySelector('[data-text=clock]').textContent.includes('—');
                """, view.id());
    }

    private static Object js(String script, Object... args) {
        return ((JavascriptExecutor) chrome).executeScript(script, args);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
