package org.krmdemo.plansinstr.dashboard.info;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Where and since when this sse-app runs: the host, the JVM, and the cloud place, read once at start.
 *
 * <ul>
 *   <li><b>EC2</b>: the instance metadata service (IMDSv2: a token first, then the instance id, type, zone).</li>
 *   <li><b>ECS</b> (later, the replica set): the task metadata endpoint {@code $ECS_CONTAINER_METADATA_URI_V4/task}
 *       gives the task ARN (shown as the task id), the cluster and the zone.</li>
 *   <li>Anywhere else: {@code local}.</li>
 * </ul>
 * Each lookup waits at most {@link #TIMEOUT}, so a laptop or a CI runner starts as fast as before.
 *
 * @param startedAt   when the JVM started
 * @param hostName    the host name
 * @param pid         the process id
 * @param java        the Java runtime: version and vendor
 * @param os          the operating system and architecture
 * @param cpus        available processors
 * @param maxHeapMb   the largest heap the JVM may use, in MB
 * @param platform    {@code EC2}, {@code ECS} or {@code local}
 * @param nodeId      the EC2 instance id or the ECS task id; the host name when local
 * @param nodeType    the EC2 instance type or the ECS cluster; empty when local
 * @param zone        the availability zone; empty when local
 */
public record RuntimeInfo(
        Instant startedAt, String hostName, long pid, String java, String os, int cpus, long maxHeapMb,
        String platform, String nodeId, String nodeType, String zone) {

    /** The longest wait for one metadata request. */
    public static final Duration TIMEOUT = Duration.ofMillis(400);

    private static final Logger log = LoggerFactory.getLogger(RuntimeInfo.class);
    private static final String IMDS = "http://169.254.169.254/latest";
    private static final Pattern JSON_FIELD = Pattern.compile("\"(TaskARN|Cluster|AvailabilityZone)\"\\s*:\\s*\"([^\"]*)\"");

    /** Reads everything; {@code lookupCloud} false skips the metadata endpoints (tests). */
    public static RuntimeInfo detect(boolean lookupCloud) {
        var rt = ManagementFactory.getRuntimeMXBean();
        Instant startedAt = Instant.ofEpochMilli(rt.getStartTime());
        String host = localHostName();
        String java = Runtime.version() + " · " + System.getProperty("java.vendor", "");
        String os = System.getProperty("os.name", "") + " " + System.getProperty("os.version", "")
                + " · " + System.getProperty("os.arch", "");
        int cpus = Runtime.getRuntime().availableProcessors();
        long heap = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        long pid = ProcessHandle.current().pid();

        if (lookupCloud) {
            String ecs = System.getenv("ECS_CONTAINER_METADATA_URI_V4");
            if (ecs != null && !ecs.isBlank()) {
                RuntimeInfo r = ecs(ecs, startedAt, host, pid, java, os, cpus, heap);
                if (r != null) {
                    return r;
                }
            }
            RuntimeInfo r = ec2(startedAt, host, pid, java, os, cpus, heap);
            if (r != null) {
                return r;
            }
        }
        return new RuntimeInfo(startedAt, host, pid, java, os, cpus, heap, "local", host, "", "");
    }

    /** How long it has run. */
    public Duration uptime(Instant now) {
        return Duration.between(startedAt, now);
    }

    /** "EC2 i-02fe4d38e0d2c6348 · t4g.small · us-east-1a", or "local · my-laptop". */
    public String where() {
        StringBuilder sb = new StringBuilder(platform).append(' ').append(nodeId);
        if (!nodeType.isEmpty()) {
            sb.append(" · ").append(nodeType);
        }
        if (!zone.isEmpty()) {
            sb.append(" · ").append(zone);
        }
        return sb.toString();
    }

    private static RuntimeInfo ec2(Instant startedAt, String host, long pid, String java, String os, int cpus, long heap) {
        try (HttpClient http = client()) {
            HttpResponse<String> token = http.send(HttpRequest.newBuilder(URI.create(IMDS + "/api/token"))
                    .timeout(TIMEOUT)
                    .header("X-aws-ec2-metadata-token-ttl-seconds", "60")
                    .PUT(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
            if (token.statusCode() != 200 || token.body().isBlank()) {
                return null;
            }
            String t = token.body().strip();
            String id = imds(http, t, "instance-id");
            if (id == null || !id.startsWith("i-")) {
                return null;
            }
            String type = orEmpty(imds(http, t, "instance-type"));
            String zone = orEmpty(imds(http, t, "placement/availability-zone"));
            return new RuntimeInfo(startedAt, host, pid, java, os, cpus, heap, "EC2", id, type, zone);
        } catch (Exception e) {
            log.debug("not on EC2: {}", e.toString());
            return null;
        }
    }

    private static String imds(HttpClient http, String token, String path) throws Exception {
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(IMDS + "/meta-data/" + path))
                .timeout(TIMEOUT).header("X-aws-ec2-metadata-token", token).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        return r.statusCode() == 200 ? r.body().strip() : null;
    }

    private static RuntimeInfo ecs(String base, Instant startedAt, String host, long pid, String java, String os,
                                   int cpus, long heap) {
        try (HttpClient http = client()) {
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(base + "/task"))
                    .timeout(TIMEOUT).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) {
                return null;
            }
            Map<String, String> f = new java.util.HashMap<>();
            Matcher m = JSON_FIELD.matcher(r.body());
            while (m.find()) {
                f.putIfAbsent(m.group(1), m.group(2));
            }
            String arn = f.getOrDefault("TaskARN", "");
            String task = arn.contains("/") ? arn.substring(arn.lastIndexOf('/') + 1) : arn;
            String cluster = f.getOrDefault("Cluster", "");
            cluster = cluster.contains("/") ? cluster.substring(cluster.lastIndexOf('/') + 1) : cluster;
            return new RuntimeInfo(startedAt, host, pid, java, os, cpus, heap, "ECS",
                    task.isEmpty() ? host : "task " + task, cluster, f.getOrDefault("AvailabilityZone", ""));
        } catch (Exception e) {
            log.debug("no ECS task metadata: {}", e.toString());
            return null;
        }
    }

    private static HttpClient client() {
        return HttpClient.newBuilder().connectTimeout(TIMEOUT).version(HttpClient.Version.HTTP_1_1).build();
    }

    private static String localHostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return System.getenv().getOrDefault("HOSTNAME", "unknown");
        }
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }
}
