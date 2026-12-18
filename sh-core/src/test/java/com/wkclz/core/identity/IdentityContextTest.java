package com.wkclz.core.identity;

import io.micrometer.context.ContextSnapshot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * IdentityContext 单元测试
 * 测试 set 校验放宽、读取空安全、扩展属性取值、快照-恢复-重置语义与跨线程传递
 *
 * @author shrimp
 */
@DisplayName("IdentityContext 身份上下文测试")
class IdentityContextTest {

    @AfterEach
    void tearDown() {
        IdentityContext.clear();
    }

    @Test
    @DisplayName("set 允许 token 为 null，identity 为 null 抛异常")
    void testSetValidation() {
        UserIdentity id = new UserIdentity();
        id.setUserCode("u1");

        assertDoesNotThrow(() -> IdentityContext.set(id, null), "token 为 null 不应抛异常");
        assertNull(IdentityContext.getToken(), "token 应为 null");
        assertEquals("u1", IdentityContext.getUserCode(), "userCode 应正常设置");

        assertThrows(IllegalArgumentException.class, () -> IdentityContext.set(null, "t"), "identity 为 null 应抛 IllegalArgumentException");
    }

    @Test
    @DisplayName("getAttribute 按 key 取扩展属性")
    void testGetAttribute() {
        UserIdentity id = new UserIdentity();
        id.addAttribute("openid", "v1");
        IdentityContext.set(id, "tok");

        assertEquals("v1", IdentityContext.getAttribute("openid"), "应按 key 取到扩展属性");
        assertNull(IdentityContext.getAttribute("missing"), "不存在的 key 应返回 null");
        assertNull(IdentityContext.getAttribute(" "), "空白 key 应返回 null");
    }

    @Test
    @DisplayName("未设置身份时读取安全")
    void testReadWhenUnset() {
        assertNull(IdentityContext.get(), "未设置时 get 应返回 null");
        assertNull(IdentityContext.getUserCode(), "未设置时 userCode 应为 null");
        assertNull(IdentityContext.getToken(), "未设置时 token 应为 null");
        assertNull(IdentityContext.getAppCode(), "未设置时 appCode 应为 null");
        assertEquals("default", IdentityContext.getTenantCode(), "未设置时租户编码应为 default");

        IdentityContext.setAppCode("app0");
        assertEquals("app0", IdentityContext.getAppCode(), "未 set 身份时 setAppCode 不应抛异常");
    }

    @Test
    @DisplayName("快照-恢复-重置语义：Scope 关闭清理且快照不可变")
    void testSnapshotRestoreAndReset() throws Exception {
        UserIdentity id = new UserIdentity();
        id.setUserCode("u4");
        id.setUsername("alice");
        IdentityContext.set(id, "tok4");
        IdentityContext.setAppCode("app1");

        ContextSnapshot snapshot = ContextSnapshot.captureAll();
        IdentityContext.clear();
        assertNull(IdentityContext.getUserCode(), "clear 后 userCode 应为 null");
        assertEquals("default", IdentityContext.getTenantCode(), "clear 后租户编码应为 default");

        try (ContextSnapshot.Scope ignored = snapshot.setThreadLocals()) {
            assertEquals("u4", IdentityContext.getUserCode(), "Scope 内应恢复 userCode");
            assertEquals("tok4", IdentityContext.getToken(), "Scope 内应恢复 token");
            assertEquals("app1", IdentityContext.getAppCode(), "Scope 内应恢复 appCode");
            assertEquals("default", IdentityContext.getTenantCode(), "Scope 内租户编码应为 default");
            IdentityContext.setAppCode("app2");
            assertEquals("app2", IdentityContext.getAppCode(), "Scope 内修改应生效");
        }
        assertNull(IdentityContext.getUserCode(), "Scope 关闭后 userCode 应清理");
        assertEquals("default", IdentityContext.getTenantCode(), "Scope 关闭后租户编码应为 default");

        try (ContextSnapshot.Scope ignored = snapshot.setThreadLocals()) {
            assertEquals("app1", IdentityContext.getAppCode(), "快照不可变，二次恢复 appCode 应仍为 app1");
        }
    }

    @Test
    @DisplayName("跨线程传递：snapshot.wrap 在子线程恢复上下文")
    void testCrossThreadPropagation() throws Exception {
        UserIdentity id = new UserIdentity();
        id.setUserCode("u5");
        id.setUsername("bob");
        IdentityContext.set(id, "tok5");
        IdentityContext.setAppCode("app5");

        ContextSnapshot snapshot = ContextSnapshot.captureAll();
        IdentityContext.clear();
        assertNull(IdentityContext.getUserCode(), "主线程 clear 后 userCode 应为 null");

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<?> future = pool.submit(snapshot.wrap(() -> {
                assertEquals("u5", IdentityContext.getUserCode(), "子线程应恢复 userCode");
                assertEquals("tok5", IdentityContext.getToken(), "子线程应恢复 token");
                assertEquals("app5", IdentityContext.getAppCode(), "子线程应恢复 appCode");
                assertEquals("default", IdentityContext.getTenantCode(), "子线程未设置租户编码应为 default");
            }));
            future.get(5, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
            IdentityContext.clear();
        }
    }
}
