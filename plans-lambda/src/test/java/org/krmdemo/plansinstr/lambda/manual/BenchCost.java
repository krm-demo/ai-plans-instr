package org.krmdemo.plansinstr.lambda.manual;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What a run costs in AWS: an estimate from the operations that the run actually made, for the
 * section "What this run cost" of {@link BenchReport}.
 *
 * <p>Prices: on-demand, us-east-1, from the AWS Price List API on 2026-12-04. Other regions
 * cost about the same or a little more. Free tiers are not subtracted.
 */
final class BenchCost {

    static final String PRICES_OF = "us-east-1 on-demand prices of 2026-12-04";

    // Aurora Serverless v2 PostgreSQL
    static final double AURORA_ACU_HOUR = 0.12;
    static final double AURORA_IO_PER_MILLION = 0.20;
    static final double AURORA_STORAGE_GB_MONTH = 0.10;
    /** SecondsUntilAutoPause of infra/manual-tests.yaml: Aurora stays up this long after the run. */
    static final double AURORA_IDLE_AFTER_RUN_S = 900;
    static final double PUBLIC_IPV4_HOUR = 0.005;
    static final double SECRET_MONTH = 0.40;

    // DynamoDB on demand
    static final double DDB_WRITE_PER_MILLION = 0.625;
    static final double DDB_READ_PER_MILLION = 0.125;
    /** A write touches the table and both indexes (byUser, byDda; projection ALL): 3 write units for an item up to 1 KB. */
    static final int DDB_WRU_PER_WRITE = 3;
    /** A query returns ten plans (about 10 KB), eventually consistent: 3 × 4 KB / 2. */
    static final double DDB_RRU_PER_QUERY = 1.5;

    // S3 Standard
    static final double S3_PUT_PER_THOUSAND = 0.005;
    static final double S3_GET_PER_THOUSAND = 0.0004;

    private BenchCost() {
    }

    /** The Markdown section; empty when no cloud target ran. */
    static String markdown(List<BenchReport.Result> results) {
        List<BenchReport.Result> cloud = results.stream().filter(r -> r.kind() == BenchTarget.Kind.CLOUD).toList();
        if (cloud.isEmpty()) {
            return "";
        }
        StringBuilder md = new StringBuilder();
        md.append("### What this run cost in AWS (estimate)\n\n");
        md.append("Worked out from the operations above, at ").append(PRICES_OF)
          .append(". The local targets cost nothing.\n\n");
        md.append("| target | what is paid | this run, $ |\n|---|---|--:|\n");
        double total = 0;
        for (BenchReport.Result r : cloud) {
            switch (r.name()) {
                case "aurora-postgres" -> total += aurora(r, md);
                case "dynamodb" -> total += dynamoDb(r, md);
                case "s3" -> total += s3(r, md);
                default -> md.append("| ").append(r.name()).append(" | (no estimate) | — |\n");
            }
        }
        md.append(String.format(Locale.ROOT, "| **total** | | **%.2f** |%n%n", total));
        md.append(String.format(Locale.ROOT, """
                **Paid every month while the stack `plans-manual-tests` exists, with or without runs:** \
                about $%.2f — the public IPv4 address of the Aurora instance ($%.3f an hour), \
                the password in Secrets Manager ($%.2f), Aurora storage ($%.2f per GB-month, a few \
                cents here). DynamoDB and the S3 bucket cost nothing idle: the benchmark deletes \
                what it wrote. The workflow **aurora** → `down` deletes everything and stops these \
                costs; the next run of **manual-tests** creates it again (about 10 minutes).

                A run of the same code against the same AWS services gives about the same numbers: \
                run it again when something changes (the code, the region, instance sizes, an AWS \
                release), not to see the same table twice.

                """, PUBLIC_IPV4_HOUR * 730 + SECRET_MONTH, PUBLIC_IPV4_HOUR, SECRET_MONTH,
                AURORA_STORAGE_GB_MONTH));
        return md.toString();
    }

    /** Capacity while the run lasts plus the idle minutes before it pauses; a range of 0.5 to 2 ACU. */
    private static double aurora(BenchReport.Result r, StringBuilder md) {
        double seconds = seconds(r) + AURORA_IDLE_AFTER_RUN_S
                + Optional.ofNullable(r.firstConnect()).map(d -> d.toMillis() / 1000.0).orElse(0.0);
        double hours = seconds / 3600;
        double low = 0.5 * hours * AURORA_ACU_HOUR;
        double high = 2 * hours * AURORA_ACU_HOUR;
        row(md, r.name(), String.format(Locale.ROOT,
                "0.5–2 ACU × %.0f min (the run, then %d idle minutes until it pauses) at $%.2f per ACU-hour; "
                        + "I/O ($%.2f per million) adds a few cents at most",
                seconds / 60, (int) (AURORA_IDLE_AFTER_RUN_S / 60), AURORA_ACU_HOUR, AURORA_IO_PER_MILLION),
                String.format(Locale.ROOT, "%.2f–%.2f", low, high));
        return high;
    }

    private static double dynamoDb(BenchReport.Result r, StringBuilder md) {
        long writes = count(r, "create") + count(r, "update (version check)") + count(r, "delete");
        long wru = writes * DDB_WRU_PER_WRITE;
        double rru = count(r, "ping (round trip, no data)")            // strongly consistent: 1 unit even for a missing key
                + count(r, "load by id") * 0.5                       // eventually consistent, up to 4 KB
                + searches(r) * DDB_RRU_PER_QUERY;
        double cost = wru * DDB_WRITE_PER_MILLION / 1e6 + rru * DDB_READ_PER_MILLION / 1e6;
        row(md, r.name(), String.format(Locale.ROOT,
                "%,d writes × %d write units (table + 2 indexes) at $%.3f per million; %,.0f read units at $%.3f per million. "
                        + "Twice as much if a plan is over 1 KB",
                writes, DDB_WRU_PER_WRITE, DDB_WRITE_PER_MILLION, rru, DDB_READ_PER_MILLION),
                String.format(Locale.ROOT, "%.3f", cost));
        return cost;
    }

    private static double s3(BenchReport.Result r, StringBuilder md) {
        long puts = count(r, "create") + count(r, "update (version check)");
        long gets = count(r, "load by id") + count(r, "ping (round trip, no data)");
        double cost = puts * S3_PUT_PER_THOUSAND / 1000 + gets * S3_GET_PER_THOUSAND / 1000;
        row(md, r.name(), String.format(Locale.ROOT,
                "%,d PUTs at $%.3f per 1 000; %,d GET/HEADs at $%.4f per 1 000; DELETEs are free. "
                        + "PUTs are most of it: 10 000 plans ≈ $0.10",
                puts, S3_PUT_PER_THOUSAND, gets, S3_GET_PER_THOUSAND),
                String.format(Locale.ROOT, "%.3f", cost));
        return cost;
    }

    private static void row(StringBuilder md, String target, String what, String cost) {
        md.append("| ").append(target).append(" | ").append(what).append(" | ").append(cost).append(" |\n");
    }

    private static long count(BenchReport.Result r, String op) {
        return r.op(op).map(OpStats::count).orElse(0);
    }

    /** Every search is one query on an index (lookup is a byUser query, picked in memory). */
    private static long searches(BenchReport.Result r) {
        return r.stats().stream().filter(s -> s.op.startsWith("search:")).mapToLong(OpStats::count).sum();
    }

    private static double seconds(BenchReport.Result r) {
        return r.stats().stream().mapToDouble(OpStats::totalSeconds).sum();
    }
}
