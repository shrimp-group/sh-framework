# 雪花 ID 与系统初始化
- **所属模块**：sh-spring
- **优先级**：中
- **故事ID**：US-023

## 1. 用户故事 (User Story)
**作为** 业务开发者，
**我希望** 通过 SnowflakeHelper 生成全局唯一的雪花 ID，且系统启动时自动识别运行环境，
**以便于** 分布式环境下生成有序唯一 ID，同时根据环境（DEV/SIT/UAT/PROD）差异化处理。

## 流程图

```mermaid
flowchart TD
    A[SnowflakeHelper.getSnowflakeId] --> B[懒加载 HuTool Snowflake]
    B --> C[解析 workerId<br/>环境变量 SH_SNOWFLAKE_WORKER_ID → 配置项 sh.snowflake.worker-id<br/>均未配置 fail-fast 抛 SystemException]
    C --> D[解析 datacenterId<br/>环境变量 SH_SNOWFLAKE_DATACENTER_ID → 配置项 sh.snowflake.datacenter-id<br/>未配置默认 0]
    D --> E[Snowflake.nextId]
    E --> F{时钟回拨幅度?}
    F -->|小于 2 秒| G[沿用上次时间戳无缝容忍]
    F -->|大于等于 2 秒| H[抛出 IllegalStateException]
    F -->|无回拨| I[生成 64 位 Long 型 ID]
    G --> I
    I --> J[返回唯一 ID]

    subgraph 系统初始化
        K[Sys implements ApplicationRunner] --> L[读取 spring.profiles.active]
        L --> M[推断 EnvType<br/>DEV/SIT/UAT/PROD]
        M --> N[AtomicReference 存储当前环境]
    end
```

## 2. 验收标准 (Acceptance Criteria)
- [场景1] Given 调用 SnowflakeHelper.getSnowflakeId(), When 生成 ID, Then 返回 64 位 Long 型唯一 ID
- [场景2] Given spring.profiles.active=prod, When 系统启动, Then Sys.getCurrentEnv() 返回 EnvType.PROD
- [场景3] Given 各实例通过环境变量 SH_SNOWFLAKE_WORKER_ID 或配置项 sh.snowflake.worker-id 配置不同 workerId（0~31）, When 同环境多实例部署, Then 各实例 ID 无碰撞
- [场景4] Given 环境变量 SH_SNOWFLAKE_WORKER_ID 与配置项 sh.snowflake.worker-id 同时存在, When 解析 workerId, Then 环境变量优先
- [场景5] Given 环境变量 SH_SNOWFLAKE_DATACENTER_ID 与配置项 sh.snowflake.datacenter-id 均未配置, When 解析 datacenterId, Then 使用默认值 0
- [异常场景1] Given workerId 未配置, When 首次生成 ID, Then log.error 后抛出 SystemException，消息包含配置方式与取值范围 0~31
- [异常场景2] Given workerId/datacenterId 配置值非法或越界（0~31 之外）, When 解析 ID, Then log.error 后抛出 SystemException
- [异常场景3] Given 时钟回拨小于 2 秒, When 生成 ID, Then 无缝容忍并持续产出单调 ID；回拨大于等于 2 秒时抛出 IllegalStateException

## 3. 涉及代码与上下文 (AI开发关键)
为了完成或修改此故事，AI 需要重点阅读以下核心代码文件：
- `sh-spring/src/main/java/com/wkclz/spring/helper/SnowflakeHelper.java` (雪花ID辅助类，底层 HuTool Snowflake，workerId/datacenterId 由环境变量或配置属性显式分配)
- `sh-spring/src/test/java/com/wkclz/spring/helper/SnowflakeHelperTest.java` (配置解析与集成初始化测试)
- `sh-spring/src/main/java/com/wkclz/spring/config/Sys.java` (系统初始化器，ApplicationRunner+环境判断)
- `sh-core/src/main/java/com/wkclz/core/enums/EnvType.java` (环境类型枚举，DEV/SIT/UAT/PROD)
