package com.wkclz.redis.helper;

import com.wkclz.core.exception.SystemException;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/**
 * Redis ID生成器（兼容门面）
 * 序列号由 Redis 按秒协调（INCRBY + 自适应步长），全局唯一，Redis 不可用时自动降级本地序列
 * 内部委托 {@link TimestampSequenceGenerator}，对外方法签名保持不变
 * 每秒最多生成1w个ID
 *
 * <p>对外方法按返回类型分为三组：</p>
 * <ul>
 *   <li>数字组：{@link #generateNumericId(String)} / {@link #generateNumericIdWithPrefix(String)} 返回压缩前的纯数字</li>
 *   <li>编码组：{@link #generateBase32Id(String)} / {@link #generateBase32IdWithPrefix(String)} 返回 Base32 压缩后的短编码，全小写 + 数字，适用于大小写不敏感场景</li>
 * </ul>
 *
 * @author wkclz
 * @date 2024-07-15
 */
@Component
public class RedisIdGenerator {

    @Resource
    private TimestampSequenceGenerator timestampSequenceGenerator;

    // 基础时间（2024-01-01 00:00:00）
    private static final long BASE_TIME = 1704067200000L;
    // 32进制字符集（Crockford 变体，排除易混淆的 i/l/o/u）
    private static final char[] BASE32_CHARS = "0123456789abcdefghjkmnpqrstvwxyz".toCharArray();

    /**
     * 生成纯数字 ID（不含前缀，压缩前）
     *
     * @param businessType 业务类型（用于 Redis key 隔离，null/空 时使用 "default"）
     * @return 原始数字 ID
     */
    public long generateNumericId(String businessType) {
        return Long.parseLong(timestampSequenceGenerator.generate(businessType));
    }

    /**
     * 生成带前缀的纯数字 ID（压缩前）
     *
     * @param prefix ID 前缀（如 "user_"），不可为空
     * @return 前缀 + 纯数字字符串
     */
    public String generateNumericIdWithPrefix(String prefix) {
        if (StringUtils.isBlank(prefix)) {
            throw SystemException.of("prefix 不能为空！");
        }
        return prefix + timestampSequenceGenerator.generate(prefix);
    }

    /**
     * 生成编码 ID（不含前缀，兼容方法名，内部为 Base32 编码）
     *
     * @param businessType 业务类型（用于 Redis key 隔离，null/空 时使用 "default"）
     * @return Base32 编码字符串
     * @deprecated Base62 编码包含大小写字母，在大小写不敏感场景存在唯一性冲突风险，内部已切换为 Base32 编码，请使用 {@link #generateBase32Id(String)}
     */
    @Deprecated
    public String generateBase62Id(String businessType) {
        return generateBase32Id(businessType);
    }

    /**
     * 生成带前缀的编码 ID（兼容方法名，内部为 Base32 编码）
     *
     * @param prefix ID 前缀（如 "user_"），不可为空
     * @return 前缀 + Base32 编码字符串
     * @deprecated Base62 编码包含大小写字母，在大小写不敏感场景存在唯一性冲突风险，内部已切换为 Base32 编码，请使用 {@link #generateBase32IdWithPrefix(String)}
     */
    @Deprecated
    public String generateBase62IdWithPrefix(String prefix) {
        return generateBase32IdWithPrefix(prefix);
    }

    /**
     * 生成 Base32 编码 ID（不含前缀，压缩后）
     * 推荐使用，全小写 + 数字字符集，适用于大小写不敏感场景（如 MySQL CI collation、URL、Windows 文件名）
     *
     * @param businessType 业务类型（用于 Redis key 隔离，null/空 时使用 "default"）
     * @return Base32 编码字符串
     */
    public String generateBase32Id(String businessType) {
        return base32Encode(generateNumericId(businessType));
    }

    /**
     * 生成带前缀的 Base32 编码 ID（压缩后）
     * 推荐使用，全小写 + 数字字符集，适用于大小写不敏感场景（如 MySQL CI collation、URL、Windows 文件名）
     *
     * @param prefix ID 前缀（如 "user_"），不可为空
     * @return 前缀 + Base32 编码字符串
     */
    public String generateBase32IdWithPrefix(String prefix) {
        if (StringUtils.isBlank(prefix)) {
            throw SystemException.of("prefix 不能为空！");
        }
        return prefix + generateBase32Id(prefix);
    }

    /**
     * 生成 ID（Base32 编码，不含前缀）
     *
     * @param businessType 业务类型
     * @return 生成的ID
     * @deprecated 命名未体现返回 Base32 编码的特性，请使用 {@link #generateBase32Id(String)}
     */
    public String generateIdWithType(String businessType) {
        return generateBase32Id(businessType);
    }

    /**
     * 生成带前缀的 ID（Base32 编码）
     *
     * @param prefix 前缀
     * @return 前缀 + Base32 编码
     * @deprecated 命名未体现返回 Base32 编码的特性，请使用 {@link #generateBase32IdWithPrefix(String)}
     */
    public String generateIdWithPrefix(String prefix) {
        return generateBase32IdWithPrefix(prefix);
    }

    /**
     * 32进制编码（Crockford 变体）
     *
     * @param number 数字
     * @return 32进制字符串
     */
    private String base32Encode(long number) {
        if (number == 0) {
            return "0";
        }

        StringBuilder sb = new StringBuilder();
        while (number > 0) {
            sb.append(BASE32_CHARS[(int) (number % 32)]);
            number = number / 32;
        }

        // 反转字符串，因为我们是从低位开始构建的
        return sb.reverse().toString();
    }

    /**
     * 获取当前时间戳（用于测试）
     *
     * @return 当前时间戳
     */
    public long getCurrentTimestamp() {
        return System.currentTimeMillis();
    }

    /**
     * 获取基础时间（用于测试）
     *
     * @return 基础时间
     */
    public long getBaseTime() {
        return BASE_TIME;
    }

    /**
     * 获取当前时间与基础时间的差值（用于测试）
     *
     * @return 时间差值（毫秒）
     */
    public long getRelativeTimestamp() {
        return System.currentTimeMillis() - BASE_TIME;
    }
}
