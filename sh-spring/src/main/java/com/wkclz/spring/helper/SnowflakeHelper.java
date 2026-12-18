package com.wkclz.spring.helper;

import cn.hutool.core.lang.Snowflake;
import com.wkclz.core.exception.SystemException;
import com.wkclz.spring.config.SpringContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;

/**
 * 雪花 ID 辅助类，workerId/datacenterId 由环境变量或配置属性显式分配，workerId 未配置时 fail-fast
 *
 * @author shrimp
 */
public class SnowflakeHelper {

    private static final Logger logger = LoggerFactory.getLogger(SnowflakeHelper.class);

    public static final String WORKER_ID_ENV = "SH_SNOWFLAKE_WORKER_ID";
    public static final String WORKER_ID_PROPERTY = "sh.snowflake.worker-id";
    public static final String DATACENTER_ID_ENV = "SH_SNOWFLAKE_DATACENTER_ID";
    public static final String DATACENTER_ID_PROPERTY = "sh.snowflake.datacenter-id";
    public static final Long DEFAULT_DATACENTER_ID = 0L;
    private static final long MIN_ID = 0L;
    private static final long MAX_ID = 31L;

    private static Snowflake SNOWFLAKE = null;

    /**
     * 生成唯一序列，首次调用懒初始化
     */
    public static synchronized long getSnowflakeId() {
        if (SNOWFLAKE == null) {
            Environment env = SpringContextHolder.getApplicationContext().getEnvironment();
            long workerId = resolveId(env, "workerId", WORKER_ID_ENV, WORKER_ID_PROPERTY, null);
            long datacenterId = resolveId(env, "datacenterId", DATACENTER_ID_ENV, DATACENTER_ID_PROPERTY, DEFAULT_DATACENTER_ID);
            SNOWFLAKE = new Snowflake(workerId, datacenterId);
            logger.info("Snowflake init, workerId: {}, datacenterId: {}", workerId, datacenterId);
        }
        return SNOWFLAKE.nextId();
    }

    /**
     * 解析 ID 配置：环境变量优先于配置属性，空白视为未配置；无默认值且未配置时 fail-fast
     */
    static long resolveId(Environment env, String idName, String envKey, String propertyKey, Long defaultId) {
        String value = env.getProperty(envKey);
        if (isBlank(value)) {
            value = env.getProperty(propertyKey);
        }
        if (isBlank(value)) {
            if (defaultId == null) {
                logger.error("雪花ID {} 未配置, envKey: {}, propertyKey: {}", idName, envKey, propertyKey);
                throw SystemException.of("雪花ID {} 未配置, 请设置环境变量 {} 或配置项 {} (取值 0~31)", idName, envKey, propertyKey);
            }
            return defaultId;
        }

        value = value.trim();
        long id;
        try {
            id = Long.parseLong(value);
        } catch (NumberFormatException e) {
            logger.error("雪花ID {} 配置值非法: {}", idName, value);
            throw SystemException.of("雪花ID {} 配置值 {} 非法, 取值 0~31", idName, value);
        }
        if (id < MIN_ID || id > MAX_ID) {
            logger.error("雪花ID {} 配置值越界: {}", idName, value);
            throw SystemException.of("雪花ID {} 配置值 {} 越界, 取值 0~31", idName, value);
        }
        return id;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
