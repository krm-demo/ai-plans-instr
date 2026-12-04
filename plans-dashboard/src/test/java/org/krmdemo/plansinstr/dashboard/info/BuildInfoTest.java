package org.krmdemo.plansinstr.dashboard.info;

import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.time.Instant;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuildInfoTest {

    private static Properties props(String text) throws Exception {
        Properties p = new Properties();
        p.load(new StringReader(text));
        return p;
    }

    @Test
    void fromWhatThToolRenders() throws Exception {
        BuildInfo b = BuildInfo.fromProperties(props("""
                repo=krm-demo/ai-plans-instr
                server-url=https://github.com
                ref-type=branch
                ref=main
                sha=9174b7c0123456789abcdef0123456789abcdef0
                commit-time=2026-12-04T11:07:00-05:00
                commit-subject=plans-dashboard: name the page
                workflow=dashboard-deploy
                run-id=47355306104
                run-number=12
                run-attempt=1
                built-at=2026-12-04T16:08:00Z
                built-with=th-tool · Java 25
                """), null);
        assertTrue(b.isCi());
        assertEquals("9174b7c", b.shortSha());
        assertEquals("ai-plans-instr", b.repoName());
        assertEquals("https://github.com/krm-demo/ai-plans-instr/tree/main", b.refUrl());
        assertEquals("https://github.com/krm-demo/ai-plans-instr/commit/9174b7c0123456789abcdef0123456789abcdef0", b.commitUrl());
        assertEquals("https://github.com/krm-demo/ai-plans-instr/actions/runs/47355306104", b.runUrl());
        assertEquals(Instant.parse("2026-12-04T16:07:00Z"), b.commitTime());
        assertEquals(Instant.parse("2026-12-04T16:08:00Z"), b.builtAt());
        assertEquals("9174b7c0123456789abcdef0123456789abcdef0/47355306104/1", b.id());
    }

    @Test
    void aTagLinksToItsRelease() throws Exception {
        BuildInfo b = BuildInfo.fromProperties(props("ref-type=tag\nref=v1.2.0\nsha=abc\nrun-id=7\nrun-attempt=2\n"), null);
        assertEquals("https://github.com/krm-demo/ai-plans-instr/releases/tag/v1.2.0", b.refUrl());
        assertEquals("https://github.com/krm-demo/ai-plans-instr/actions/runs/7/attempts/2", b.runUrl());
    }

    @Test
    void withoutBuildInfoItIsALocalBuild() {
        Instant maven = Instant.parse("2026-12-04T10:00:00Z");
        BuildInfo b = BuildInfo.fromClasspath(maven);   // the tests have no rendered build-info
        assertFalse(b.isCi());
        assertEquals("local", b.id());
        assertEquals(maven, b.builtAt());
        assertEquals("", b.runUrl());
    }

    @Test
    void timesInTheirUsualForms() {
        Instant t = Instant.parse("2026-12-04T16:08:00Z");
        assertEquals(t, BuildInfo.instant("2026-12-04T16:08:00Z"));
        assertEquals(t, BuildInfo.instant("2026-12-04T11:08:00-05:00"));
        assertEquals(t, BuildInfo.instant("2026-12-04T11:08-05:00[America/New_York]"));
        assertEquals(t, BuildInfo.instant("2026-12-04T16:08:00"));
        assertNull(BuildInfo.instant("Fri 4 Dec"));
        assertNull(BuildInfo.instant(""));
    }
}
