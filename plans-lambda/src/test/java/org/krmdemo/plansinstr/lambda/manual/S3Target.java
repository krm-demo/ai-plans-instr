package org.krmdemo.plansinstr.lambda.manual;

import org.krmdemo.plansinstr.core.model.PlanInstructions;
import org.krmdemo.plansinstr.core.model.enums.PlanStatus;
import org.krmdemo.plansinstr.core.model.enums.PlanType;
import org.krmdemo.plansinstr.core.persistence.UuidV7Generator;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * S3 as a key-value store: one object per plan, {@code plans/<id>.json}, the bucket of
 * {@code infra/manual-tests.yaml}.
 * <ul>
 *   <li>the body is the plan as JSON (without its system fields);</li>
 *   <li>{@code version}, {@code createdAt} and {@code lastUpdatedAt} are user metadata
 *       ({@code x-amz-meta-*}), so a HEAD shows them without the body;</li>
 *   <li>create is a conditional PUT ({@code If-None-Match: *}): it fails when the key exists;</li>
 *   <li>update is a conditional PUT ({@code If-Match: <ETag>}): S3 refuses it (412) when the
 *       object changed since that ETag, which is the optimistic lock. Like an HTTP client, the
 *       target remembers the ETag of every version it wrote or read; when the caller's version is
 *       not the remembered one, it asks S3 first (HEAD), one more round trip;</li>
 *   <li>delete is one DELETE. S3 answers 204 whether the key was there or not, so it reports
 *       {@code true} without knowing (a HEAD first would double the round trips).</li>
 * </ul>
 * No search: S3 has no indexes on what is inside the objects. The ways there (a LIST of a prefix
 * and a GET of each object, extra "index" objects per user, S3 Tables or Athena) are other
 * designs, not the same query, so the report shows "—" for the searches.
 */
final class S3Target implements BenchTarget {

    private static final String PREFIX = "plans/";
    private static final String PING_KEY = PREFIX + "ping-no-such-key.json";

    private final S3Client s3;
    private final String bucket;
    private final JsonMapper json = JsonMapper.builder().build();
    private final UuidV7Generator ids = new UuidV7Generator();
    /** plan id → the version and the ETag that this client last wrote or read. */
    private final Map<UUID, Tag> etags = new ConcurrentHashMap<>();

    private record Tag(long version, String etag) {}

    private S3Target(S3Client s3, String bucket) {
        this.s3 = s3;
        this.bucket = bucket;
    }

    /** The real S3: credentials and region from the environment, the bucket from infra/manual-tests.yaml. */
    static S3Target aws(String bucket) {
        return new S3Target(S3Client.create(), bucket);
    }

    @Override public String name() { return "s3"; }
    @Override public Kind kind() { return Kind.CLOUD; }

    @Override
    public String about() {
        return "bucket " + bucket + " in " + s3.serviceClientConfiguration().region()
                + " (S3 Standard), one JSON object per plan; no search";
    }

    @Override
    public boolean searches() {
        return false;
    }

    /** HEAD of a key that does not exist: 404, the round trip alone. */
    @Override
    public void ping() {
        try {
            s3.headObject(b -> b.bucket(bucket).key(PING_KEY));
        } catch (NoSuchKeyException e) {
            // expected
        } catch (S3Exception e) {
            if (e.statusCode() != 404) {
                throw e;
            }
        }
    }

    @Override
    public PlanInstructions create(PlanInstructions plan) {
        if (plan.planId() != null || plan.version() != null) {
            throw new IllegalArgumentException("planId and version must be null when creating a plan");
        }
        Instant now = Instant.now();
        UUID id = ids.next(now.toEpochMilli());
        String etag = s3.putObject(b -> b.bucket(bucket).key(key(id)).contentType("application/json")
                        .ifNoneMatch("*").metadata(meta(1, now, now)),
                RequestBody.fromString(body(plan))).eTag();
        etags.put(id, new Tag(1, etag));
        return withSystemFields(plan, id, now, now, 1);
    }

