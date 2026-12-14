# Redis ID 生成器
- **所属模块**：sh-redis
- **优先级**：中
- **故事ID**：US-018

## 1. 用户故事 (User Story)
**作为** 业务开发者，
**我希望** 通过 RedisIdGenerator 生成全局唯一、有序且可读的 ID，
**以便于** 在分布式环境下为业务数据生成唯一标识，且 ID 包含时间信息便于排序。

## 实现说明

对外入口为 `RedisIdGenerator`（兼容门面），内部实现收敛到 `TimestampSequenceGenerator`（时间戳序列唯一 ID 生成器）：

- 序列号由 Redis 按秒协调：`INCRBY key step`（key = `id:ts:seq:{businessType}:{epochSecond}`，TTL 60 秒），全局唯一由 Redis 单点协调保证，无机器标识撞号问题；时间戳与 key 同源同一秒（单次读时钟）
- 步长自适应随机：按上一秒实际生成量动态调整，同一秒内趋势递增
- Redis 不可用时抛出 SystemException 阻止 ID 生成（宁可不可用，不可重复）
- 序列接近耗尽时主动等待下一秒，避免阻塞
- 时间格式 `yyMMddHHmmss` + 4 位序列号，共 16 位纯数字

## 对外方法（签名不变）

| 方法 | 返回类型 | 说明 |
|------|----------|------|
| `generateNumericId(type)` | `long` | 纯数字 ID（压缩前） |
| `generateNumericIdWithPrefix(prefix)` | `String` | prefix + 纯数字（压缩前） |
| `generateBase32Id(type)` | `String` | Base32 编码（推荐，全小写+数字，适用于大小写不敏感场景） |
| `generateBase32IdWithPrefix(prefix)` | `String` | prefix + Base32 编码（推荐，全小写+数字，适用于大小写不敏感场景） |
| ~~`generateBase62Id(type)`~~ | `String` | @Deprecated，内部路由 Base32 编码 |
| ~~`generateBase62IdWithPrefix(prefix)`~~ | `String` | @Deprecated，内部路由 Base32 编码 |
| ~~`generateIdWithType(type)`~~ | `String` | @Deprecated，委托 `generateBase32Id` |
| ~~`generateIdWithPrefix(prefix)`~~ | `String` | @Deprecated，委托 `generateBase32IdWithPrefix` |

## 流程图

```mermaid
flowchart TD
    A[公共方法入口<br/>RedisIdGenerator 兼容门面] --> B[委托 TimestampSequenceGenerator.generate<br/>businessType 隔离序列]
    B --> C[取当前秒<br/>自适应步长 step]
    C --> D[Redis INCRBY key step<br/>key 按秒隔离，TTL 60s]
    D --> E{Redis 可用?}
    E -->|是| F[获得全局协调序列号]
    E -->|否| G[抛出 SystemException<br/>阻止 ID 生成]
    F --> H{超过主动等待阈值?}
    H -->|是| I[等待下一秒重新生成]
    H -->|否| J[拼接: yyMMddHHmmss + 4位序列号]
    I --> C
    J --> K{调用方需要编码?}
    K -->|数字组| L[parseLong 返回 long 或 prefix + 数字串]
    K -->|编码组| M[Base32 编码缩短ID]
    M --> N[添加前缀<br/>如 user_ + Base32编码]
    L --> O[返回]
    N --> O
```

## 2. 验收标准 (Acceptance Criteria)
- [场景1] Given 调用 generateBase32IdWithPrefix("ORDER"), When 生成 ID, Then 格式为 "ORDER" + 32进制编码字符串
- [场景2] Given 调用 generateNumericIdWithPrefix("ORDER"), When 生成 ID, Then 格式为 "ORDER" + 纯数字字符串（与场景1同一原始 ID 的编码前后形态）
- [场景3] Given 调用 generateNumericId("order"), When 生成 ID, Then 返回 long 类型纯数字
- [场景4] Given 多实例并发调用, When 生成 ID, Then 序列号由 Redis 按秒协调（INCRBY），不产生重复 ID（无机器标识参与）
- [场景5] Given Redis 不可用, When 调用 ID 生成, Then 抛出 SystemException 阻止生成，不产生重复 ID
- [场景6] Given 同一原始 ID, When 分别调用数字组与编码组方法, Then 编码组结果为数字组结果的 Base32 编码
- [场景7] Given 大小写不敏感的存储环境（如 MySQL CI collation 唯一索引）, When 两个不同原始 ID 分别生成 Base32 编码, Then 编码互不相同且折叠大小写后仍互不相同（唯一性保持）
- [异常场景] Given 同一秒内序列号超过主动等待阈值, When 继续生成 ID, Then 主动等待下一秒后重新生成，不阻塞调用方

## 3. 涉及代码与上下文 (AI开发关键)
为了完成或修改此故事，AI 需要重点阅读以下核心代码文件：
- `sh-redis/src/main/java/com/wkclz/redis/helper/RedisIdGenerator.java` (ID生成器兼容门面，数字组 generateNumericId 系列 + 编码组 generateBase32Id 系列（推荐）+ 兼容组 generateBase62Id 系列（@Deprecated，内部路由 Base32），对外签名不变)
- `sh-redis/src/main/java/com/wkclz/redis/helper/TimestampSequenceGenerator.java` (内部实现，按秒 Redis INCRBY 协调序列 + 自适应步长 + 本地降级)
