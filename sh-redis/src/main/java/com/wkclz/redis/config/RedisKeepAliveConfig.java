package com.wkclz.redis.config;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientConfigurationBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;

import java.time.Duration;

/**
 * Lettuce 客户端定制（Socket 层保活）。
 * 通过 Boot 扩展点 LettuceClientConfigurationBuilderCustomizer 织入 Boot 自建的 redisConnectionFactory，
 * 不再自建同名工厂（与 LettuceConnectionConfiguration 冲突）；连接属性全部复用 spring.data.redis.*
 *
 * @author shrimp
 */
@Configuration
public class RedisKeepAliveConfig {

    @Bean
    public LettuceClientConfigurationBuilderCustomizer lettuceKeepAliveCustomizer() {
        return builder -> {
            // Socket 层保活
            SocketOptions socketOptions = SocketOptions.builder()
                .keepAlive(true)
                .tcpNoDelay(true)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
            ClientOptions clientOptions = ClientOptions.builder()
                .socketOptions(socketOptions)
                .build();
            builder.clientOptions(clientOptions);
            // 必须 <= spring.data.redis.timeout
            builder.commandTimeout(Duration.ofSeconds(5));
        };
    }
}
