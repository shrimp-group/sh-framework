package com.wkclz.redis.helper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RedisHelper 异常透传语义单元测试（Mockito mock 模板，不依赖 Docker/Redis）
 * 正常路径读写与 increment 原子性见 RedisHelperIntegrationTest（Testcontainers，Docker 不可用自动跳过）
 *
 * @author shrimp
 */
@DisplayName("RedisHelper 异常透传单元测试")
class RedisHelperTest {

    RedisHelper redisHelper;
    RedisTemplate<String, Object> redisTemplate;
    ValueOperations<String, Object> valueOps;
    HashOperations<String, Object, Object> hashOps;
    StringRedisTemplate stringRedisTemplate;
    ValueOperations<String, String> stringValueOps;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = Mockito.mock(RedisTemplate.class);
        valueOps = Mockito.mock(ValueOperations.class);
        hashOps = Mockito.mock(HashOperations.class);
        Mockito.when(redisTemplate.opsForValue()).thenReturn(valueOps);
        Mockito.when(redisTemplate.opsForHash()).thenReturn(hashOps);
        stringRedisTemplate = Mockito.mock(StringRedisTemplate.class);
        stringValueOps = Mockito.mock(ValueOperations.class);
        Mockito.when(stringRedisTemplate.opsForValue()).thenReturn(stringValueOps);

        redisHelper = new RedisHelper();
        ReflectionTestUtils.setField(redisHelper, "redisTemplate", redisTemplate);
        ReflectionTestUtils.setField(redisHelper, "stringRedisTemplate", stringRedisTemplate);
    }

    @Test
    @DisplayName("get(null) 短路返回 null，不触达 Redis")
    void getNullKeyShortCircuit() {
        assertNull(redisHelper.get(null));
        assertNull(redisHelper.getString(null));
        Mockito.verifyNoInteractions(valueOps, stringValueOps);
    }

    @Test
    @DisplayName("Redis 故障：get 异常上抛而非返回 null")
    void getThrowsWhenRedisDown() {
        Mockito.when(valueOps.get(Mockito.anyString())).thenThrow(new RedisConnectionFailureException("connection refused"));
        assertThrows(RedisConnectionFailureException.class, () -> redisHelper.get("t:down:1"));
        Mockito.when(stringValueOps.get(Mockito.anyString())).thenThrow(new RedisConnectionFailureException("connection refused"));
        assertThrows(RedisConnectionFailureException.class, () -> redisHelper.getString("t:down:1"));
    }

    @Test
    @DisplayName("Redis 故障：set 异常上抛而非返回 false")
    void setThrowsWhenRedisDown() {
        Mockito.doThrow(new RedisConnectionFailureException("connection refused")).when(valueOps).set(Mockito.anyString(), Mockito.any());
        assertThrows(RedisConnectionFailureException.class, () -> redisHelper.set("t:down:2", "v"));

        Mockito.doThrow(new RedisConnectionFailureException("connection refused")).when(stringValueOps).set(Mockito.anyString(), Mockito.any());
        assertThrows(RedisConnectionFailureException.class, () -> redisHelper.setString("t:down:2", "v"));
    }

    @Test
    @DisplayName("Redis 故障：hasKey 异常上抛而非返回 false（防穿透语义可信）")
    void hasKeyThrowsWhenRedisDown() {
        Mockito.when(redisTemplate.hasKey(Mockito.anyString())).thenThrow(new RedisConnectionFailureException("connection refused"));
        assertThrows(RedisConnectionFailureException.class, () -> redisHelper.hasKey("t:down:3"));
    }

    @Test
    @DisplayName("Redis 故障：hGet 异常上抛而非返回 null")
    void hGetThrowsWhenRedisDown() {
        Mockito.when(hashOps.get(Mockito.anyString(), Mockito.any())).thenThrow(new RedisConnectionFailureException("connection refused"));
        assertThrows(RedisConnectionFailureException.class, () -> redisHelper.hGet("t:down:5", "field"));
    }

    @Test
    @DisplayName("Redis 故障：increment 异常上抛而非返回 null")
    void incrementThrowsWhenRedisDown() {
        Mockito.when(stringValueOps.increment(Mockito.anyString())).thenThrow(new RedisConnectionFailureException("connection refused"));
        assertThrows(RedisConnectionFailureException.class, () -> redisHelper.increment("t:down:4"));
    }

    @Test
    @DisplayName("Redis 故障：delete 异常上抛而非返回 false")
    void deleteThrowsWhenRedisDown() {
        Mockito.when(redisTemplate.delete(Mockito.anyString())).thenThrow(new RedisConnectionFailureException("connection refused"));
        assertThrows(RedisConnectionFailureException.class, () -> redisHelper.delete("t:down:6"));
    }

    @Test
    @DisplayName("正常路径：set 返回 true（签名保持不变）")
    void setReturnsTrue() {
        assertTrue(redisHelper.set("t:ok:1", "v"));
        assertTrue(redisHelper.setString("t:ok:2", "v"));
        assertTrue(redisHelper.setNumber("t:ok:3", 1));
        assertTrue(redisHelper.hSet("t:ok:4", "field", "v"));
    }

}
