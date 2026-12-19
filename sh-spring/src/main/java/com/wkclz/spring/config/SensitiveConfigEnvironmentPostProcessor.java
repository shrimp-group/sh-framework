package com.wkclz.spring.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 环境后置处理器：将 Environment 中全部 EnumerablePropertySource 包装为 EncryptablePropertySource，
 * 使 @Value / @ConfigurationProperties / Environment.getProperty / Binder 对 ENC(...) 值透明解密。
 *
 * <p>order 为 Ordered.LOWEST_PRECEDENCE，晚于 ConfigDataEnvironmentPostProcessor 执行，保证配置数据源已就绪。
 * 已知局限：本处理器之后动态新增的 PropertySource 与非 EnumerablePropertySource 不参与解密。</p>
 */
public class SensitiveConfigEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    private static final Logger log = LoggerFactory.getLogger(SensitiveConfigEnvironmentPostProcessor.class);

    /**
     * spring-test TestPropertySourceUtils 内联测试属性源名称（常量为 public，但 spring-test 仅测试范围可见，此处按字面量声明）
     */
    static final String TEST_INLINED_PROPERTY_SOURCE_NAME = "Inlined Test Properties";

    private final Supplier<String> passwordSupplier;

    /** 生产构造器：口令仅从环境变量 SH_CONFIG_DECRYPT_PASSWORD 读取，无任何配置文件入口 */
    public SensitiveConfigEnvironmentPostProcessor() {
        this(() -> System.getenv(ConfigCryptoHelper.PASSWORD_ENV));
    }

    /** 测试构造器：口令来源可注入 */
    SensitiveConfigEnvironmentPostProcessor(Supplier<String> passwordSupplier) {
        this.passwordSupplier = passwordSupplier;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        MutablePropertySources sources = environment.getPropertySources();
        List<EnumerablePropertySource<?>> enumerableSources = new ArrayList<>();
        for (PropertySource<?> source : sources) {
            if (!(source instanceof EnumerablePropertySource<?>) || source instanceof EncryptablePropertySource) {
                continue;
            }
            // Boot 4.2 SpringBootTestRandomPortContextCustomizer 对该源 checkcast MapPropertySource，
            // 包装会导致 ClassCastException；内联测试属性无 ENC 解密需求，跳过
            if (TEST_INLINED_PROPERTY_SOURCE_NAME.equals(source.getName())) {
                continue;
            }
            enumerableSources.add((EnumerablePropertySource<?>) source);
        }
        for (EnumerablePropertySource<?> source : enumerableSources) {
            sources.replace(source.getName(), new EncryptablePropertySource<>(source, passwordSupplier));
        }
        log.info("SensitiveConfigEnvironmentPostProcessor 已包装 {} 个 PropertySource", enumerableSources.size());
    }
}
