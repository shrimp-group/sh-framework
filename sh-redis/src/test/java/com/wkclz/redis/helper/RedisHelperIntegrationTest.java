package com.wkclz.redis.helper;

import com.wkclz.redis.config.RedisConfig;
import com.wkclz.redis.serializer.Fastjson2JsonRedisSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RedisHelper 正常路径集成测试（Testcontainers 真实 Redis，不启 Spring 上下文）
 * 异常透传语义见 RedisHelperTest（纯 Mockito 单元测试）
 * Docker 不可用时整类自动跳过（disabledWithoutDocker），不影响 mvn test 结果
 *
 * @author shrimp
 */
@DisplayName("RedisHelper 集成测试")
@Testcontainers(disabledWithoutDocker = true)
class RedisHelperIntegrationTest {

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8-alpine")
        .withExposedPorts(6379);

    static LettuceConnectionFactory connectionFactory;
    static RedisTemplate<String, Object> redisTemplate;
    static StringRedisTemplate stringRedisTemplate;
    RedisHelper redisHelper;

    @BeforeAll
    static void setUpFactory() {
        connectionFactory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();

        RedisConfig redisConfig = new RedisConfig();
        redisConfig.setAutoTypeWhitelist(List.of());

        redisTemplate = new RedisTemplate<>();
        redisTemplate.setConnectionFactory(connectionFactory);
        StringRedisSerializer stringSerializer = new StringRedisSerializer();
        redisTemplate.setKeySerializer(stringSerializer);
        redisTemplate.setHashKeySerializer(stringSerializer);
        Fastjson2JsonRedisSerializer<Object> jsonSerializer =
            new Fastjson2JsonRedisSerializer<>(Object.class, redisConfig.getAutoTypeWhitelist());
        redisTemplate.setValueSerializer(jsonSerializer);
        redisTemplate.setHashValueSerializer(jsonSerializer);
        redisTemplate.afterPropertiesSet();

        stringRedisTemplate = new StringRedisTemplate();
        stringRedisTemplate.setConnectionFactory(connectionFactory);
        stringRedisTemplate.afterPropertiesSet();
    }

    @AfterAll
    static void shutdownFactory() {
        if (connectionFactory != null) {
            connectionFactory.stop();
            connectionFactory.destroy();
        }
    }

    @BeforeEach
    void setUp() {
        redisHelper = new RedisHelper();
        ReflectionTestUtils.setField(redisHelper, "redisTemplate", redisTemplate);
        ReflectionTestUtils.setField(redisHelper, "stringRedisTemplate", stringRedisTemplate);
    }

    // ============================ 对象存储 ============================

    @Test
    @DisplayName("set/get：对象往返一致")
    void setAndGet() {
        TestUser user = new TestUser("u1001", "shrimp");
        assertTrue(redisHelper.set("it:obj:1", user));
        Object result = redisHelper.get("it:obj:1");
        assertTrue(result instanceof TestUser);
        assertEquals("u1001", ((TestUser) result).getUserCode());

        assertNull(redisHelper.get("it:obj:not-exist"));
    }

    @Test
    @DisplayName("set 带 TTL：写入成功且 TTL 生效")
    void setWithTtl() {
        assertTrue(redisHelper.set("it:obj:ttl", "v1", 60, TimeUnit.SECONDS));
        assertTrue(redisHelper.hasKey("it:obj:ttl"));
        long expire = redisHelper.getExpire("it:obj:ttl", TimeUnit.SECONDS);
        assertTrue(expire > 0 && expire <= 60);
    }

    @Test
    @DisplayName("setIfAbsent：键不存在返回 true，键已存在返回 false")
    void setIfAbsent() {
        assertTrue(redisHelper.setIfAbsent("it:obj:ifabs", "v1", 60, TimeUnit.SECONDS));
        assertFalse(redisHelper.setIfAbsent("it:obj:ifabs", "v2", 60, TimeUnit.SECONDS));
        assertEquals("v1", redisHelper.get("it:obj:ifabs"));
    }

    // ============================ 字符串/数字存储 ============================

    @Test
    @DisplayName("setString/getString/setNumber：字符串与数字往返一致")
    void setStringAndNumber() {
        assertTrue(redisHelper.setString("it:str:1", "hello"));
        assertEquals("hello", redisHelper.getString("it:str:1"));

        assertTrue(redisHelper.setNumber("it:num:1", 42));
        assertEquals("42", redisHelper.getString("it:num:1"));

        assertTrue(redisHelper.setString("it:str:ttl", "v", 60, TimeUnit.SECONDS));
        assertTrue(redisHelper.getExpire("it:str:ttl", TimeUnit.SECONDS) > 0);
    }

    // ============================ 自增 ============================

    @Test
    @DisplayName("increment：无 timeout 版自增累加")
    void incrementPlain() {
        assertEquals(1L, redisHelper.increment("it:incr:plain"));
        assertEquals(2L, redisHelper.increment("it:incr:plain"));
        assertEquals(3L, redisHelper.increment("it:incr:plain"));
    }

