package com.wkclz.redis.helper;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Redis 分布式锁（Redisson RLock：可重入、watchdog 自动续期、pub/sub 唤醒限时等待）
 */
@Slf4j
@Component
public class RedisLock implements DisposableBean {

    @Resource
    private RedissonClient redissonClient;

    /** 活跃锁登记：(lockKey|requestId) -> RLock，供 releaseLock 定位锁实例 */
    private final ConcurrentHashMap<String, RLock> lockRegistry = new ConcurrentHashMap<>();

    /**
     * 尝试获取锁（指定租期，无 watchdog），获取失败返回 null
     */
    public String tryLock(String lockKey, long lockTime, TimeUnit timeUnit) {
        if (lockKey == null || lockTime <= 0) {
            return null;
        }

        String requestId = UUID.randomUUID().toString();
        try {
            RLock rLock = redissonClient.getLock(lockKey);
            boolean locked = rLock.tryLock(0, lockTime, timeUnit);
            if (locked) {
                lockRegistry.put(composeKey(lockKey, requestId), rLock);
                log.info("Redis lock: {} requestId={} acquired, lease={} {}", lockKey, requestId, lockTime, timeUnit);
                return requestId;
            }
        } catch (Exception e) {
            // 兼容滚动升级期旧实例 string 锁 key 的 WRONGTYPE 等异常
            log.error("Redis tryLock error: {}", lockKey, e);
        }

        return null;
    }

    /**
     * 尝试获取锁（watchdog 自动续期模式），获取失败返回 null。
     * lockTime 参数仅为签名兼容保留，watchdog 模式 TTL 由 sh.redis.lock.watchdog-timeout 控制（默认 30s），
     * 持有线程按 TTL/3 自动续期，unlock 后停止
     */
    public LockHolder tryLockWithWatchdog(String lockKey, long lockTime, TimeUnit timeUnit) {
        if (lockKey == null || lockTime <= 0) {
            return null;
        }

        String requestId = UUID.randomUUID().toString();
        try {
            RLock rLock = redissonClient.getLock(lockKey);
            // leaseTime = -1 进入 watchdog 模式
            boolean locked = rLock.tryLock(0, -1, timeUnit);
            if (locked) {
                lockRegistry.put(composeKey(lockKey, requestId), rLock);
                log.info("Redis lock: {} requestId={} acquired, watchdog", lockKey, requestId);
                return new LockHolder(lockKey, requestId);
            }
        } catch (Exception e) {
            log.error("Redis tryLockWithWatchdog error: {}", lockKey, e);
        }

        return null;
    }

    /**
     * 尝试获取锁，失败时以总等待 retryCount × retryDelay 做单次限时等待（pub/sub 唤醒，替代轮询 sleep，锁释放即刻获取），
     * 总等待耗尽返回 null
     */
    public String tryLockWithRetry(String lockKey, long lockTime, TimeUnit timeUnit, int retryCount, long retryDelay, TimeUnit retryTimeUnit) {
        if (lockKey == null || lockTime <= 0) {
            return null;
        }

        long totalWaitMs = retryTimeUnit.toMillis((long) retryCount * retryDelay);
        String requestId = UUID.randomUUID().toString();
        try {
            RLock rLock = redissonClient.getLock(lockKey);
            // waitTime 与 leaseTime 共用 unit，统一毫秒
            boolean locked = rLock.tryLock(totalWaitMs, timeUnit.toMillis(lockTime), TimeUnit.MILLISECONDS);
            if (locked) {
                lockRegistry.put(composeKey(lockKey, requestId), rLock);
                log.info("Redis lock: {} requestId={} acquired after wait {}ms, lease={} {}", lockKey, requestId, totalWaitMs, lockTime, timeUnit);
                return requestId;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Redis tryLockWithRetry interrupted: {}", lockKey);
        } catch (Exception e) {
            log.error("Redis tryLockWithRetry error: {}", lockKey, e);
        }

        return null;
    }

    /**
     * 释放锁，锁已过期被他人抢占时捕获 IllegalMonitorStateException 返回 false（失锁可感知点）
     */
    public boolean releaseLock(String lockKey, String requestId) {
        if (lockKey == null || requestId == null) {
            return false;
        }

        RLock rLock = lockRegistry.remove(composeKey(lockKey, requestId));
        if (rLock == null) {
            log.warn("Redis lock not held or already released: {}", lockKey);
            return false;
        }

        try {
            rLock.unlock();
            log.info("Redis lock: {} requestId={} released", lockKey, requestId);
            return true;
        } catch (IllegalMonitorStateException e) {
            log.warn("Redis lock expired or taken over: {} requestId={}", lockKey, requestId);
            return false;
        } catch (Exception e) {
            log.error("Redis releaseLock error: {}", lockKey, e);
            return false;
        }
    }

    /**
     * 释放锁（通过 LockHolder），holder 为 null 返回 false
     */
    public boolean releaseLock(LockHolder holder) {
        if (holder == null) {
            return false;
        }
        return releaseLock(holder.getLockKey(), holder.getRequestId());
    }

    @Override
    public void destroy() {
        lockRegistry.clear();
        log.info("RedisLock destroyed, registry cleared");
    }

    private String composeKey(String lockKey, String requestId) {
        return lockKey + "|" + requestId;
    }

}
