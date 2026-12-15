package com.wkclz.redis.helper;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.Redisson;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RedisLock 集成测试（Testcontainers 真实 Redis + 真实 RedissonClient，不启 Spring 上下文）
 * Docker 不可用时整类自动跳过（disabledWithoutDocker），不影响 mvn test 结果
 *
 * @author shrimp
 */
@DisplayName("RedisLock 集成测试")
@Testcontainers(disabledWithoutDocker = true)
class RedisLockIntegrationTest {

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8-alpine")
        .withExposedPorts(6379);

    static RedissonClient redissonClient;
    RedisLock redisLock;

    @BeforeAll
    static void setUpClient() {
        // watchdog TTL=1s，便于快速验证自动续期
        Config config = new Config();
        config.useSingleServer()
            .setAddress("redis://" + REDIS.getHost() + ":" + REDIS.getMappedPort(6379));
        config.setLockWatchdogTimeout(1000L);
        redissonClient = Redisson.create(config);
    }

    @AfterAll
    static void shutdownClient() {
        if (redissonClient != null) {
            redissonClient.shutdown();
        }
    }

    @BeforeEach
    void setUp() {
        redisLock = new RedisLock();
        ReflectionTestUtils.setField(redisLock, "redissonClient", redissonClient);
    }

    @Test
    @DisplayName("加锁后释放：releaseLock 成功且 Redis 锁 key 消失")
    void releaseRemovesKey() {
        String key = "it:lock:release";
        RBucket<Object> bucket = redissonClient.getBucket(key);

        String requestId = redisLock.tryLock(key, 30L, TimeUnit.SECONDS);
        assertNotNull(requestId);
        assertTrue(bucket.isExists());

        assertTrue(redisLock.releaseLock(key, requestId));
        assertFalse(bucket.isExists());
    }

    @Test
    @DisplayName("跨线程互斥：主线程持锁期间他线程获取失败，释放后他线程可获取")
    void crossThreadMutex() throws Exception {
        String key = "it:lock:mutex";
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            String mainId = redisLock.tryLock(key, 30L, TimeUnit.SECONDS);
            assertNotNull(mainId);

            // 持锁期间他线程获取失败
            AtomicReference<String> otherId = new AtomicReference<>();
            Future<?> attempt = executor.submit(() -> otherId.set(redisLock.tryLock(key, 30L, TimeUnit.SECONDS)));
            attempt.get(5L, TimeUnit.SECONDS);
            assertNull(otherId.get());

            assertTrue(redisLock.releaseLock(key, mainId));

            // 释放后他线程可获取（获取与释放须在同一线程内完成）
            AtomicBoolean reacquired = new AtomicBoolean(false);
            Future<?> reacquire = executor.submit(() -> {
                String id = redisLock.tryLock(key, 30L, TimeUnit.SECONDS);
                reacquired.set(id != null);
                if (id != null) {
                    redisLock.releaseLock(key, id);
                }
            });
            reacquire.get(5L, TimeUnit.SECONDS);
            assertTrue(reacquired.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("同线程重入：连续两次加锁成功且 requestId 不同，依次释放均成功")
    void sameThreadReentrant() {
        String key = "it:lock:reentrant";

        LockHolder first = redisLock.tryLockWithWatchdog(key, 30L, TimeUnit.SECONDS);
        assertNotNull(first);
        LockHolder second = redisLock.tryLockWithWatchdog(key, 30L, TimeUnit.SECONDS);
        assertNotNull(second);
        assertNotEquals(first.getRequestId(), second.getRequestId());

        assertTrue(redisLock.releaseLock(first));
        assertTrue(redisLock.releaseLock(second));
    }

    @Test
    @DisplayName("watchdog 自动续期：TTL=1s 持锁 3s 后锁仍存活且 TTL>0，释放后消失")
    void watchdogRenewal() throws Exception {
        String key = "it:lock:watchdog";
        RBucket<Object> bucket = redissonClient.getBucket(key);

        LockHolder holder = redisLock.tryLockWithWatchdog(key, 30L, TimeUnit.SECONDS);
        assertNotNull(holder);

        // 无续期时 TTL=1s 必过期，3s 后仍存活且 TTL>0 即证明自动续期
        Thread.sleep(3000L);
        assertTrue(bucket.isExists());
        assertTrue(bucket.remainTimeToLive() > 0);

        assertTrue(redisLock.releaseLock(holder));
        assertFalse(bucket.isExists());
    }

    @Test
    @DisplayName("失锁可感知：短租期过期被他线程抢占后原持有者释放失败且不误删新锁")
    void lostLockDetectable() throws Exception {
        String key = "it:lock:lost";
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            // 短租期 1s（无 watchdog），主线程持有
            String expiredId = redisLock.tryLock(key, 1L, TimeUnit.SECONDS);
            assertNotNull(expiredId);

            Thread.sleep(2500L);

            // 锁过期后他线程抢占
            AtomicReference<String> preemptId = new AtomicReference<>();
            Future<?> preempt = executor.submit(() -> preemptId.set(redisLock.tryLock(key, 30L, TimeUnit.SECONDS)));
            preempt.get(5L, TimeUnit.SECONDS);
            assertNotNull(preemptId.get());

            // 失锁后原持有者释放返回 false
            assertFalse(redisLock.releaseLock(key, expiredId));

            // 抢占者的锁不被误删，仍可正常释放
            AtomicBoolean preemptReleased = new AtomicBoolean(false);
            Future<?> release = executor.submit(() -> preemptReleased.set(redisLock.releaseLock(key, preemptId.get())));
            release.get(5L, TimeUnit.SECONDS);
            assertTrue(preemptReleased.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("tryLockWithRetry 提前唤醒：持锁方 300ms 释放后等待方即刻获锁，显著小于总等待 1s")
    void retryWokenByRelease() throws Exception {
        String key = "it:lock:retry";
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            String holderId = redisLock.tryLock(key, 10L, TimeUnit.SECONDS);
            assertNotNull(holderId);

            AtomicReference<String> waiterId = new AtomicReference<>();
            AtomicLong elapsedMs = new AtomicLong(-1L);
            Future<?> waiter = executor.submit(() -> {
                long start = System.currentTimeMillis();
                waiterId.set(redisLock.tryLockWithRetry(key, 30L, TimeUnit.SECONDS, 10, 100L, TimeUnit.MILLISECONDS));
                elapsedMs.set(System.currentTimeMillis() - start);
                String id = waiterId.get();
                if (id != null) {
                    redisLock.releaseLock(key, id);
                }
            });

            Thread.sleep(300L);
            assertTrue(redisLock.releaseLock(key, holderId));

            waiter.get(5L, TimeUnit.SECONDS);
            assertNotNull(waiterId.get());
            assertTrue(elapsedMs.get() < 800L, "应被 pub/sub 提前唤醒，实际耗时 " + elapsedMs.get() + "ms");
        } finally {
            executor.shutdownNow();
        }
    }

}