    @Test
    @DisplayName("increment 带 TTL：首次自增设置 TTL，后续自增不重置 TTL")
    void incrementWithTtl() {
        long v1 = redisHelper.increment("it:incr:ttl", 60, TimeUnit.SECONDS);
        assertEquals(1L, v1);
        long ttl1 = redisHelper.getExpire("it:incr:ttl", TimeUnit.SECONDS);
        assertTrue(ttl1 > 50 && ttl1 <= 60);

        // 后续自增不重置 TTL（Lua 脚本仅首次 PEXPIRE）
        long v2 = redisHelper.increment("it:incr:ttl", 60, TimeUnit.SECONDS);
        assertEquals(2L, v2);
        long ttl2 = redisHelper.getExpire("it:incr:ttl", TimeUnit.SECONDS);
        assertTrue(ttl2 > 0);
        assertTrue(ttl2 <= ttl1);
    }

    // ============================ 删除 ============================

    @Test
    @DisplayName("delete：键存在返回 true，键不存在返回 false")
    void delete() {
        redisHelper.set("it:del:1", "v");
        assertTrue(redisHelper.delete("it:del:1"));
        assertFalse(redisHelper.delete("it:del:1"));

        redisHelper.set("it:del:a", "1");
        redisHelper.set("it:del:b", "2");
        assertEquals(2L, redisHelper.delete(Set.of("it:del:a", "it:del:b")));
    }

    // ============================ Hash ============================

    @Test
    @DisplayName("hSet/hGet/hGetAll：哈希读写一致")
    void hashOps() {
        assertTrue(redisHelper.hSet("it:hash:1", "field1", "v1"));
        assertTrue(redisHelper.hSet("it:hash:1", "field2", "v2"));
        assertEquals("v1", redisHelper.hGet("it:hash:1", "field1"));
        Map<Object, Object> all = redisHelper.hGetAll("it:hash:1");
        assertEquals(2, all.size());
        assertEquals("v2", all.get("field2"));
    }

    // ============================ List ============================

    @Test
    @DisplayName("lPush/lLen/lRange/lPop/rPop：列表先进后出")
    void listOps() {
        redisHelper.lPush("it:list:1", "a");
        redisHelper.lPush("it:list:1", "b");
        assertEquals(2L, redisHelper.lLen("it:list:1"));
        assertEquals(List.of("b", "a"), redisHelper.lRange("it:list:1", 0, -1));
        assertEquals("b", redisHelper.lPop("it:list:1"));
        assertEquals("a", redisHelper.rPop("it:list:1"));
    }

    @Test
    @DisplayName("bLPop：空列表阻塞超时返回 null")
    void bLPopTimeout() {
        assertNull(redisHelper.bLPop("it:list:empty", 1, TimeUnit.SECONDS));
    }

    // ============================ Set ============================

    @Test
    @DisplayName("sAdd/sMembers：集合读写一致")
    void setOps() {
        assertEquals(2L, redisHelper.sAdd("it:set:1", "a", "b"));
        assertEquals(Set.of("a", "b"), redisHelper.sMembers("it:set:1"));
    }

    // ============================ ZSet ============================

    @Test
    @DisplayName("zAdd/zRange：有序集合升序与降序")
    void zSetOps() {
        redisHelper.zAdd("it:zset:1", "s3", 3.0);
        redisHelper.zAdd("it:zset:1", "s1", 1.0);
        redisHelper.zAdd("it:zset:1", "s2", 2.0);
        assertEquals(List.of("s1", "s2", "s3"), List.copyOf(redisHelper.zRange("it:zset:1", 0, -1, false)));
        assertEquals(List.of("s3", "s2", "s1"), List.copyOf(redisHelper.zRange("it:zset:1", 0, -1, true)));
    }

    // ============================ Common ============================

    @Test
    @DisplayName("expire/hasKey/getExpire：TTL 管理语义")
    void expireAndHasKey() {
        assertFalse(redisHelper.hasKey("it:exp:1"));
        redisHelper.set("it:exp:1", "v");
        assertTrue(redisHelper.hasKey("it:exp:1"));
        assertTrue(redisHelper.expire("it:exp:1", 30, TimeUnit.SECONDS));
        assertTrue(redisHelper.getExpire("it:exp:1", TimeUnit.SECONDS) > 0);
        assertFalse(redisHelper.expire("it:exp:not-exist", 30, TimeUnit.SECONDS));
    }

    /** 测试实体（包名 com.wkclz. 前缀在序列化器默认 AutoType 白名单内） */
    static class TestUser {
        private String userCode;
        private String username;

        TestUser(String userCode, String username) {
            this.userCode = userCode;
            this.username = username;
        }

        public String getUserCode() {
            return userCode;
        }

        public void setUserCode(String userCode) {
            this.userCode = userCode;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }
    }

}