    @Override
    public Optional<PlanInstructions> load(UUID planId) {
        ResponseBytes<GetObjectResponse> r;
        try {
            r = s3.getObjectAsBytes(b -> b.bucket(bucket).key(key(planId)));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        }
        Map<String, String> m = r.response().metadata();
        long version = Long.parseLong(m.get("version"));
        etags.put(planId, new Tag(version, r.response().eTag()));
        PlanInstructions p = json.readValue(r.asUtf8String(), PlanInstructions.class);
        return Optional.of(withSystemFields(p, planId,
                Instant.parse(m.get("created-at")), Instant.parse(m.get("last-updated-at")), version));
    }

    @Override
    public PlanInstructions update(PlanInstructions plan) {
        UUID id = plan.planId();
        long expected = plan.version();
        Tag known = etags.get(id);
        if (known == null || known.version() != expected) {
            HeadObjectResponse head = s3.headObject(b -> b.bucket(bucket).key(key(id)));
            known = new Tag(Long.parseLong(head.metadata().get("version")), head.eTag());
            if (known.version() != expected) {
                throw new IllegalStateException("version " + expected + " of " + id + " is not the stored one");
            }
        }
        String ifMatch = known.etag();
        Instant created = plan.createdAt().toInstant(ZoneOffset.UTC);
        Instant now = Instant.now();
        long next = expected + 1;
        String etag;
        try {
            etag = s3.putObject(b -> b.bucket(bucket).key(key(id)).contentType("application/json")
                            .ifMatch(ifMatch).metadata(meta(next, created, now)),
                    RequestBody.fromString(body(plan))).eTag();
        } catch (S3Exception e) {
            if (e.statusCode() == 412) {
                etags.remove(id);
                throw new IllegalStateException("version " + expected + " of " + id + " is not the stored one", e);
            }
            throw e;
        }
        etags.put(id, new Tag(next, etag));
        return withSystemFields(plan, id, created, now, next);
    }

    @Override
    public boolean delete(UUID planId) {
        s3.deleteObject(b -> b.bucket(bucket).key(key(planId)));
        etags.remove(planId);
        return true;
    }

    @Override
    public Optional<PlanInstructions> lookup(String userId, PlanType planType) {
        throw new UnsupportedOperationException("S3 has no search");
    }

    @Override
    public List<PlanInstructions> byUser(String userId, PlanStatus status) {
        throw new UnsupportedOperationException("S3 has no search");
    }

    @Override
    public List<PlanInstructions> byDdaAccount(String ddaAccNum) {
        throw new UnsupportedOperationException("S3 has no search");
    }

    @Override
    public void close() {
        s3.close();
    }

    // ---------------------------------------------------------------- mapping

    private static String key(UUID id) {
        return PREFIX + id + ".json";
    }

    private static Map<String, String> meta(long version, Instant created, Instant updated) {
        return Map.of("version", Long.toString(version),
                "created-at", created.toString(),
                "last-updated-at", updated.toString());
    }

    private String body(PlanInstructions p) {
        return json.writeValueAsString(new PlanInstructions(null, p.planType(), p.planStatus(), p.userId(),
                p.ddaAccInfo(), p.invAccInfo(), p.currency(), p.thresholdInfo(), p.restInfo(), null, null, null));
    }

    private static PlanInstructions withSystemFields(PlanInstructions p, UUID id, Instant created, Instant updated,
                                                     long version) {
        return new PlanInstructions(id, p.planType(), p.planStatus(), p.userId(), p.ddaAccInfo(), p.invAccInfo(),
                p.currency(), p.thresholdInfo(), p.restInfo(),
                LocalDateTime.ofInstant(created, ZoneOffset.UTC),
                LocalDateTime.ofInstant(updated, ZoneOffset.UTC),
                version);
    }
}
