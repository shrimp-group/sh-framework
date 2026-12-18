package com.wkclz.spring.config;

import com.wkclz.core.exception.SystemException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SensitiveConfigEnvironmentPostProcessor 单元与集成测试
 * 覆盖全源包装、透明解密、普通值透传、解密缓存、@Value 注入与口令缺失 fail-fast
 *
 * @author shrimp
 */
@DisplayName("SensitiveConfigEnvironmentPostProcessor 环境透明解密测试")
class SensitiveConfigEnvironmentPostProcessorTest {

    private static final String PASSWORD = "epp-test-password";
    private static final String SECRET_PLAIN = "db-password-明文";

    private final AtomicInteger supplierCalls = new AtomicInteger();

    /** 带调用计数的测试处理器 */
    private SensitiveConfigEnvironmentPostProcessor countingProcessor() {
        supplierCalls.set(0);
        return new SensitiveConfigEnvironmentPostProcessor(() -> {
            supplierCalls.incrementAndGet();
            return PASSWORD;
        });
    }

    private StandardEnvironment environmentWith(String encSecret) {
        StandardEnvironment env = new StandardEnvironment();
        Map<String, Object> props = new HashMap<>();
        props.put("secret", encSecret);
        props.put("plain", "plain-value");
        props.put("number", 42);
        env.getPropertySources().addFirst(new MapPropertySource("test", props));
        return env;
    }

    @Test
    @DisplayName("单元：包装全部 Enumerable 源，ENC 值透明解密，普通值与类型透传")
    void testPostProcessWrapsAndDecrypts() {
        StandardEnvironment env = environmentWith(ConfigCryptoHelper.encrypt(SECRET_PLAIN, PASSWORD));

        countingProcessor().postProcessEnvironment(env, null);

        for (PropertySource<?> source : env.getPropertySources()) {
            assertInstanceOf(EncryptablePropertySource.class, source, "源应全部被包装: " + source.getName());
        }
        assertEquals(SECRET_PLAIN, env.getProperty("secret"), "ENC 值应解密为明文");
        assertEquals("plain-value", env.getProperty("plain"), "普通值应原样透传");
        assertEquals(42, env.getProperty("number", Integer.class), "非 String 值应保持原类型");
    }

    @Test
    @DisplayName("单元：重复解析返回缓存，口令 supplier 仅调用一次")
    void testDecryptedResultCached() {
        StandardEnvironment env = environmentWith(ConfigCryptoHelper.encrypt(SECRET_PLAIN, PASSWORD));

        countingProcessor().postProcessEnvironment(env, null);

        assertEquals(SECRET_PLAIN, env.getProperty("secret"));
        int callsAfterFirst = supplierCalls.get();
        assertEquals(1, callsAfterFirst, "首次解析应取一次口令");
        assertEquals(SECRET_PLAIN, env.getProperty("secret"));
        assertEquals(SECRET_PLAIN, env.getProperty("secret"));
        assertEquals(callsAfterFirst, supplierCalls.get(), "缓存命中不应再取口令");
    }

    @Test
    @DisplayName("集成：@Value 透明注入解密明文")
    void testValueInjection() {
        StandardEnvironment env = environmentWith(ConfigCryptoHelper.encrypt(SECRET_PLAIN, PASSWORD));

        countingProcessor().postProcessEnvironment(env, null);

        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.setEnvironment(env);
        context.register(SecretConfig.class);
        try {
            context.refresh();
            SecretConfig bean = context.getBean(SecretConfig.class);
            assertEquals(SECRET_PLAIN, bean.secret, "@Value 注入应为解密明文");
            assertEquals("plain-value", bean.plain);
        } finally {
            context.close();
        }
    }

    @Test
    @DisplayName("fail-fast：口令缺失时解析 ENC 属性抛 SystemException")
    void testFailFastWhenPasswordMissing() {
        StandardEnvironment env = environmentWith(ConfigCryptoHelper.encrypt(SECRET_PLAIN, PASSWORD));

        new SensitiveConfigEnvironmentPostProcessor(() -> null).postProcessEnvironment(env, null);

        SystemException e = assertThrows(SystemException.class, () -> env.getProperty("secret"),
                "口令缺失应 fail-fast");
        assertTrue(e.getMessage().contains(ConfigCryptoHelper.PASSWORD_ENV), "消息应提示配置口令环境变量");
        assertEquals("plain-value", env.getProperty("plain"), "非 ENC 属性不受影响");
    }

    @Configuration(proxyBeanMethods = false)
    static class SecretConfig {

        @Value("${secret}")
        String secret;

        @Value("${plain}")
        String plain;
    }
}
