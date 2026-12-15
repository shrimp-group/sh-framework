# Redis 分布式锁
- **所属模块**：sh-redis
- **优先级**：高
- **故事ID**：US-017

## 1. 用户故事 (User Story)
**作为** 业务开发者，
**我希望** 使用 RedisLock 实现分布式锁（基于 Redisson RLock：可重入、watchdog 自动续期、pub/sub 唤醒限时等待），
**以便于** 在分布式环境下安全地控制共享资源的并发访问，并在失锁时显式感知。

## 1.1 API 面（对外签名零变化）

| 方法 | 语义 |
|------|------|
| `tryLock(lockKey, lockTime, unit)` → String | 指定租期一次性加锁（无续期），成功返回 UUID `requestId`，失败返回 null |
| `tryLockWithWatchdog(lockKey, lockTime, unit)` → LockHolder | watchdog 自动续期模式；`lockTime` 参数仅为签名兼容保留，TTL 由 `sh.redis.lock.watchdog-timeout` 控制 |
| `tryLockWithRetry(lockKey, lockTime, unit, retryCount, retryDelay, retryTimeUnit)` → String | 单次限时等待（总等待 = retryCount × retryDelay，pub/sub 唤醒），成功返回 requestId |
| `releaseLock(lockKey, requestId)` → boolean | 释放锁；锁已过期被他人持有/未持有时返回 false（失锁可感知点） |
| `releaseLock(LockHolder)` → boolean | 同上，从 holder 取 lockKey 与 requestId |

> 相对旧版（SETNX + Lua 手写实现）的三条已知行为变化（非 BREAKING）：
> 1. **可重入**：同线程对同一 lockKey 重复加锁，由「返回 null」变为「成功（holdCount +1，需等量次数 unlock）」
> 2. **锁值结构**：Redis 锁 key 的值由 UUID 字符串变为 Redisson 内部 hash 结构（clientId:threadId），外部直接 GET 观察锁内容会看到差异；互斥语义不变
> 3. **混合部署窗口**：滚动升级期间旧实例持 string 锁 key 时，新实例对该 key 的 tryLock 遇 WRONGTYPE 被兜底捕获返回 null/false，表现为暂时拿不到锁；失败方向安全（绝不出现双方同时持锁），窗口随升级结束消失

## 流程图

```mermaid
sequenceDiagram
    participant T1 as 线程1
    participant RL as RedisLock
    participant RC as Redisson RLock
    participant R as Redis
    participant WD as Watchdog

    T1->>RL: tryLock("order:123", 30s)
    RL->>RC: rLock.tryLock(0, 30s)
    RC->>R: Lua 加锁（hash 结构 clientId:threadId）
    R-->>RC: 成功
    RC-->>RL: true
    Note over RL: 登记 (lockKey|requestId) → RLock 映射
    RL-->>T1: 返回 requestId(UUID)

    Note over WD,R: watchdog 模式（tryLockWithWatchdog 进入）
    WD->>R: 每 TTL/3 自动续期
    Note over WD: TTL = sh.redis.lock.watchdog-timeout（默认 30s），unlock 后停止

    T1->>RL: releaseLock("order:123", requestId)
    RL->>RC: unlock()
    RC-->>RL: 释放成功
    Note over RL: 移除登记映射
    RL-->>T1: true

    Note over T1,R: 重试场景（pub/sub 唤醒）
    participant T2 as 线程2
    T2->>RL: tryLockWithRetry("order:123", 30s, 3次, 1s)
    RL->>RC: rLock.tryLock(总等待=3×1s, 30s)
    Note over RC: 锁被释放时 pub/sub 即刻唤醒，不必等满总等待
    RC-->>RL: 成功/超时
    RL-->>T2: requestId / null
```

## 2. 验收标准 (Acceptance Criteria)

