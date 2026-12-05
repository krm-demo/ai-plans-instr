package org.krmdemo.plansinstr.dashboard.scripts;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The guard of the scripts that run the dashboard workflows ({@code dashboard-go-sleep.sh},
 * {@code dashboard-wake-up.sh}): never a second run of a workflow that is already under way. A fake {@code gh} on the
 * PATH answers as GitHub would and writes down what it was asked to start and watch; nothing reaches GitHub or AWS.
 */
@DisplayName("dashboard scripts: a workflow under way is watched, never started twice")
class DashboardScriptsGuardTest {

    /** The fake gh: run 4711 is under way for the workflows in $GH_RUNNING; a new run gets 4712. */
    private static final String FAKE_GH = """
            #!/usr/bin/env bash
            echo "gh $*" >> "$GH_LOG"
            wf=""; prev=""
            for a in "$@"; do [ "$prev" = "--workflow" ] && wf=$a; prev=$a; done
            case "$1 $2" in
              "api "*)        [ -z "${GH_OFFLINE:-}" ] || exit 1 ;;
              "workflow run") echo started > "$GH_STATE.$3" ;;
              "run watch")    exit 0 ;;
              "run list")
                case "$*" in
                  *databaseId,status*) case ",$GH_RUNNING," in *",$wf,"*) echo 4711 ;; esac ;;
                  *"--limit 1"*)        echo 4700 ;;
                  *)                    [ -f "$GH_STATE.$wf" ] && echo 4712 ;;
                esac ;;
            esac
            exit 0
            """;

    @TempDir
    Path tmp;

    private Map<String, String> env;
    private Path log;

    @BeforeEach
    void fakeGh() throws Exception {
        ScriptRunner.assumeCommands("bash", "curl", "sed");
        Path bin = Files.createDirectories(tmp.resolve("bin"));
        Path gh = Files.writeString(bin.resolve("gh"), FAKE_GH);
        Files.setPosixFilePermissions(gh, PosixFilePermissions.fromString("rwxr-xr-x"));
        log = tmp.resolve("gh.log");
        Files.writeString(log, "");
        int nowhere;
        try (ServerSocket free = new ServerSocket(0)) {
            nowhere = free.getLocalPort();
        }
        env = new HashMap<>(Map.of(
                "PATH", bin + File.pathSeparator + System.getenv("PATH"),
                "TMPDIR", tmp.toString(),                                      // the scripts' lock lives here
                "GH_LOG", log.toString(),
                "GH_STATE", tmp.resolve("state").toString(),
                "GH_RUNNING", "",
                "DASHBOARD_URL", "http://localhost:" + nowhere + "/"));         // the page sleeps
    }

    private List<String> asked() throws Exception {
        return Files.readAllLines(log);
    }

    private long started(String workflow) throws Exception {
        return asked().stream().filter(l -> l.startsWith("gh workflow run " + workflow)).count();
    }

    @Test
    @DisplayName("go-sleep with nothing under way: one run started, then watched to its end")
    void startsOne() throws Exception {
        ScriptRunner.Result r = ScriptRunner.run("dashboard-go-sleep.sh", env);
        assertEquals(0, r.exitCode(), r.shown());
        assertEquals(1, started("dashboard-go-sleep.yml"), "gh was asked: " + asked());
        assertTrue(r.output().contains("started dashboard-go-sleep"), r.shown());
        assertTrue(r.output().contains("actions/runs/4712"), "the new run: " + r.shown());
        assertTrue(asked().contains("gh run watch 4712 -R krm-demo/ai-plans-instr --interval 5 --exit-status"), "" + asked());
    }

    @Test
    @DisplayName("go-sleep while a go-sleep is under way: that run is watched, none is started")
    void watchesTheOneUnderWay() throws Exception {
        env.put("GH_RUNNING", "dashboard-go-sleep.yml");
        ScriptRunner.Result r = ScriptRunner.run("dashboard-go-sleep.sh", env);
        assertEquals(0, r.exitCode(), r.shown());
        assertEquals(0, started("dashboard-go-sleep.yml"), "gh was asked: " + asked());
        assertTrue(r.output().contains("already under way"), r.shown());
        assertTrue(r.output().contains("actions/runs/4711"), r.shown());
    }

    @Test
    @DisplayName("wake-up while a deploy runs: it says so, and starts its own run to follow it")
    void saysWhatRunsFirst() throws Exception {
        env.put("GH_RUNNING", "dashboard-deploy.yml");
        ScriptRunner.Result r = ScriptRunner.run("dashboard-wake-up.sh", env);
        assertEquals(1, started("dashboard-wake-up.yml"), "gh was asked: " + asked());
        assertTrue(r.output().contains("these dashboard workflows run first"), r.shown());
        assertTrue(r.output().contains("dashboard-deploy https://github.com/krm-demo/ai-plans-instr/actions/runs/4711"),
                r.shown());
        // the fake run woke nothing up: the page still does not answer, and the script says so
        assertEquals(1, r.exitCode(), r.shown());
        assertTrue(r.output().contains("the page does not answer"), r.shown());
    }

    @Test
    @DisplayName("a lock left behind by a script that died: taken over at once, and removed at the end")
    void staleLock() throws Exception {
        Process gone = new ProcessBuilder("true").start();
        gone.waitFor();
        Path lock = Files.createDirectories(tmp.resolve("dashboard-go-sleep.lock"));
        Files.writeString(lock.resolve("pid"), gone.pid() + "\n");
        long t0 = System.nanoTime();
        ScriptRunner.Result r = ScriptRunner.run("dashboard-go-sleep.sh", env);
        assertEquals(0, r.exitCode(), r.shown());
        assertEquals(1, started("dashboard-go-sleep.yml"), "gh was asked: " + asked());
        assertTrue(System.nanoTime() - t0 < 20_000_000_000L, "it waited for a dead script");
        assertFalse(Files.exists(lock), "the lock is left behind");
    }

    @Test
    @DisplayName("gh that cannot reach the repository: a hint to gh auth login, nothing started")
    void ghOffline() throws Exception {
        env.put("GH_OFFLINE", "yes");
        ScriptRunner.Result r = ScriptRunner.run("dashboard-go-sleep.sh", env);
        assertEquals(1, r.exitCode(), r.shown());
        assertTrue(r.output().contains("gh auth login"), r.shown());
        assertFalse(asked().stream().anyMatch(l -> l.startsWith("gh workflow run")), "" + asked());
    }
}
