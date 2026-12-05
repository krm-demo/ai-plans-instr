package org.krmdemo.plansinstr.dashboard.scripts;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.krmdemo.plansinstr.dashboard.PlansDashboardApplication;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

import java.net.ServerSocket;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The read-only dashboard scripts against the real sse-app: started on a random port, the scripts reach it through
 * {@code DASHBOARD_URL}, as they reach https://plans-dashboard.krm-demo.org/ from a terminal.
 */
@SpringBootTest(classes = PlansDashboardApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"plans.dashboard.mock.tick=50ms", "plans.dashboard.lookup-cloud=false"})
@DisplayName("dashboard scripts against the running sse-app")
class DashboardScriptsTest {

    @Autowired
    Environment environment;

    private Map<String, String> env;

    @BeforeEach
    void dashboardUrl() {
        ScriptRunner.assumeCommands("bash", "curl", "jq", "sed");
        env = Map.of("DASHBOARD_URL", "http://localhost:" + environment.getProperty("local.server.port") + "/");
    }

    @Test
    @DisplayName("dashboard-status.sh: the build, the health, and a described line for every method and path")
    void status() throws Exception {
        ScriptRunner.Result r = ScriptRunner.run("dashboard-status.sh", env);
        assertEquals(0, r.exitCode(), r.shown());
        assertTrue(r.output().contains("up: " + env.get("DASHBOARD_URL")), r.shown());
        assertTrue(r.output().contains("health   UP"), r.shown());
        assertTrue(line("GET", "/").matcher(r.output()).find(), "GET / is listed: " + r.shown());
        assertTrue(line("GET", "/sse-live-page").matcher(r.output()).find(), "GET /sse-live-page is listed: " + r.shown());
        assertTrue(line("POST", "/sse-live-page").matcher(r.output()).find(), "POST /sse-live-page is listed: " + r.shown());
        assertTrue(line("GET", "/sse-live-page/events").matcher(r.output()).find(), "GET /sse-live-page/events is listed: " + r.shown());
        assertTrue(line("GET", "/actuator/mappings").matcher(r.output()).find(), r.shown());
        assertFalse(r.output().contains("(no description"), "every endpoint is described: " + r.shown());
    }

    @Test
    @DisplayName("dashboard-status.sh --session new: a short SSE connection, then POST /sse-live-page tells what it was sent")
    void sessionNew() throws Exception {
        ScriptRunner.Result r = ScriptRunner.run("dashboard-status.sh", env, "--session", "new");
        assertEquals(0, r.exitCode(), r.shown());
        var opened = Pattern.compile("a new SSE session for 4 seconds: ([0-9a-f-]{36})").matcher(r.output());
        assertTrue(opened.find(), r.shown());
        assertTrue(r.output().contains("\"id\": \"" + opened.group(1) + "\""), "the status of that session: " + r.shown());
        var sent = Pattern.compile("\"eventsSent\": (\\d+)").matcher(r.output());
        assertTrue(sent.find() && Long.parseLong(sent.group(1)) > 0, "it was sent events: " + r.shown());
        assertTrue(r.output().contains("\"snapshot\": 1"), "the first one a snapshot: " + r.shown());
    }

    @Test
    @DisplayName("dashboard-status.sh --session with an unknown id: the 404 of POST /sse-live-page, shown as it is")
    void sessionUnknown() throws Exception {
        ScriptRunner.Result r = ScriptRunner.run("dashboard-status.sh", env, "--session", "nope");
        assertTrue(r.output().contains("no SSE session nope"), r.shown());
    }

    @Test
    @DisplayName("dashboard-wake-up.sh --status: up, with what runs")
    void wakeUpStatus() throws Exception {
        ScriptRunner.Result r = ScriptRunner.run("dashboard-wake-up.sh", env, "--status");
        assertEquals(0, r.exitCode(), r.shown());
        assertTrue(r.output().contains("up: "), r.shown());
        assertTrue(r.output().contains("running  local"), "the runtime-info of /info: " + r.shown());
    }

    @Test
    @DisplayName("both scripts on a port where nothing answers: down, exit code 1")
    void down() throws Exception {
        int port;
        try (ServerSocket free = new ServerSocket(0)) {
            port = free.getLocalPort();
        }
        Map<String, String> nowhere = Map.of("DASHBOARD_URL", "http://localhost:" + port + "/");
        ScriptRunner.Result status = ScriptRunner.run("dashboard-wake-up.sh", nowhere, "--status");
        assertEquals(1, status.exitCode(), status.shown());
        assertTrue(status.output().contains("down: "), status.shown());
        ScriptRunner.Result dump = ScriptRunner.run("dashboard-status.sh", nowhere);
        assertEquals(1, dump.exitCode(), dump.shown());
        assertTrue(dump.output().contains("down: "), dump.shown());
    }

    @Test
    @DisplayName("an unknown option: a hint to --help, exit code 1")
    void unknownOption() throws Exception {
        ScriptRunner.Result r = ScriptRunner.run("dashboard-status.sh", env, "--bogus");
        assertEquals(1, r.exitCode(), r.shown());
        assertTrue(r.output().contains("unknown option --bogus"), r.shown());
    }

    /** A line of dashboard-status.sh: "  POST /   the status …". */
    private static Pattern line(String method, String path) {
        return Pattern.compile("(?m)^\\s+" + method + "\\s+" + Pattern.quote(path) + "\\s{2,}\\S");
    }
}
