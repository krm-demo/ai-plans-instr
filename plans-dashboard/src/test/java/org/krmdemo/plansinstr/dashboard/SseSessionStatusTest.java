package org.krmdemo.plansinstr.dashboard;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code POST /sse-live-page}: the status of one SSE session, named by the id its first event carries. */
@SpringBootTest(properties = {"plans.dashboard.mock.tick=50ms", "plans.dashboard.lookup-cloud=false"})
class SseSessionStatusTest {

    private static final Pattern SESSION = Pattern.compile("\"session\":\"([0-9a-f-]{36})\"");

    @Autowired
    ApplicationContext context;

    private WebTestClient client() {
        return WebTestClient.bindToApplicationContext(context).configureClient()
                .responseTimeout(Duration.ofSeconds(10)).build();
    }

    @Test
    void theFirstEventNamesTheSessionAndPostGivesItsStatus() {
        ServerSentEvent<String> first = client().get().uri("/sse-live-page/events").accept(MediaType.TEXT_EVENT_STREAM).exchange()
                .expectStatus().isOk()
                .returnResult(new ParameterizedTypeReference<ServerSentEvent<String>>() {
                })
                .getResponseBody().filter(e -> e.event() != null).blockFirst(Duration.ofSeconds(10));
        assertNotNull(first);
        Matcher m = SESSION.matcher(first.data());
        assertTrue(m.find(), "the snapshot names its session: " + first.data().substring(0, 200));
        String id = m.group(1);

        String status = client().post().uri("/sse-live-page?session=" + id).exchange()
                .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
        assertNotNull(status);
        assertTrue(status.contains("\"id\":\"" + id + "\""), status);
        assertTrue(status.contains("\"eventsSent\":"), status);
        assertTrue(status.contains("\"snapshot\":1"), status);
        assertTrue(status.contains("\"build\":") && status.contains("\"runtime\":"), status);

        String asForm = client().post().uri("/sse-live-page").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .bodyValue("session=" + id).exchange()
                .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
        assertTrue(asForm != null && asForm.contains(id), "the id as a form field too");
    }

    @Test
    void theActuatorListsBothMethodsOfThePage() {
        String mappings = client().get().uri("/actuator/mappings").exchange()
                .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
        assertNotNull(mappings);
        assertTrue(mappings.contains("\"methods\":[\"POST\"]"), "POST /sse-live-page in the mappings");
        assertTrue(mappings.contains("\"methods\":[\"GET\"]"), "GET /sse-live-page in the mappings");
    }

    @Test
    void withoutOrWithAnUnknownSession() {
        String missing = client().post().uri("/sse-live-page").exchange()
                .expectStatus().isBadRequest().expectBody(String.class).returnResult().getResponseBody();
        assertTrue(missing != null && missing.contains("is required"), missing);
        String unknown = client().post().uri("/sse-live-page?session=nope").exchange()
                .expectStatus().isNotFound().expectBody(String.class).returnResult().getResponseBody();
        assertTrue(unknown != null && unknown.contains("no SSE session nope"), unknown);
    }
}
