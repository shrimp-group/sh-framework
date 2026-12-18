package com.wkclz.web.config;

import com.wkclz.web.interceptor.ThreadLocalCleanupInterceptor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 注册请求完成后的 LocalThreadHelper 定点清理拦截器
 *
 * @author shrimp
 */
@Slf4j
@Configuration
public class ShWebMvcConfigurer implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        log.info("register ThreadLocalCleanupInterceptor");
        registry.addInterceptor(new ThreadLocalCleanupInterceptor());
    }
}
