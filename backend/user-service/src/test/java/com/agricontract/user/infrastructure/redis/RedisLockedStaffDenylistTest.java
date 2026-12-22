package com.agricontract.user.infrastructure.redis;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisLockedStaffDenylistTest {

    private static final String USER = "33eeb16a-f9e0-43ad-97fb-b350b1dfa942";

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final RedisLockedStaffDenylist denylist = new RedisLockedStaffDenylist(redis, Duration.ofMinutes(5));

    @Test
    void add_writesTheKeyTheGatewayReads_withTheTokenLifespanAsTtl() {
        when(redis.opsForValue()).thenReturn(values);

        denylist.add(USER);

        verify(values).set("locked-user:" + USER, "1", Duration.ofMinutes(5));
    }

    @Test
    void remove_deletesTheKey() {
        denylist.remove(USER);

        verify(redis).delete("locked-user:" + USER);
    }

    @Test
    void redisDown_onAdd_isSwallowed() {
        when(redis.opsForValue()).thenReturn(values);
        doThrow(new RedisConnectionFailureException("redis down"))
                .when(values).set(anyString(), anyString(), any(Duration.class));

        assertThatCode(() -> denylist.add(USER)).doesNotThrowAnyException();
    }

    @Test
    void redisDown_onRemove_isSwallowed() {
        when(redis.delete(eq("locked-user:" + USER))).thenThrow(new RedisConnectionFailureException("redis down"));

        assertThatCode(() -> denylist.remove(USER)).doesNotThrowAnyException();
    }
}
