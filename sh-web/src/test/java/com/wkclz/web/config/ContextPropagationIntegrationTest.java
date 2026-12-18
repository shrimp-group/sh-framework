package com.wkclz.web.config;

import com.wkclz.core.identity.IdentityContext;
import com.wkclz.core.identity.UserIdentity;
import com.wkclz.web.helper.LocalThreadHelper;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.core.task.AsyncTaskExecutor;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 异步上下文传递集成测试
 * 验证 ContextPropagationConfig 注册的 ThreadPoolTaskExecutorCustomizer 生效：
 * applicationTaskExecutor 提交的任务可看到主线程 IdentityContext，且执行完成后无残留
 *
 * @author shrimp
 */
@SpringBootTest(classes = ContextPropagationIntegrationTest.TestApp.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DisplayName("异步上下文传递集成测试")
class ContextPropagationIntegrationTest {

    /**
     * 最小启动上下文：仅装配 task executor 自动配置与 com.wkclz.web.config 组件，
     * 真实走 Boot TaskExecutorBuilder + ThreadPoolTaskExecutorCustomizer 装配路径
     */
    @SpringBootConfiguration
    @ImportAutoConfiguration(TaskExecutionAutoConfiguration.class)
    @ComponentScan(basePackageClasses = ContextPropagationConfig.class)
    static class TestApp {
    }

    @Resource(name = "applicationTaskExecutor")
    private AsyncTaskExecutor taskExecutor;

    @AfterEach
    void tearDown() {
        IdentityContext.clear();
        LocalThreadHelper.clear();
    }

    @Test
    @DisplayName("异步任务可见当前线程身份上下文")
    void testAsyncTaskSeesIdentity() throws Exception {
        UserIdentity identity = new UserIdentity();
        identity.setUserCode("u-async");
        IdentityContext.set(identity, "tok-async");
        try {
            CompletableFuture<String> future = new CompletableFuture<>();
            taskExecutor.execute(() -> future.complete(IdentityContext.getUserCode()));

            assertEquals("u-async", future.get(5, TimeUnit.SECONDS), "异步任务应通过装饰器恢复主线程身份");
        } finally {
            IdentityContext.clear();
        }
    }

    @Test
    @DisplayName("任务完成后池线程无身份残留")
    void testNoResidueAfterCompletion() throws Exception {
        CompletableFuture<String> future = new CompletableFuture<>();
        taskExecutor.execute(() -> future.complete(IdentityContext.getUserCode()));

        assertNull(future.get(5, TimeUnit.SECONDS), "主线程已清理且装饰器执行后重置，池线程不应残留身份");
    }
}
