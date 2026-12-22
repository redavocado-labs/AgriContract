package com.agricontract.user.infrastructure.redis;

import com.agricontract.user.application.port.LockedStaffDenylist;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * locked-user:&lt;userId&gt; in the Redis the gateway reads (D162, api-gateway design 2.2), with a TTL of the access token
 * lifespan so the key goes away by itself once no token issued before the lock can still be valid. Any Redis failure
 * is logged as DENYLIST_UNAVAILABLE and swallowed: the lock in user-service and Keycloak is what counts, the denylist
 * only closes the window until the old token expires.
 */
@Component
@Slf4j
public class RedisLockedStaffDenylist implements LockedStaffDenylist {

    static final String KEY_PREFIX = "locked-user:";

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public RedisLockedStaffDenylist(StringRedisTemplate redis,
                                    @Value("${user.locked-staff-denylist.ttl:PT5M}") Duration ttl) {
        this.redis = redis;
        this.ttl = ttl;
    }

    @Override
    public void add(String userId) {
        try {
            redis.opsForValue().set(KEY_PREFIX + userId, "1", ttl);
        } catch (RuntimeException e) {
            log.warn("event=DENYLIST_UNAVAILABLE action=add userId={} reason={}", userId, e.getClass().getSimpleName());
        }
    }

    @Override
    public void remove(String userId) {
        try {
            redis.delete(KEY_PREFIX + userId);
        } catch (RuntimeException e) {
            log.warn("event=DENYLIST_UNAVAILABLE action=remove userId={} reason={}", userId,
                    e.getClass().getSimpleName());
        }
    }
}
