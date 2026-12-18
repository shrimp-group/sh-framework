package com.wkclz.spring.helper;

import com.wkclz.core.exception.SystemException;
import com.wkclz.spring.config.SpringContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * SnowflakeHelper 单元测试
 * 测试 workerId/datacenterId 配置解析优先级、fail-fast 校验与 Spring 环境集成初始化
 *
 * @author shrimp
 */
@DisplayName("SnowflakeHelper 雪花 ID 测试")
class SnowflakeHelperTest {

    @AfterEach
    void tearDown() {
        new SpringContextHolder().destroy();
    }

    @Test
    @DisplayName("workerId 从配置属性生效")
    void testWorkerIdFromProperty() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty(SnowflakeHelper.WORKER_ID_PROPERTY, "3");

        assertEquals(3L, SnowflakeHelper.resolveId(env, "workerId", SnowflakeHelper.WORKER_ID_ENV, SnowflakeHelper.WORKER_ID_PROPERTY, null),
                "配置属性 sh.snowflake.worker-id=3 应解析为 3");
    }

    @Test
    @DisplayName("环境变量优先于配置属性")
    void testEnvVariablePriority() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty(SnowflakeHelper.WORKER_ID_ENV, "5");
        env.setProperty(SnowflakeHelper.WORKER_ID_PROPERTY, "3");

        assertEquals(5L, SnowflakeHelper.resolveId(env, "workerId", SnowflakeHelper.WORKER_ID_ENV, SnowflakeHelper.WORKER_ID_PROPERTY, null),
                "环境变量 SH_SNOWFLAKE_WORKER_ID=5 应优先于配置属性");
    }

    @Test
    @DisplayName("workerId 未配置时 fail-fast 抛 SystemException")
    void testWorkerIdMissing() {
        MockEnvironment env = new MockEnvironment();

        SystemException e = assertThrows(SystemException.class,
                () -> SnowflakeHelper.resolveId(env, "workerId", SnowflakeHelper.WORKER_ID_ENV, SnowflakeHelper.WORKER_ID_PROPERTY, null),
                "workerId 未配置应抛 SystemException");
        assertTrue(e.getMessage().contains(SnowflakeHelper.WORKER_ID_ENV), "消息应包含环境变量名 SH_SNOWFLAKE_WORKER_ID");
        assertTrue(e.getMessage().contains(SnowflakeHelper.WORKER_ID_PROPERTY), "消息应包含配置项 sh.snowflake.worker-id");
        assertTrue(e.getMessage().contains("0~31"), "消息应包含取值范围 0~31");
    }

    @Test
    @DisplayName("workerId 越界 -1 与 32 各抛 SystemException")
    void testWorkerIdOutOfRange() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty(SnowflakeHelper.WORKER_ID_ENV, "-1");
        assertThrows(SystemException.class,
                () -> SnowflakeHelper.resolveId(env, "workerId", SnowflakeHelper.WORKER_ID_ENV, SnowflakeHelper.WORKER_ID_PROPERTY, null),
                "-1 越界应抛 SystemException");

        env.setProperty(SnowflakeHelper.WORKER_ID_ENV, "32");
        assertThrows(SystemException.class,
                () -> SnowflakeHelper.resolveId(env, "workerId", SnowflakeHelper.WORKER_ID_ENV, SnowflakeHelper.WORKER_ID_PROPERTY, null),
                "32 越界应抛 SystemException");
    }

    @Test
    @DisplayName("workerId 非数字 abc 抛 SystemException")
    void testWorkerIdNotNumber() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty(SnowflakeHelper.WORKER_ID_PROPERTY, "abc");

        assertThrows(SystemException.class,
                () -> SnowflakeHelper.resolveId(env, "workerId", SnowflakeHelper.WORKER_ID_ENV, SnowflakeHelper.WORKER_ID_PROPERTY, null),
                "非数字 abc 应抛 SystemException");
    }

    @Test
    @DisplayName("datacenterId 未配置时默认 0")
    void testDatacenterIdDefault() {
        MockEnvironment env = new MockEnvironment();

        assertEquals(0L, SnowflakeHelper.resolveId(env, "datacenterId", SnowflakeHelper.DATACENTER_ID_ENV, SnowflakeHelper.DATACENTER_ID_PROPERTY, SnowflakeHelper.DEFAULT_DATACENTER_ID),
                "datacenterId 未配置应返回默认值 0");
    }

    @Test
    @DisplayName("datacenterId 显式配置生效")
    void testDatacenterIdFromProperty() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty(SnowflakeHelper.DATACENTER_ID_PROPERTY, "7");

        assertEquals(7L, SnowflakeHelper.resolveId(env, "datacenterId", SnowflakeHelper.DATACENTER_ID_ENV, SnowflakeHelper.DATACENTER_ID_PROPERTY, SnowflakeHelper.DEFAULT_DATACENTER_ID),
                "配置属性 sh.snowflake.datacenter-id=7 应解析为 7");
    }

    @Test
    @DisplayName("集成：Spring 环境注入 workerId=1，ID 位段与唯一性校验")
    void testGetSnowflakeIdIntegration() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty(SnowflakeHelper.WORKER_ID_PROPERTY, "1");
        ApplicationContext ctx = mock(ApplicationContext.class);
        when(ctx.getEnvironment()).thenReturn(env);
        new SpringContextHolder().setApplicationContext(ctx);

        long id1 = SnowflakeHelper.getSnowflakeId();
        long id2 = SnowflakeHelper.getSnowflakeId();

        assertTrue(id1 > 0, "ID 应为正数");
        assertNotEquals(id1, id2, "连续两次取值应不同");
        assertEquals(1L, (id1 >> 12) & 31, "workerId 位段应为 1");
        assertEquals(0L, (id1 >> 17) & 31, "datacenterId 位段应为默认 0");
    }
}
