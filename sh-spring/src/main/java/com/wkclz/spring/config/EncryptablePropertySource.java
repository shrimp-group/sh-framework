package com.wkclz.spring.config;

import com.wkclz.core.exception.SystemException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.origin.OriginTrackedValue;
import org.springframework.core.env.EnumerablePropertySource;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * PropertySource 装饰器：ENC(...) 格式的属性值透明解密，其余值原样透传（含 OriginTrackedValue 包装值）。
 * 解密结果按属性名缓存，同一属性仅解密一次；口令懒初始化，缺失或解密失败 fail-fast。
 */
public class EncryptablePropertySource<T> extends EnumerablePropertySource<T> {

    private static final Logger log = LoggerFactory.getLogger(EncryptablePropertySource.class);

    private final EnumerablePropertySource<T> delegate;
    private final Supplier<String> passwordSupplier;
    private final ConcurrentHashMap<String, String> decryptedCache = new ConcurrentHashMap<>();

    public EncryptablePropertySource(EnumerablePropertySource<T> delegate, Supplier<String> passwordSupplier) {
        super(delegate.getName(), delegate.getSource());
        this.delegate = delegate;
        this.passwordSupplier = passwordSupplier;
    }

    @Override
    public String[] getPropertyNames() {
        return delegate.getPropertyNames();
    }

    @Override
    public Object getProperty(String name) {
        Object value = delegate.getProperty(name);
        Object unwrapped = value instanceof OriginTrackedValue originTracked ? originTracked.getValue() : value;
        if (unwrapped instanceof String strValue && ConfigCryptoHelper.isEncrypted(strValue)) {
            return decryptedCache.computeIfAbsent(name, key -> decrypt(strValue, key));
        }
        return value;
    }

    private String decrypt(String encValue, String name) {
        String password = passwordSupplier.get();
        if (password == null || password.isEmpty()) {
            log.error("属性 {} 为 ENC 加密值但解密口令未配置", name);
            throw SystemException.of("属性 {} 为 ENC 加密值但解密口令未配置，请配置环境变量 {}",
                    name, ConfigCryptoHelper.PASSWORD_ENV);
        }
        String plain = ConfigCryptoHelper.decrypt(encValue, password);
        log.info("属性 {} 的 ENC 值已透明解密", name);
        return plain;
    }
}
