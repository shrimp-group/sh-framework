package com.wkclz.web.config;

import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * sh-web 模块配置类
 *
 * @author shrimp
 */
@Data
@Configuration
public class ShWebConfig {

    // 告警邮件抑制窗口时长（秒），窗口内同一指纹只发首封
    @Value("${alarm.email.suppress-window-seconds:600}")
    private long windowSeconds;

}
