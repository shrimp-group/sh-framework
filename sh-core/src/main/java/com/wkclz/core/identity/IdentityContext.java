package com.wkclz.core.identity;

import io.micrometer.context.ContextRegistry;
import org.apache.commons.lang3.StringUtils;

import java.util.Map;

/**
 * 身份上下文 — 请求级 ThreadLocal 实现。
 *
 * <p>全部 static 方法，线程隔离。使用方式：
 * <pre>{@code
 * // 设置当前请求的身份（通常在认证过滤器中调用）
 * IdentityContext.set(userIdentity, token);
 *
 * // 业务代码中获取用户信息
 * String username = IdentityContext.getUsername();
 *
 * // 请求结束后清理（在 Filter finally 块中调用）
 * IdentityContext.clear();
 * }</pre>
 *
 * <p>不负责自动清理（由上层 Filter/Interceptor 负责）。</p>
 *
 * <p>异步传递：已通过 Micrometer context-propagation 注册为 ThreadLocalAccessor（key：sh.identity），
 * 经 Spring 的 ContextPropagatingTaskDecorator 在 @Async/线程池任务提交时自动快照、执行前恢复、执行后清理；
 * 自建线程池需业务自行用 ContextSnapshot.wrap 包装任务。</p>
 */
public final class IdentityContext {

    private static final ThreadLocal<IdentityContext> HOLDER = new ThreadLocal<>();

    /** context-propagation 注册 key */
    private static final String PROPAGATION_KEY = "sh.identity";

    static {
        ContextRegistry.getInstance().registerThreadLocalAccessor(
            PROPAGATION_KEY,
            IdentityContext::captureSnapshot,
            IdentityContext::restoreSnapshot,
            IdentityContext::clear
        );
    }

    private UserIdentity identity;
    private String token;
    private String appCode;
    private String tenantCode;


    // ========== 写入 ==========

    /**
     * 设置当前线程的身份和 Token。
     *
     * @param identity 用户身份，不可为 null
     * @param token    认证 Token，可为 null
     */
    public static void set(UserIdentity identity, String token) {
        if (identity == null) {
            throw new IllegalArgumentException("identity must not be null");
        }
        IdentityContext ctx = currentOrCreate();
        ctx.identity = identity;
        ctx.token = token;
    }

    // ========== 读取 ==========

    /**
     * 获取当前线程的用户身份。
     */
    public static UserIdentity get() {
        return currentIdentity();
    }

    /**
     * 获取当前线程的认证 Token。
     */
    public static String getToken() {
        IdentityContext ctx = current();
        return ctx != null ? ctx.token : null;
    }

    /**
     * 获取当前线程的用户唯一编码。
     */
    public static String getUserCode() {
        UserIdentity id = currentIdentity();
        return id != null ? id.getUserCode() : null;
    }

    /**
     * 获取当前线程的用户名。
     */
    public static String getUsername() {
        UserIdentity id = currentIdentity();
        return id != null ? id.getUsername() : null;
    }

    /**
     * 获取当前线程的用户昵称。
     */
    public static String getNickname() {
        UserIdentity id = currentIdentity();
        return id != null ? id.getNickname() : null;
    }

    /**
     * 获取当前线程的用户头像地址。
     */
    public static String getAvatar() {
        UserIdentity id = currentIdentity();
        return id != null ? id.getAvatar() : null;
    }

    /**
     * 获取当前线程的身份扩展属性，按 attributeKey 从 UserIdentity.attributes 中取值（如 openid）。
     */
    public static String getAttribute(String attributeKey) {
        if (StringUtils.isBlank(attributeKey)) {
            return null;
        }
        UserIdentity id = currentIdentity();
        Map<String, Object> attributes = id != null ? id.getAttributes() : null;
        return attributes != null ? (String) attributes.get(attributeKey) : null;
    }


    // ========== 应用/租户上下文 ==========

    /**
     * 设置当前线程的应用编码。
     */
    public static void setAppCode(String appCode) {
        currentOrCreate().appCode = appCode;
    }

    /**
     * 获取当前线程的应用编码。
     */
    public static String getAppCode() {
        IdentityContext ctx = current();
        return ctx != null ? ctx.appCode : null;
    }

    /**
     * 设置当前线程的租户编码。
     */
    public static void setTenantCode(String tenantCode) {
        currentOrCreate().tenantCode = tenantCode;
    }

    /**
     * 获取当前线程的租户编码。
     */
    public static String getTenantCode() {
        IdentityContext ctx = current();
        String tenantCode = ctx != null ? ctx.tenantCode : null;
        return tenantCode == null ? "default" : tenantCode;
    }

    // ========== 清理 ==========

    /**
     * 清理当前线程的身份信息。调用后 get()/getToken() 等均返回 null。
     */
    public static void clear() {
        HOLDER.remove();
    }


    // ========== 异步传递 ==========

    private static Snapshot captureSnapshot() {
        IdentityContext ctx = current();
        return ctx == null ? null : new Snapshot(ctx.identity, ctx.token, ctx.appCode, ctx.tenantCode);
    }

    private static void restoreSnapshot(Snapshot snapshot) {
        if (snapshot == null) {
            clear();
            return;
        }
        // 新实例放入 HOLDER，避免池线程与主线程共享 holder 对象
        IdentityContext ctx = new IdentityContext();
        ctx.identity = snapshot.identity;
        ctx.token = snapshot.token;
        ctx.appCode = snapshot.appCode;
        ctx.tenantCode = snapshot.tenantCode;
        HOLDER.set(ctx);
    }

    private record Snapshot(UserIdentity identity, String token, String appCode, String tenantCode) {
    }


    // ========== 内部 ==========

    /** 当前线程上下文实例，未设置时返回 null */
    private static IdentityContext current() {
        return HOLDER.get();
    }

    /** 当前线程上下文实例，未设置时创建并绑定 */
    private static IdentityContext currentOrCreate() {
        IdentityContext ctx = HOLDER.get();
        if (ctx == null) {
            ctx = new IdentityContext();
            HOLDER.set(ctx);
        }
        return ctx;
    }

    /** 当前线程身份，未设置时返回 null */
    private static UserIdentity currentIdentity() {
        IdentityContext ctx = current();
        return ctx != null ? ctx.identity : null;
    }

}
