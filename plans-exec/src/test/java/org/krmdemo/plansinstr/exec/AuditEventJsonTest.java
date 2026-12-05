package org.krmdemo.plansinstr.exec;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.events.AuditEvent;
import org.krmdemo.plansinstr.core.model.events.BalanceAuditEvent;
import org.krmdemo.plansinstr.core.model.events.CheckHighAuditEvent;
import org.krmdemo.plansinstr.core.model.events.CheckOneAuditEvent;
import org.krmdemo.plansinstr.core.model.events.PositionsAuditEvent;
import org.krmdemo.plansinstr.core.model.events.SweptAmountAuditEvent;
import org.krmdemo.plansinstr.core.model.events.UnknownAuditEvent;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.krmdemo.plansinstr.exec.TestPlans.amt;
import static org.krmdemo.plansinstr.exec.TestPlans.at;
import static org.krmdemo.plansinstr.exec.TestPlans.scheduled;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuditEventJsonTest {

    /** No registration: the sealed AuditEvent lists its subtypes itself. */
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    @DisplayName("PlanExecution with its events survives a JSON round trip")
    void planExecutionRoundTrip() {
        PlanExecution checked = CheckOneAuditEvent.passed(at(1)).applyTo(scheduled());
        PlanExecution out = checked.applyAll(List.of(
                BalanceAuditEvent.fetched(at(2), checked, amt("730.25")),
                PositionsAuditEvent.fetched(at(3), AuditStatus.HIGH_BALANCE, amt("2500.00"), amt("10000.00")),
                CheckHighAuditEvent.passed(at(4)),
                new SweptAmountAuditEvent(AuditEvent.Timeline.at(at(5)), AuditStatus.SWEPT_OUT, amt("230.25"), null)));

        PlanExecution back = json.readValue(json.writeValueAsString(out), PlanExecution.class);

        assertEquals(out, back);
        assertEquals(back, back.replay());
        assertEquals("7500.00", back.sweptOutMax().toPlainString());
        assertEquals(AuditStatus.SWEPT_OUT, back.auditStatus());
        assertEquals("230.25", back.sweptAmt().toPlainString());
    }

    @Test
    @DisplayName("the type name is written exactly once per event, first")
    void typeNameWrittenOnce() {
        String text = json.writeValueAsString(
                PositionsAuditEvent.fetched(at(1), AuditStatus.LOW_BALANCE, amt("730.25"), amt("10000.00")));

        assertTrue(text.startsWith("{\"__eventType__\":\"POSITIONS\""), text);
        assertTrue(!text.contains("sweptInMax") && !text.contains("sweptOutMax"), "calculated: " + text);
        assertEquals(1, occurrences(text, "__eventType__"), text);
        assertTrue(text.contains("730.25"), "BigDecimal keeps its scale: " + text);
    }

    @Test
    @DisplayName("every event writes its timeline: processing begin and end, and every attempt")
    void timelineIsWritten() {
        AuditEvent.Timeline timeline = new AuditEvent.Timeline(at(1), at(30), List.of(
                new AuditEvent.Attempt(at(1), at(3), at(10)),
                new AuditEvent.Attempt(at(20), at(20), at(30))));
        AuditEvent event = CheckOneAuditEvent.passed(at(1)).withTimeline(timeline);

        String text = json.writeValueAsString(event);
        assertTrue(text.contains("\"timeline\":{\"processingBegin\""), text);
        assertTrue(text.contains("\"attempts\":[{\"attemptBegin\""), text);
        assertTrue(!text.contains("\"at\""), "at() is calculated, not written: " + text);
        for (String calculated : List.of("retries", "Delay", "Duration")) {
            assertTrue(!text.contains(calculated), calculated + " is calculated, not written: " + text);
        }

        AuditEvent back = json.readValue(text, AuditEvent.class);
        assertEquals(event, back);
        assertEquals(1, back.timeline().retries());
        assertEquals(at(30), back.at());
    }

    @Test
    @DisplayName("an unregistered event type is read as UnknownAuditEvent and written back unchanged")
    void unknownEventIsLossless() {
        String newer = """
                {"__eventType__":"FX_RATE","at":"2026-11-15T14:00:05Z","rate":1.0825,
                 "note":null,"legs":[{"ccy":"EUR"},{"ccy":"USD"}]}""";
        String withUnknown = """
                {"auditEvents":[
                  {"__eventType__":"CHECK_ONE",
                   "timeline":{"processingBegin":"2026-11-15T14:00:00Z","processingEnd":"2026-11-15T14:00:01Z",
                               "attempts":[{"attemptBegin":"2026-11-15T14:00:00Z",
                                            "exchangeBegin":"2026-11-15T14:00:00.200Z",
                                            "attemptEnd":"2026-11-15T14:00:01Z"}]},
                   "status":"CHECK_ONE_PASSED"},
                  %s
                ]}""".formatted(newer);

        Map<String, List<AuditEvent>> read = json.readValue(withUnknown, new TypeReference<>() { });
        List<AuditEvent> events = read.get("auditEvents");
        assertInstanceOf(CheckOneAuditEvent.class, events.get(0));
        UnknownAuditEvent unknown = assertInstanceOf(UnknownAuditEvent.class, events.get(1));
        assertEquals("FX_RATE", unknown.eventType());

        String written = json.writeValueAsString(unknown);
        assertEquals(json.readTree(newer), json.readTree(written));
        assertEquals(1, occurrences(written, "__eventType__"), written);
    }

    private static int occurrences(String text, String token) {
        return text.split(token, -1).length - 1;
    }
}
