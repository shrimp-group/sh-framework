package com.wkclz.spring.config;

import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * 系统配置类，承载通用配置与告警邮件配置。
 *
 * <h3>敏感配置透明解密</h3>
 * application.yml 中敏感值写 ENC(...) 格式，解密口令经环境变量 SH_CONFIG_DECRYPT_PASSWORD
 * 注入（无配置文件口令入口），由 SensitiveConfigEnvironmentPostProcessor 在 Environment
 * 层对全部属性透明解密；明文值不受影响；未配置口令时解析 ENC() 值将 fail-fast。
 *
 * @author shrimp @ 2019-07-21 23:46:08
 */
@Data
@Configuration
public class SystemConfig {

    @Value("${spring.application.name:APP}")
    private String applicationName;
    @Value("${spring.profiles.active:dev}")
    private String profiles;

    // ==================== 告警邮件配置 ====================

    @Value("${alarm.email.enabled:false}")
    private boolean alarmEmailEnabled;
    @Value("${alarm.email.host:smtp.exmail.qq.com}")
    private String alarmEmailHost;
    @Value("${alarm.email.from:alarm@wkclz.com}")
    private String alarmEmailFrom;
    // 请勿在此处硬编码密码，务必使用 ENC(...) 格式加密存储
    @Value("${alarm.email.password:}")
    private String alarmEmailPassword;
    @Value("${alarm.email.to:admin@wkclz.com}")
    private String alarmEmailTo;
    // 相同指纹（应用名+异常类名）的告警邮件抑制窗口时长（秒），窗口内只发首封
    @Value("${alarm.email.suppress-window-seconds:600}")
    private long alarmEmailSuppressWindowSeconds;

}
