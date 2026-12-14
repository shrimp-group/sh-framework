# Redis 消息队列
- **所属模块**：sh-redis
- **优先级**：中
- **故事ID**：US-019

## 1. 用户故事 (User Story)
**作为** 业务开发者，
**我希望** 使用框架提供的 Redis 消息队列组件（List 轻量模型与 Stream 可靠模型），
**以便于** 在不需要引入专业 MQ 的场景下实现异步消息处理，并按可靠性需求选择对应模型。

## 1.1 双模型选型指引

| 模型 | 类 | 传输结构 | 可靠性 | 适用场景 |
|------|----|---------|--------|---------|
| List 轻量模型 | `RedisMessageQueueManager` | Redis List（queue: 前缀） | at-most-once：弹出后回调前崩溃存在丢失窗口 | 日志收集、允许少量丢失的异步通知 |
| Stream 可靠模型 | `RedisStreamMessageQueueManager` | Redis Stream（stream: 前缀） | at-least-once：XACK / PEL 重投 / 死信 | 订单、支付等不可丢消息场景 |

> **已知局限**：List 模型消息被 BLPOP 弹出后即从 Redis 移除，实例在回调业务前崩溃时消息丢失；需要可靠性保障请使用 Stream 模型。

## 流程图

### List 轻量模型

```mermaid
sequenceDiagram
    participant P as 生产者
    participant M as RedisMessageQueueManager
    participant R as Redis List
    participant VT as 消费虚拟线程
    participant L as MessageListener

    P->>M: sendMessage(queueName, message)
    M->>R: LPUSH queue:{name} message

    Note over VT: 每订阅独占一个虚拟线程
    VT->>R: LPOP queue:{name}（有界阻塞 5s）
    R-->>VT: 消息
    VT->>L: onMessage(message)
    alt Redis 异常
        Note over VT: 指数退避 5s→30s，不忙轮询
    end
    Note over M: unsubscribe / @PreDestroy<br/>虚拟线程最迟一个周期内退出
```

### Stream 可靠模型

```mermaid
sequenceDiagram
    participant P as 生产者
    participant M as RedisStreamMessageQueueManager
    participant C as StreamMessageListenerContainer
    participant R as Redis Stream
    participant L as MessageListener

    P->>M: send(queueName, message)
    M->>R: XADD stream:{name} payload=JSON

    Note over M: 订阅时 XGROUP CREATE（MKSTREAM 幂等）
    C->>R: XREADGROUP Group sh-queue-group
    R-->>C: 消息
    C->>L: onMessage(message)
    alt 处理成功
        C->>R: XACK（移出 PEL）
    else 处理异常
        Note over C: 不 ACK，留在 PEL
        C->>R: 兜底任务 XCLAIM 重投（min-idle-time 门槛）
        alt 投递次数 ≥ max-delivery
            C->>R: 写死信 stream:{name}:dead + XACK
        end
    end
```

## 2. 验收标准 (Acceptance Criteria)

### List 轻量模型
- [场景1] Given 调用 `sendMessage(queueName, message)`, When 消息发送, Then 消息被 LPUSH 到 Redis List
- [场景2] Given 已订阅 N 个队列（N > 4）, When 消息到达, Then 全部队列均正常消费（每订阅一个虚拟线程，无线程池饥饿）
- [场景3] Given 调用 `unsubscribe(queueName)`, When 取消订阅, Then 消费最迟一个阻塞周期（默认 5s）内停止，应用可正常退出
- [场景4] Given Redis 连接中断, When 消费循环弹出异常, Then 指数退避（5s→30s 封顶）后自动恢复，不形成忙轮询
- [异常场景] Given `onMessage()` 抛出异常或类型转换失败, When 消费失败, Then 仅记录 error 日志，不中断消费循环
- [异常场景] Given 对已订阅队列再次 subscribe, When 重复订阅, Then 返回 false 并记录 warn 日志

### Stream 可靠模型
- [场景5] Given 调用 `send(queueName, message)`, When 消息发送, Then 消息被 XADD 到 Redis Stream（Fastjson2 序列化，AutoType 白名单与 RedisHelper 一致）
- [场景6] Given 已订阅且消息到达, When `onMessage()` 正常返回, Then 消息被 XACK，从 PEL 移除
- [场景7] Given `onMessage()` 抛出异常, When 消费失败, Then 消息留在 PEL，兜底任务按 `min-idle-time` XCLAIM 重投
- [场景8] Given 同一消息投递次数达到 `max-delivery`, When 重投超限, Then 消息被 XACK 移出 PEL 并写入死信 `stream:{name}:dead`，同时记录 error 日志
- [场景9] Given 某实例消费后 ACK 前崩溃, When 消息遗留 PEL, Then 存活实例兜底任务认领并重投该消息
- [场景10] Given 调用 `unsubscribe(queueName)`, When 取消订阅, Then 容器订阅任务立即取消，无残留线程
- [异常场景] Given stream 不存在时订阅, When 创建消费组, Then MKSTREAM 自动创建空 stream，BUSYGROUP 静默忽略

## 3. 配置项

| 配置 | 默认值 | 说明 |
|------|-------|------|
| `sh.redis.queue.pop-timeout-seconds` | 5 | List 模型消费循环单轮阻塞时长（秒） |
| `sh.redis.queue.poll-timeout-seconds` | 2 | Stream 容器单轮 XREADGROUP 阻塞时长（秒） |
| `sh.redis.queue.auto-claim-interval-seconds` | 30 | Stream 兜底重投扫描间隔（秒） |
| `sh.redis.queue.min-idle-seconds` | 60 | PEL 消息最短闲置时长（秒），超过才认领重投 |
| `sh.redis.queue.max-delivery` | 5 | 最大投递次数，达到后进入死信 |
| `sh.redis.queue.claim-batch` | 64 | 单轮 PEL 检查的消息条数上限 |

## 4. 涉及代码与上下文 (AI开发关键)
- `sh-redis/src/main/java/com/wkclz/redis/queue/RedisMessageQueueManager.java`（List 模型管理器：虚拟线程消费 + 有界阻塞 + 指数退避 + @PreDestroy）
- `sh-redis/src/main/java/com/wkclz/redis/queue/RedisStreamMessageQueueManager.java`（Stream 可靠模型：消费组 + 自动 ACK + PEL 重投 + 死信）
- `sh-redis/src/main/java/com/wkclz/redis/queue/RedisMessageQueue.java` / `RedisMessageQueueImpl.java`（List 队列接口与实现，拉取式 API）
- `sh-redis/src/main/java/com/wkclz/redis/queue/MessageListener.java`（消息监听器接口，两套模型通用）
- `sh-redis/src/main/java/com/wkclz/redis/queue/RedisMessageQueueExample.java`（双模型使用示例）
- `sh-redis/src/main/java/com/wkclz/redis/config/RedisConfig.java`（StreamMessageListenerContainer Bean，`sh.redis.queue.poll-timeout-seconds`）
- `sh-redis/src/test/java/com/wkclz/redis/queue/RedisQueueIntegrationTest.java`（集成测试：优先 Testcontainers，回退本机 Redis，均不可用则跳过）