### 基本互斥与释放
- [场景1] Given 调用 `redisLock.tryLock("order:123", 30, TimeUnit.SECONDS)`, When 获取锁成功, Then 返回 UUID 作为 requestId，锁租期 30s（无续期）
- [场景2] Given 锁被线程 A 持有, When 线程 B 调用 tryLock / tryLockWithWatchdog 同一 lockKey, Then B 获取失败返回 null（跨线程互斥）
- [场景3] Given 锁的持有者调用 `redisLock.releaseLock("order:123", requestId)`, When 释放, Then 返回 true，锁立即可被其他线程获取

### 可重入
- [场景4] Given 同一线程已持有锁, When 再次 tryLock（或 tryLockWithWatchdog）同一 lockKey, Then 重入成功（holdCount +1），需等量次数 releaseLock 才真正释放：第一次 releaseLock 返回 true（计数 2→1，锁仍被持有），第二次返回 true（计数 1→0，锁释放）

### watchdog 自动续期
- [场景5] Given `tryLockWithWatchdog` 获取成功（TTL 取 `sh.redis.lock.watchdog-timeout`，默认 30s）, When 业务执行超过 watchdog TTL, Then 锁 TTL 被自动延长（按 TTL/3 周期续期），他方无法获取同一把锁
- [场景6] Given watchdog 模式持锁, When 调用 releaseLock, Then 续期停止，锁立即可被他人获取

### 限时等待（pub/sub 唤醒）
- [场景7] Given A 持锁、B 调用 `tryLockWithRetry`（总等待 = retryCount × retryDelay）, When A 在等待期间释放锁, Then B 被 pub/sub 唤醒即刻获得锁，不必等满总等待
- [异常场景] Given 锁在总等待时间内始终未被释放, When 总等待耗尽, Then B 返回 null

### 失锁可感知
- [异常场景] Given 持有线程超过租期且未被续期（锁已过期且被线程 B 获取）, When 调用 releaseLock, Then 返回 false（捕获 IllegalMonitorStateException 并 log.warn），且 B 的锁不被误删

### RedissonClient Bean
- [场景8] Given 引入 sh-redis 的应用启动, When Spring 容器初始化, Then RedissonClient Bean 正常创建（单机模式复用 `spring.data.redis.host/port/password/database` 属性），RedisLock 可注入使用
- [场景9] Given 业务已自定义 RedissonClient Bean, When 容器初始化, Then 框架不重复创建（`@ConditionalOnMissingBean`）

## 3. 配置项

| 配置 | 默认值 | 说明 |
|------|-------|------|
| `sh.redis.lock.watchdog-timeout` | 30000 | watchdog 模式锁 TTL（毫秒），续期周期 = TTL/3 |

## 4. 测试

- `RedisLockTest`（Mockito 单测：模拟 RedissonClient / RLock，验证委托参数、锁登记映射与异常兜底逻辑）
- `RedisLockIntegrationTest`（Testcontainers 真实 Redis + 真实 RedissonClient 集成测试，`@Testcontainers(disabledWithoutDocker = true)`，Docker 不可用时整类自动跳过）

## 5. 涉及代码与上下文 (AI开发关键)
为了完成或修改此故事，AI 需要重点阅读以下核心代码文件：
- `sh-redis/src/main/java/com/wkclz/redis/helper/RedisLock.java`（分布式锁，内部整体委托 Redisson RLock，`(lockKey|requestId) → RLock` 登记映射支撑 releaseLock，5 个对外方法签名不变）
- `sh-redis/src/main/java/com/wkclz/redis/helper/LockHolder.java`（锁持有凭证，lockKey + requestId 两参构造器，未变更）
- `sh-redis/src/main/java/com/wkclz/redis/config/RedisConfig.java`（新增 RedissonClient Bean：单机模式复用 spring.data.redis 属性，`@ConditionalOnMissingBean`，`destroyMethod = "shutdown"`；新配置 `sh.redis.lock.watchdog-timeout`）
- `sh-bom/pom.xml`（redisson 4.9.0 版本属性与 dependencyManagement 条目）
- `sh-redis/pom.xml`（redisson 依赖）
