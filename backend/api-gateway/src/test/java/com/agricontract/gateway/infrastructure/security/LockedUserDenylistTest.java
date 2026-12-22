package com.agricontract.gateway.infrastructure.security;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class LockedUserDenylistTest {

    private final ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
    private final LockedUserDenylist denylist = new LockedUserDenylist(redis, Duration.ofMillis(100));

    @Test
    void keyPresent_isLocked() {
        given(redis.hasKey("locked-user:user-123")).willReturn(Mono.just(true));

        StepVerifier.create(denylist.isLocked("user-123")).expectNext(true).verifyComplete();
    }

    @Test
    void keyAbsent_isNotLocked() {
        given(redis.hasKey("locked-user:user-123")).willReturn(Mono.just(false));

        StepVerifier.create(denylist.isLocked("user-123")).expectNext(false).verifyComplete();
    }

    @Test
    void redisError_failsOpen() {
        given(redis.hasKey("locked-user:user-123"))
                .willReturn(Mono.error(new RedisConnectionFailureException("redis down")));

        StepVerifier.create(denylist.isLocked("user-123")).expectNext(false).verifyComplete();
    }

    @Test
    void redisThrowingBeforeSubscription_failsOpen() {
        given(redis.hasKey("locked-user:user-123")).willThrow(new RedisConnectionFailureException("no connection"));

        StepVerifier.create(denylist.isLocked("user-123")).expectNext(false).verifyComplete();
    }

    @Test
    void redisSlowerThanTheTimeout_failsOpen() {
        given(redis.hasKey("locked-user:user-123")).willReturn(Mono.never());

        StepVerifier.create(denylist.isLocked("user-123")).expectNext(false).verifyComplete();
    }
}
