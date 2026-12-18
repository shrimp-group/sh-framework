package com.wkclz.web.interceptor;

import com.wkclz.web.helper.LocalThreadHelper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 请求完成后定点清理 LocalThreadHelper
 * 防止 ERROR/REQUEST_LOG 等键在池化线程残留；IdentityContext 由认证过滤器负责清理，此处不处理
 *
 * @author shrimp
 */
public class ThreadLocalCleanupInterceptor implements HandlerInterceptor {

    /**
     * 请求完成后清理线程上下文（afterCompletion 对正常与异常路径均保证调用）
     */
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        LocalThreadHelper.clear();
    }
}
