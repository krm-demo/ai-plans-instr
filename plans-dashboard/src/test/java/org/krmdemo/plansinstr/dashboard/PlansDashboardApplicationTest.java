package org.krmdemo.plansinstr.dashboard;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {"plans.dashboard.mock.tick=50ms", "plans.dashboard.lookup-cloud=false"})
class PlansDashboardApplicationTest {

    @Autowired
    ApplicationContext context;

    private WebTestClient client() {
        return WebTestClient.bindToApplicationContext(context).configureClient()
                .responseTimeout(Duration.ofSeconds(10)).build();
    }

    @Test
    void theRootLeadsToThePageWithItsQuery() {
        client().get().uri("/").exchange()
                .expectStatus().isFound().expectHeader().location("/sse-live-page");
        client().get().uri("/?range=week").exchange()
                .expectStatus().isFound().expectHeader().location("/sse-live-page?range=week");
    }

    @Test
    void thePageHasTheFourViews() {
        String html = client().get().uri("/sse-live-page").exchange()
                .expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody();
        assertNotNull(html);
        for (String id : new String[] {"main", "scale", "timeline", "chart"}) {
            assertTrue(html.contains("id=\"" + id + "\""), id);
            assertTrue(html.contains("href=\"#" + id + "\""), "tab " + id);
            assertTrue(html.contains("body:has(#" + id + ":target) #" + id), "rule of " + id);
        }
        assertTrue(html.contains("data-count=\"SWEPT_IN\""), "state chart with badges");
        assertTrue(html.contains("body:not(:has(.view:target)) #main"), "main is the default");
        assertTrue(!html.contains("body:not(:has(.view:target)) #scale"), "only one default");
        assertTrue(html.contains("var(--t0s)"), "slot rules rendered");
        assertTrue(html.contains("data-lane="), "lanes of the mock's plans");
        assertTrue(html.contains("Plan-Execution Dashboard"), "the title");
        assertTrue(html.contains("class=\"info\"") && html.contains("data-build=\"local\""), "the footer, a local build");
        assertTrue(html.contains("https://github.com/krm-demo/ai-plans-instr"), "the GitHub link");
        assertTrue(html.contains("data-text=\"fromDay\""), "the default range: the last day");
        assertTrue(html.contains("href=\"/sse-live-page?range=hour\""), "the range links");
        assertTrue(html.contains("data-events=\"/sse-live-page/events\""), "the stream of the page");
    }

    @Test
    void anotherRangeAndTheInfo() {
        String html = client().get().uri("/sse-live-page?range=week").exchange()
                .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
        assertNotNull(html);
        assertTrue(html.contains("data-text=\"fromWeek\""), "the last week");
        String info = client().get().uri("/info").exchange()
                .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
        assertNotNull(info);
        assertTrue(info.contains("\"platform\":\"local\""), info);
        assertTrue(info.contains("\"repository\":\"https://github.com/krm-demo/ai-plans-instr\""), info);
    }

    @Test
    void theActuatorTellsHealthInfoAndMappingsOnly() {
        client().get().uri("/actuator/health").exchange()
                .expectStatus().isOk().expectBody().jsonPath("$.status").isEqualTo("UP");
        client().get().uri("/actuator/info").exchange()
                .expectStatus().isOk().expectBody().jsonPath("$.java").exists();
        String mappings = client().get().uri("/actuator/mappings").exchange()
                .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
        assertNotNull(mappings);
        for (String path : new String[] {"\"/\"", "\"/sse-live-page\"", "\"/sse-live-page/events\"", "\"/info\"", "\"/actuator/health\""}) {
            assertTrue(mappings.contains(path), path);
        }
        for (String hidden : new String[] {"/actuator/env", "/actuator/beans", "/actuator/heapdump"}) {
            client().get().uri(hidden).exchange().expectStatus().isNotFound();
        }
    }

    @Test
    void anUnknownPathGetsTheErrorPageWithTheFooter() {
        String html = client().get().uri("/nowhere").accept(org.springframework.http.MediaType.TEXT_HTML).exchange()
                .expectStatus().isNotFound().expectBody(String.class).returnResult().getResponseBody();
        assertNotNull(html);
        assertTrue(html.contains("404"), html);
        assertTrue(html.contains("class=\"info\""), "the footer on the error page");
    }

    @Test
    void theStreamStartsWithASnapshot() {
        Flux<ServerSentEvent<String>> events = client().get().uri("/sse-live-page/events")
                .accept(MediaType.TEXT_EVENT_STREAM).exchange()
                .expectStatus().isOk()
                .returnResult(new ParameterizedTypeReference<ServerSentEvent<String>>() {
                })
                .getResponseBody();
        StepVerifier.create(events.filter(e -> e.event() != null).take(2))
                .assertNext(first -> {
                    assertEquals("snapshot", first.event());
                    assertTrue(first.data().contains("\"rows\":[{"), first.data());
                    assertTrue(first.data().contains("\"phase\":\""), "phase of a row");
                    assertTrue(first.data().contains("\"auditStatus\":\""), "status of a row");
                    assertTrue(first.data().contains("\"scheduledAt\":\"2026-"), "times as ISO-8601");
                })
                .assertNext(next -> assertTrue(
                        next.event().equals("clock") || next.event().equals("execution") || next.event().equals("summary"),
                        next.event()))
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }
}
