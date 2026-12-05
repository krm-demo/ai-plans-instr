package org.krmdemo.plansinstr.dashboard.board;

import org.krmdemo.plansinstr.core.model.TimeSlot;
import org.krmdemo.plansinstr.dashboard.model.ExecutionPhase;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView.Delay;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns an {@link ExecutionView} into the {@link RowModel} the page binds. All formatting
 * happens here, in Java.
 *
 * <p>Times on the Time-Line are seconds since {@code origin}, so the numbers stay small.
 * Waits go into fixed slots ({@value #THROTTLE_SLOTS} throttle, {@value #RETRY_SLOTS} retry),
 * because the page has one placeholder per slot; extra waits of a kind are not drawn (the
 * retry count still counts them).
 */
public final class RowRenderer {

    /** Throttle waits drawn per execution. */
    public static final int THROTTLE_SLOTS = 2;
    /** Retry waits drawn per execution. */
    public static final int RETRY_SLOTS = 3;

    private static final DateTimeFormatter HMS = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter DAY_HM = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.US);

    private final ZoneId zone;
    private final Instant origin;

    public RowRenderer(ZoneId zone, Instant origin) {
        this.zone = zone;
        this.origin = origin;
    }

    /** Seconds since the origin: the Time-Line's coordinate. */
    public double seconds(Instant at) {
        return Duration.between(origin, at).toMillis() / 1000.0;
    }

    /** A clock text: "Tue 1 Dec, 09:15". */
    public String clockText(Instant at) {
        return DAY_HM.format(at.atZone(zone));
    }

    /** A time of day: "09:15:30". */
    public String timeText(Instant at) {
        return at == null ? "" : HMS.format(at.atZone(zone));
    }

    /** An amount in a currency: "$12,500.00"; empty for {@code null}. */
    public static String money(BigDecimal amount, Currency currency) {
        if (amount == null) {
            return "";
        }
        NumberFormat format = NumberFormat.getCurrencyInstance(Locale.US);
        format.setCurrency(currency);
        return format.format(amount);
    }

    /** A duration: "45s", "3m 05s", "1h 02m". */
    public static String duration(Duration d) {
        long s = d.toSeconds();
        if (s < 60) {
            return s + "s";
        }
        if (s < 3600) {
            return "%dm %02ds".formatted(s / 60, s % 60);
        }
        return "%dh %02dm".formatted(s / 3600, (s % 3600) / 60);
    }

    /**
     * How far into its {@link TimeSlot} an execution is due: {@code +47:12} (minutes and seconds; a slot is two hours,
     * so up to {@code +119:59}).
     */
    public static String slotOffset(Instant scheduledAt) {
        long s = TimeSlot.offsetOf(scheduledAt).toSeconds();
        return "+%02d:%02d".formatted(s / 60, s % 60);
    }

    /** The tooltip of the time slot: {@code slot #7: 14:00–16:00 UTC · due 14:47:12 UTC (+47:12)}. */
    static String slotTip(Instant scheduledAt) {
        TimeSlot slot = TimeSlot.of(scheduledAt);
        java.time.LocalTime begin = java.time.LocalTime.MIDNIGHT.plus(TimeSlot.LENGTH.multipliedBy(slot.index()));
        return "slot %s: %s–%s UTC · due %s UTC (%s)".formatted(slot, begin, begin.plus(TimeSlot.LENGTH),
                HMS.withZone(java.time.ZoneOffset.UTC).format(scheduledAt), slotOffset(scheduledAt));
    }

    public RowModel render(ExecutionView v) {
        Currency cur = v.plan().currency();
        ExecutionView.Amounts a = v.amounts();
        ExecutionPhase phase = v.phase();

        Map<String, String> text = new LinkedHashMap<>();
        text.put("plan", v.plan().title());
        text.put("planName", v.plan().name());
        text.put("planRoute", v.plan().accounts());
        text.put("slot", TimeSlot.label(v.scheduledAt()));
        text.put("slotOffset", slotOffset(v.scheduledAt()));
        text.put("slotTip", slotTip(v.scheduledAt()));
        text.put("status", v.auditStatus().name());
        text.put("phase", phase.label());
        text.put("scheduled", timeText(v.scheduledAt()));
        text.put("started", timeText(v.startedAt()));
        text.put("retries", Integer.toString(v.retries()));
        text.put("totalSwept", money(a.totalSwept(), cur));
        text.put("x", money(a.currentBalance(), cur));
        text.put("a", money(a.sweptInMax(), cur));
        text.put("l", money(a.sweptOutMax(), cur));
        text.put("band", band(v.plan(), cur));
        text.put("duration", switch (phase) {
            case TO_BE_EXECUTED -> "due " + timeText(v.scheduledAt());
            case BEING_EXECUTED -> "running";
            case EXECUTED -> duration(v.durationAt(v.finishedAt()));
        });
        // the Main view has its own column for the scheduled time: no "due …" there
        text.put("took", switch (phase) {
            case TO_BE_EXECUTED -> "waiting";
            case BEING_EXECUTED -> "running";
            case EXECUTED -> duration(v.durationAt(v.finishedAt()));
        });
        text.put("scaleTip", scaleTip(text));

        Map<String, Double> vars = new LinkedHashMap<>();
        vars.put("x", number(a.currentBalance()));
        vars.put("a", number(a.sweptInMax()));
        vars.put("l", number(a.sweptOutMax()));
        vars.put("tmin", number(v.plan().thresholdMin()));
        vars.put("tmax", number(v.plan().thresholdMax()));
        vars.put("due", seconds(v.scheduledAt()));
        vars.put("s", v.startedAt() == null ? null : seconds(v.startedAt()));
        vars.put("e", v.finishedAt() == null ? null : seconds(v.finishedAt()));
        slots(vars, "t", THROTTLE_SLOTS, v.delays(), Delay.Kind.THROTTLE);
        slots(vars, "r", RETRY_SLOTS, v.delays(), Delay.Kind.RETRY);

        return new RowModel(v.executionId().toString(), v.plan().planId().toString(),
                v.auditStatus().name(), phase.name(), text, vars);
    }

    private void slots(Map<String, Double> vars, String prefix, int count, List<Delay> delays, Delay.Kind kind) {
        List<Delay> ofKind = delays.stream().filter(d -> d.kind() == kind).toList();
        for (int i = 0; i < count; i++) {
            Delay d = i < ofKind.size() ? ofKind.get(i) : null;
            vars.put(prefix + i + "s", d == null ? null : seconds(d.from()));
            vars.put(prefix + i + "e", d == null ? null : seconds(d.to()));
        }
    }

    /** The hover text of an Amount-Scale track: every amount of the row with its name. */
    private static String scaleTip(Map<String, String> text) {
        StringBuilder tip = new StringBuilder();
        for (String[] kv : new String[][]{{"x", "balance x"}, {"a", "swept-in max A"}, {"l", "swept-out max L"},
                {"band", "threshold band"}, {"totalSwept", "total swept"}}) {
            String value = text.get(kv[0]);
            if (value != null && !value.isEmpty()) {
                tip.append(tip.isEmpty() ? "" : "\n").append(kv[1]).append(": ").append(value);
            }
        }
        return tip.toString();
    }

    /** A short amount for an axis: "$0", "$2.5k", "−$5k", "$1.2M". */
    public static String compactMoney(double amount, Currency currency) {
        double abs = Math.abs(amount);
        String number = abs >= 1_000_000 ? trim(abs / 1_000_000) + "M"
                : abs >= 1_000 ? trim(abs / 1_000) + "k"
                : trim(abs);
        return (amount < 0 && !number.equals("0") ? "\u2212" : "") + currency.getSymbol(Locale.US) + number;
    }

    private static String trim(double v) {
        return BigDecimal.valueOf(v).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String band(ExecutionView.PlanRef plan, Currency cur) {
        if (plan.thresholdMin() == null && plan.thresholdMax() == null) {
            return "";
        }
        return money(plan.thresholdMin(), cur) + " … " + money(plan.thresholdMax(), cur);
    }

    private static Double number(BigDecimal amount) {
        return amount == null ? null : amount.doubleValue();
    }
}
