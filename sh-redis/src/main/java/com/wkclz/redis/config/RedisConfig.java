package com.wkclz.redis.config;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.stream.StreamMessageListenerContainer;

import java.time.Duration;
import java.util.List;

@Slf4j
@Data
@Configuration
public class RedisConfig {

    @Value("${spring.data.redis.host:localhost}")
    private String host;
    @Value("${spring.data.redis.port:6379}")
    private int port;
    @Value("${spring.data.redis.password:}")
    private String password;
    @Value("${spring.data.redis.database:0}")
    private int database;

    /**
     * AutoType 白名单扩展，允许用户自定义额外的包路径前缀。
     * 默认白名单（com.wkclz. / java.util. / java.lang. / java.time.）已在序列化器中硬编码，
     * 此配置项用于扩展白名单以支持业务自定义类。
     */
    @Value("${sh.redis.auto-type-whitelist:}")
    private List<String> autoTypeWhitelist;

    /** Stream 容器单轮 XREADGROUP 阻塞时长（秒） */
    @Value("${sh.redis.queue.poll-timeout-seconds:2}")
    private long streamPollTimeoutSeconds;

    @Bean
    public RedisMessageListenerContainer redisMessageListenerContainer(RedisConnectionFactory connectionFactory) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        return container;
    }

    /**
     * Redis Stream 消息监听容器，承载 RedisStreamMessageQueueManager 的全部订阅，
     * 线程生命周期随容器启停，应用关闭时自动停止
     */
    @Bean
    public StreamMessageListenerContainer<String, MapRecord<String, String, String>> streamMessageListenerContainer(RedisConnectionFactory connectionFactory) {
        StreamMessageListenerContainer.StreamMessageListenerContainerOptions<String, MapRecord<String, String, String>> options =
            StreamMessageListenerContainer.StreamMessageListenerContainerOptions.builder()
                .serializer(RedisSerializer.string())
                .batchSize(10)
                .pollTimeout(Duration.ofSeconds(streamPollTimeoutSeconds))
                .errorHandler(t -> log.error("Stream message listener container error: ", t))
                .build();

        StreamMessageListenerContainer<String, MapRecord<String, String, String>> container =
            StreamMessageListenerContainer.create(connectionFactory, options);
        container.start();
        return container;
    }

}
