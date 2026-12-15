package com.wkclz.redis.helper;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * RedisLock 单元测试（Mockito 模拟 RedissonClient / RLock，验证委托参数与锁登记逻辑）
 *
 * @author shrimp
 */
@DisplayName("RedisLock 单元测试")
@ExtendWith(MockitoExtension.class)
class RedisLockTest {

    @Mock
    private RedissonClient redissonClient;

    @Mock
    private RLock rLock;

    private RedisLock newRedisLock() {
        RedisLock redisLock = new RedisLock();
        ReflectionTestUtils.setField(redisLock, "redissonClient", redissonClient);
        return redisLock;
    }

    @Test
    @DisplayName("参数校验：lockKey 为空或租期非法时返回 null 且零交互")
    void tryLockInvalidParams() {
        RedisLock redisLock = newRedisLock();

        assertThat(redisLock.tryLock(null, 5L, TimeUnit.SECONDS)).isNull();
        assertThat(redisLock.tryLock("k", 0L, TimeUnit.SECONDS)).isNull();
        assertThat(redisLock.tryLock("k", -1L, TimeUnit.SECONDS)).isNull();
        assertThat(redisLock.tryLockWithWatchdog(null, 5L, TimeUnit.SECONDS)).isNull();
        assertThat(redisLock.tryLockWithWatchdog("k", 0L, TimeUnit.SECONDS)).isNull();
        assertThat(redisLock.tryLockWithRetry(null, 5L, TimeUnit.SECONDS, 3, 100L, TimeUnit.MILLISECONDS)).isNull();
        assertThat(redisLock.tryLockWithRetry("k", 0L, TimeUnit.SECONDS, 3, 100L, TimeUnit.MILLISECONDS)).isNull();

        verifyNoInteractions(redissonClient);
        verifyNoInteractions(rLock);
    }

    @Test
    @DisplayName("tryLock 成功：返回非空 requestId，releaseLock 触发 unlock 并返回 true")
    void tryLockSuccess() throws Exception {
        RedisLock redisLock = newRedisLock();
        when(redissonClient.getLock("k")).thenReturn(rLock);
        when(rLock.tryLock(0L, 5L, TimeUnit.SECONDS)).thenReturn(true);

        String requestId = redisLock.tryLock("k", 5L, TimeUnit.SECONDS);
        assertThat(requestId).isNotBlank();
        assertThat(redisLock.releaseLock("k", requestId)).isTrue();
        verify(rLock).unlock();

        // 覆盖 releaseLock(LockHolder) 重载
        String secondId = redisLock.tryLock("k", 5L, TimeUnit.SECONDS);
        assertThat(secondId).isNotBlank();
        assertThat(redisLock.releaseLock(new LockHolder("k", secondId))).isTrue();
        verify(rLock, times(2)).unlock();
    }

    @Test
    @DisplayName("tryLock 失败：返回 null，releaseLock 返回 false 且不触发 unlock")
    void tryLockFailed() throws Exception {
        RedisLock redisLock = newRedisLock();
        when(redissonClient.getLock("k")).thenReturn(rLock);
        when(rLock.tryLock(0L, 5L, TimeUnit.SECONDS)).thenReturn(false);

        assertThat(redisLock.tryLock("k", 5L, TimeUnit.SECONDS)).isNull();
        assertThat(redisLock.releaseLock("k", "any")).isFalse();
        verify(rLock, never()).unlock();
    }

    @Test
    @DisplayName("tryLock 异常：加锁抛异常时返回 null，不污染锁登记")
    void tryLockException() throws Exception {
        RedisLock redisLock = newRedisLock();
        when(redissonClient.getLock("k")).thenReturn(rLock);
        when(rLock.tryLock(0L, 5L, TimeUnit.SECONDS)).thenThrow(new RuntimeException("boom"));

        assertThat(redisLock.tryLock("k", 5L, TimeUnit.SECONDS)).isNull();
        assertThat(redisLock.releaseLock("k", "any")).isFalse();
    }

