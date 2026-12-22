package com.wkclz.web.filter;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 探测路径快速短路过滤器：拦截公网扫描器探测路径，直接返回 404，
 * 不进入认证过滤链与 DispatcherServlet，降低无效请求开销与日志噪音。
 * <p>拦截规则（按顺序）：
 * <pre>
 * 1. 根路径（仅由 / 组成，无任何内容）→ 404
 * 2. 命中 prefixes（前缀黑名单，如 /.git、/wp-admin）→ 404
 * 3. 路径含点（REST API 本不应有点，公网带点陌生路径基本为扫描）：
 *    a. 命中 allow-prefixes（前缀白名单）或 allow-suffixes（后缀白名单，静态资源）→ 放行
 *    b. block-dotted=true → 404
 * 4. 其余放行
 * </pre>
 * 清单可通过 sh.web.probe-filter.* 配置覆盖，开关为 sh.web.probe-filter.enabled
 *
 * @author shrimp
 */
@Slf4j
public class ProbePathFilter implements Filter {

    private final boolean blockRoot;
    private final boolean blockDotted;
    private final Set<String> prefixes;
    private final Set<String> allowSuffixes;
    private final Set<String> allowPrefixes;

    public ProbePathFilter(boolean blockRoot, boolean blockDotted, String prefixesConfig, String allowSuffixesConfig, String allowPrefixesConfig) {
        this.blockRoot = blockRoot;
        this.blockDotted = blockDotted;
        this.prefixes = toPrefixSet(prefixesConfig);
        this.allowSuffixes = toSuffixSet(allowSuffixesConfig);
        this.allowPrefixes = toPrefixSet(allowPrefixesConfig);
        log.info("probe path filter, blockRoot: {}, blockDotted: {}, prefixes: {}, allowSuffixes: {}, allowPrefixes: {}", blockRoot, blockDotted, this.prefixes, this.allowSuffixes, this.allowPrefixes);
    }

    @Override
    public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain chain)
            throws IOException, ServletException {
        if (!(servletRequest instanceof HttpServletRequest request)
                || !(servletResponse instanceof HttpServletResponse response)) {
            chain.doFilter(servletRequest, servletResponse);
            return;
        }

        String uri = request.getRequestURI().toLowerCase(Locale.ROOT);
        if (blocked(uri)) {
            log.debug("probe blocked: {}", uri);
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        chain.doFilter(servletRequest, servletResponse);
    }

    private boolean blocked(String uri) {
        // 根路径（仅由 / 组成，无任何内容）探测拦截
        if (blockRoot && uri.replaceAll("/", "").isEmpty()) {
            return true;
        }
        if (startsWithAny(uri, prefixes)) {
            return true;
        }
        if (!uri.contains(".")) {
            return false;
        }
        if (startsWithAny(uri, allowPrefixes) || endsWithAny(uri, allowSuffixes)) {
            return false;
        }
        return blockDotted;
    }

    private static boolean startsWithAny(String uri, Set<String> prefixes) {
        for (String prefix : prefixes) {
            if (uri.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean endsWithAny(String uri, Set<String> suffixes) {
        for (String suffix : suffixes) {
            if (uri.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> toSuffixSet(String config) {
        return Arrays.stream(config.split(","))
            .map(String::trim)
            .filter(suffix -> !suffix.isEmpty())
            .map(suffix -> suffix.startsWith(".") ? suffix : "." + suffix)
            .map(suffix -> suffix.toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());
    }

    private static Set<String> toPrefixSet(String config) {
        return Arrays.stream(config.split(","))
            .map(String::trim)
            .filter(prefix -> !prefix.isEmpty())
            .map(prefix -> prefix.startsWith("/") ? prefix : "/" + prefix)
            .map(prefix -> prefix.endsWith("/") ? prefix.substring(0, prefix.length() - 1) : prefix)
            .map(prefix -> prefix.toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());
    }
}
