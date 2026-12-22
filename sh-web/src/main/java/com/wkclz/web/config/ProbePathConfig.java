package com.wkclz.web.config;

import com.wkclz.web.filter.ProbePathFilter;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 探测路径快速短路过滤器配置类
 *
 * @author shrimp
 */
@Data
@Slf4j
@Configuration
public class ProbePathConfig {

    @Value("${sh.web.probe-filter.enabled:true}")
    private boolean enabled;

    // 根路径拦截：仅由 / 组成、无任何内容的请求（如健康探测、扫描器空请求）
    @Value("${sh.web.probe-filter.block-root:true}")
    private boolean blockRoot;

    // 带点路径默认全拦（REST API 本不应有点，公网带点陌生路径基本为扫描）
    @Value("${sh.web.probe-filter.block-dotted:true}")
    private boolean blockDotted;

    // 前缀黑名单：版本控制/IDE 泄露、管理后台/中间件探测路径，前缀取精确值降低误伤
    @Value("${sh.web.probe-filter.prefixes:/.git,/.svn,/.hg,/.ds_store,/.idea,/.vscode,/.env,"
        + "/wp-admin,/wp-login,/wordpress,/phpmyadmin,/pma,/cgi-bin,/manager/html,"
        + "/owa,/autodiscover,/vendor/phpunit,/solr,/jenkins,/kibana,/console}")
    private String prefixes;

    // 后缀白名单：合法静态资源，带点路径命中即放行
    @Value("${sh.web.probe-filter.allow-suffixes:ico,png,jpg,jpeg,gif,svg,webp,js,mjs,css,woff,woff2,"
        + "ttf,eot,otf,map,txt,xml,json,yml,yaml,html,htm}")
    private String allowSuffixes;

    // 前缀白名单：业务带点路径豁免（如 /api/v1.0）
    @Value("${sh.web.probe-filter.allow-prefixes:}")
    private String allowPrefixes;


    @Bean
    public FilterRegistrationBean<ProbePathFilter> probePathFilter(ProbePathConfig config) {
        log.info("register ProbePathFilter, enabled: {}, blockRoot: {}, blockDotted: {}", config.isEnabled(), config.isBlockRoot(), config.isBlockDotted());
        ProbePathFilter filter = new ProbePathFilter(config.isBlockRoot(), blockDotted, prefixes, allowSuffixes, allowPrefixes);
        FilterRegistrationBean<ProbePathFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setName("probePathFilter");
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.setEnabled(config.isEnabled());
        return registration;
    }
}
