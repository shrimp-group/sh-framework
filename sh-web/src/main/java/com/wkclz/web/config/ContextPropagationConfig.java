package com.wkclz.web.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.task.SimpleAsyncTaskExecutorCustomizer;
import org.springframework.boot.task.ThreadPoolTaskExecutorCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.support.ContextPropagatingTaskDecorator;

/**
 * 异步上下文传递配置
 * 为 Boot 自动装配的 task executor（默认线程池与虚拟线程两种模式）注册上下文传递装饰器：
 * @Async/池任务提交时自动快照、执行前恢复、执行后清理 IdentityContext，下游零配置
 *
 * @author shrimp
 */
@Slf4j
@Configuration
public class ContextPropagationConfig {

    /**
     * 无状态装饰器，线程安全，线程池/虚拟线程两种 executor 共享同一实例
     */
    private static final ContextPropagatingTaskDecorator TASK_DECORATOR = new ContextPropagatingTaskDecorator();

    /**
     * 线程池模式 executor（applicationTaskExecutor 默认模式）上下文传递
     */
    @Bean
    public ThreadPoolTaskExecutorCustomizer threadPoolTaskExecutorCustomizer() {
        log.info("register ThreadPoolTaskExecutorCustomizer, context propagation enabled for pool executors");
        return executor -> executor.setTaskDecorator(TASK_DECORATOR);
    }

    /**
     * 虚拟线程模式 executor（spring.threads.virtual.enabled=true）上下文传递
     */
    @Bean
    public SimpleAsyncTaskExecutorCustomizer simpleAsyncTaskExecutorCustomizer() {
        log.info("register SimpleAsyncTaskExecutorCustomizer, context propagation enabled for virtual thread executors");
        return executor -> executor.setTaskDecorator(TASK_DECORATOR);
    }
}
