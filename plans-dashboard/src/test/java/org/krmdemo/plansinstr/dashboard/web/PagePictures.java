package org.krmdemo.plansinstr.dashboard.web;

import org.junit.jupiter.api.MediaType;
import org.junit.jupiter.api.TestReporter;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;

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
 * Headless Chrome that takes pictures of the sse-live-page for the test report: it opens a view on a screen, waits
 * for the live data, publishes a picture of the whole page, and checks what a program can check. Used by
 * {@link SseLivePagePicturesTest} (the hollow mock, as it runs) and {@link SseLivePageScenariosTest} (fixed boards).
 */
final class PagePictures implements AutoCloseable {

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

    /** Every view on every screen. */
    static Stream<Object[]> viewsAndScreens() {
        return Arrays.stream(DashboardView.values())
                .flatMap(view -> Arrays.stream(Screen.values()).map(screen -> new Object[]{view, screen}));
    }

    private final ChromeDriver chrome;

    private PagePictures(ChromeDriver chrome) {
        this.chrome = chrome;
    }

    /** A headless Chrome; the test is skipped (not failed) where none is installed. */
    static PagePictures start() {
        ChromeOptions options = new ChromeOptions().addArguments("--headless=new", "--hide-scrollbars",
                "--force-color-profile=srgb", "--lang=en-US", "--no-sandbox", "--disable-dev-shm-usage");
        try {
            return new PagePictures(new ChromeDriver(options));
        } catch (RuntimeException noChrome) {
            assumeTrue(false, "no Chrome to take the pictures: " + noChrome.getMessage().lines().findFirst().orElse(""));
            throw noChrome;
        }
    }

    @Override
    public void close() {
        chrome.quit();
    }

    /**
     * Opens {@code view} of the page at {@code pageUrl} on {@code screen}, publishes its picture as
     * {@code <name>.png}, and checks it.
     *
     * @param settle how long to wait after the live data arrived (clock ticks, a growing bar)
     */
    void take(String pageUrl, DashboardView view, Screen screen, Duration settle, String name, TestReporter reporter) {
        chrome.executeCdpCommand("Emulation.setDeviceMetricsOverride", Map.of(
                "width", screen.width, "height", screen.height, "deviceScaleFactor", screen.scale,
                "mobile", screen.mobile));
        // "reduce motion": no value is caught in the middle of its split-flap turn, no bar in the middle of growing
        chrome.executeCdpCommand("Emulation.setEmulatedMedia", Map.of("features",
                List.of(Map.of("name", "prefers-reduced-motion", "value", "reduce"))));
        chrome.get(pageUrl + "#" + view.id());
        long until = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (!live(view)) {
            assertTrue(System.nanoTime() < until, view + ": no live data in 20 s");
            sleep(100);
        }
        sleep(settle.toMillis());

        // the picture first, so a failed check below still has one: the whole page, as tall as its content
        long height = Math.max(screen.height, (Long) js("return document.documentElement.scrollHeight"));
        chrome.executeCdpCommand("Emulation.setDeviceMetricsOverride", Map.of(
                "width", screen.width, "height", height, "deviceScaleFactor", screen.scale, "mobile", screen.mobile));
        sleep(100);
        Map<String, Object> shot = chrome.executeCdpCommand("Page.captureScreenshot", Map.of("format", "png"));
        byte[] png = Base64.getDecoder().decode((String) shot.get("data"));
        reporter.publishFile(name + ".png", MediaType.parse("image/png"), file -> Files.write(file, png));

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

    private Object js(String script, Object... args) {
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