    @Test
    @DisplayName("tryLockWithWatchdog 成功：以 leaseTime=-1 进入 watchdog 模式，holder 信息正确")
    void tryLockWithWatchdogSuccess() throws Exception {
        RedisLock redisLock = newRedisLock();
        when(redissonClient.getLock("k")).thenReturn(rLock);
        when(rLock.tryLock(0L, -1L, TimeUnit.SECONDS)).thenReturn(true);

        LockHolder holder = redisLock.tryLockWithWatchdog("k", 30L, TimeUnit.SECONDS);
        assertThat(holder).isNotNull();
        assertThat(holder.getLockKey()).isEqualTo("k");
        assertThat(holder.getRequestId()).isNotBlank();
        verify(rLock).tryLock(0L, -1L, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("tryLockWithWatchdog 失败：返回 null")
    void tryLockWithWatchdogFailed() throws Exception {
        RedisLock redisLock = newRedisLock();
        when(redissonClient.getLock("k")).thenReturn(rLock);
        when(rLock.tryLock(0L, -1L, TimeUnit.SECONDS)).thenReturn(false);

        assertThat(redisLock.tryLockWithWatchdog("k", 30L, TimeUnit.SECONDS)).isNull();
    }

    @Test
    @DisplayName("重入登记：同 key 两次加锁 requestId 不同，等量解锁均触发 unlock")
    void reentrantRegistry() throws Exception {
        RedisLock redisLock = newRedisLock();
        when(redissonClient.getLock("k")).thenReturn(rLock);
        when(rLock.tryLock(0L, -1L, TimeUnit.SECONDS)).thenReturn(true);

        LockHolder first = redisLock.tryLockWithWatchdog("k", 30L, TimeUnit.SECONDS);
        LockHolder second = redisLock.tryLockWithWatchdog("k", 30L, TimeUnit.SECONDS);
        assertThat(first).isNotNull();
        assertThat(second).isNotNull();
        assertThat(first.getRequestId()).isNotEqualTo(second.getRequestId());

        assertThat(redisLock.releaseLock("k", first.getRequestId())).isTrue();
        assertThat(redisLock.releaseLock("k", second.getRequestId())).isTrue();
        verify(rLock, times(2)).tryLock(0L, -1L, TimeUnit.SECONDS);
        verify(rLock, times(2)).unlock();
    }

    @Test
    @DisplayName("失锁可感知：unlock 抛 IllegalMonitorStateException 时 releaseLock 返回 false")
    void releaseLockAfterLost() throws Exception {
        RedisLock redisLock = newRedisLock();
        when(redissonClient.getLock("k")).thenReturn(rLock);
        when(rLock.tryLock(0L, 1L, TimeUnit.SECONDS)).thenReturn(true);

        String requestId = redisLock.tryLock("k", 1L, TimeUnit.SECONDS);
        assertThat(requestId).isNotBlank();
        doThrow(new IllegalMonitorStateException("lock expired")).when(rLock).unlock();

        assertThat(redisLock.releaseLock("k", requestId)).isFalse();
    }

    @Test
    @DisplayName("releaseLock 未持有：假 requestId / 空 key / 空 requestId / 空 holder 均返回 false")
    void releaseLockNotHeld() {
        RedisLock redisLock = newRedisLock();

        assertThat(redisLock.releaseLock("k", "any")).isFalse();
        assertThat(redisLock.releaseLock(null, "any")).isFalse();
        assertThat(redisLock.releaseLock("k", null)).isFalse();
        assertThat(redisLock.releaseLock((LockHolder) null)).isFalse();

        verifyNoInteractions(redissonClient);
        verifyNoInteractions(rLock);
    }

    @Test
    @DisplayName("重释放防护：成功释放后再次释放同 key+requestId 返回 false 且不触发第二次 unlock")
    void releaseLockTwice() throws Exception {
        RedisLock redisLock = newRedisLock();
        when(redissonClient.getLock("k")).thenReturn(rLock);
        when(rLock.tryLock(0L, 5L, TimeUnit.SECONDS)).thenReturn(true);

        String requestId = redisLock.tryLock("k", 5L, TimeUnit.SECONDS);
        assertThat(requestId).isNotBlank();
        assertThat(redisLock.releaseLock("k", requestId)).isTrue();

        assertThat(redisLock.releaseLock("k", requestId)).as("registry 已移除，二次释放应返回 false").isFalse();
        verify(rLock, times(1)).unlock();
    }

    @Test
    @DisplayName("tryLockWithRetry：waitTime=retryCount×retryDelay 毫秒、leaseTime=lockTime 毫秒、unit=MILLISECONDS")
    void tryLockWithRetryParams() throws Exception {
        RedisLock redisLock = newRedisLock();
        when(redissonClient.getLock("k")).thenReturn(rLock);
        when(rLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(true);

        String requestId = redisLock.tryLockWithRetry("k", 5L, TimeUnit.SECONDS, 10, 100L, TimeUnit.MILLISECONDS);
        assertThat(requestId).isNotBlank();

        ArgumentCaptor<Long> waitCaptor = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> leaseCaptor = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<TimeUnit> unitCaptor = ArgumentCaptor.forClass(TimeUnit.class);
        verify(rLock).tryLock(waitCaptor.capture(), leaseCaptor.capture(), unitCaptor.capture());
        assertThat(waitCaptor.getValue()).isEqualTo(1000L);
        assertThat(leaseCaptor.getValue()).isEqualTo(5000L);
        assertThat(unitCaptor.getValue()).isEqualTo(TimeUnit.MILLISECONDS);
    }

    @Test
    @DisplayName("tryLockWithRetry 中断：返回 null 且线程中断标志被恢复")
    void tryLockWithRetryInterrupted() throws Exception {
        RedisLock redisLock = newRedisLock();
        when(redissonClient.getLock("k")).thenReturn(rLock);
        when(rLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenThrow(new InterruptedException("interrupted"));

        Thread.interrupted();
        String requestId = redisLock.tryLockWithRetry("k", 5L, TimeUnit.SECONDS, 2, 100L, TimeUnit.MILLISECONDS);
        assertThat(requestId).isNull();

        boolean interrupted = Thread.interrupted();
        assertThat(interrupted).as("中断标志应被恢复").isTrue();
    }

    @Test
    @DisplayName("destroy：锁登记清空后 releaseLock 返回 false 且不再触发 unlock")
    void destroyClearsRegistry() throws Exception {
        RedisLock redisLock = newRedisLock();
        when(redissonClient.getLock("k")).thenReturn(rLock);
        when(rLock.tryLock(0L, 5L, TimeUnit.SECONDS)).thenReturn(true);

        String requestId = redisLock.tryLock("k", 5L, TimeUnit.SECONDS);
        assertThat(requestId).isNotBlank();

        redisLock.destroy();
        assertThat(redisLock.releaseLock("k", requestId)).isFalse();
        verify(rLock, never()).unlock();
    }

}
