package com.wkclz.web.interceptor;

import com.wkclz.web.helper.LocalThreadHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ThreadLocalCleanupInterceptor 单元测试
 *
 * @author shrimp
 */
@DisplayName("ThreadLocalCleanupInterceptor 请求完成清理测试")
class ThreadLocalCleanupInterceptorTest {

    private final ThreadLocalCleanupInterceptor interceptor = new ThreadLocalCleanupInterceptor();

    @AfterEach
    void tearDown() {
        LocalThreadHelper.clear();
    }

    @Test
    @DisplayName("afterCompletion 清理全部请求级线程上下文")
    void testAfterCompletionClearsAllKeys() {
        LocalThreadHelper.set("k", "v");
        LocalThreadHelper.set("k2", "v2");
        assertTrue(LocalThreadHelper.contains("k"), "前置条件：k 应存在");
        assertTrue(LocalThreadHelper.contains("k2"), "前置条件：k2 应存在");

        interceptor.afterCompletion(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object(), null);

        assertFalse(LocalThreadHelper.contains("k"), "k 应被清理");
        assertFalse(LocalThreadHelper.contains("k2"), "k2 应被清理");
        assertNull(LocalThreadHelper.get("k"), "get(k) 应为 null");
        assertNull(LocalThreadHelper.get("k2"), "get(k2) 应为 null");
    }

    @Test
    @DisplayName("重复调用 afterCompletion 幂等，无异常")
    void testAfterCompletionIdempotent() {
        LocalThreadHelper.set("k", "v");

        interceptor.afterCompletion(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object(), null);
        interceptor.afterCompletion(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object(), null);

        assertNull(LocalThreadHelper.get("k"), "重复清理后仍应无残留");
        assertFalse(LocalThreadHelper.contains("k"), "k 不应残留");
    }
}
