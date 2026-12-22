package com.agricontract.gateway.infrastructure.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * Locked staff (gateway design 2.2, D162). Locking a staff account ends its Keycloak sessions, but an access token
 * already issued stays valid for up to 5 minutes; user-service writes locked-user:&lt;userId&gt; to Redis with that
 * TTL so the gateway refuses the token in the meantime.
 *
 * <p>Fail-open: when Redis errors or is slower than the timeout, the request goes through and DENYLIST_UNAVAILABLE is
 * logged; the Redis health indicator turns /actuator/health red at the same time. The system must not live or die
 * with Redis, and only a lock inside the same 5 minutes as a Redis outage gets through (design 8).
 */
@Component
public class LockedUserDenylist {

    static final String KEY_PREFIX = "locked-user:";
    private static final Logger log = LoggerFactory.getLogger(LockedUserDenylist.class);

    private final ReactiveStringRedisTemplate redis;
    private final Duration timeout;

    public LockedUserDenylist(ReactiveStringRedisTemplate redis,
                              @Value("${gateway.denylist.timeout:500ms}") Duration timeout) {
        this.redis = redis;
        this.timeout = timeout;
    }

    /** True only when Redis answers that the key exists; never an error. */
    public Mono<Boolean> isLocked(String userId) {
        return Mono.defer(() -> redis.hasKey(KEY_PREFIX + userId))
                .timeout(timeout)
                .defaultIfEmpty(false)
                .onErrorResume(error -> {
                    log.warn("DENYLIST_UNAVAILABLE: locked-staff check skipped, request let through ({})",
                            error.getClass().getSimpleName());
                    return Mono.just(false);
                });
    }
}
