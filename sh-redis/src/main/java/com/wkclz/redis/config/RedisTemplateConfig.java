package com.wkclz.redis.config;

import com.wkclz.redis.serializer.Fastjson2JsonRedisSerializer;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * RedisTemplate 序列化定制。
 * redisTemplate / stringRedisTemplate bean 由 Spring Boot 自动注册（不自建同名 bean，避免与
 * DataRedisAutoConfiguration 冲突）；本类通过 BeanPostProcessor 在 redisTemplate 初始化前织入
 * 序列化器：key/hashKey=String，value/hashValue=Fastjson2（含 AutoType 白名单），注册顺序无关
 *
 * @author wkclz
 * @date 2024-07-15
 */
@AutoConfiguration
public class RedisTemplateConfig {

    @Bean
    public static BeanPostProcessor redisTemplateSerializerCustomizer(RedisConfig redisConfig) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessBeforeInitialization(Object bean, String beanName) {
                if ("redisTemplate".equals(beanName) && bean instanceof RedisTemplate) {
                    @SuppressWarnings("unchecked")
                    RedisTemplate<Object, Object> template = (RedisTemplate<Object, Object>) bean;
                    StringRedisSerializer stringSerializer = new StringRedisSerializer();
                    template.setKeySerializer(stringSerializer);
                    template.setHashKeySerializer(stringSerializer);
                    Fastjson2JsonRedisSerializer<Object> jsonSerializer =
                        new Fastjson2JsonRedisSerializer<>(Object.class, redisConfig.getAutoTypeWhitelist());
                    template.setValueSerializer(jsonSerializer);
                    template.setHashValueSerializer(jsonSerializer);
                }
                return bean;
            }
        };
    }

}
