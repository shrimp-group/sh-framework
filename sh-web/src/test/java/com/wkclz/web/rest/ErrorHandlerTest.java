package com.wkclz.web.rest;

import com.wkclz.core.base.R;
import com.wkclz.core.exception.ValidationException;
import com.wkclz.spring.config.SpringContextHolder;
import com.wkclz.spring.config.SystemConfig;
import com.wkclz.web.helper.LocalThreadHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.ApplicationContext;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

import java.io.IOException;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 全局异常处理测试：客户端断开连接场景、数据库异常类名匹配、cause 链全链探查
 */
class ErrorHandlerTest {

    private final SpringContextHolder contextHolder = new SpringContextHolder();

    @AfterEach
    void tearDown() {
        contextHolder.destroy();
        LocalThreadHelper.clear();
    }

    /**
     * 注入 mock Spring 上下文（告警邮件关闭，避免测试触发邮件链路）
     */
    private void installContext() {
        SystemConfig config = new SystemConfig();
        config.setAlarmEmailEnabled(false);
        ApplicationContext context = Mockito.mock(ApplicationContext.class);
        Mockito.when(context.getBean(SystemConfig.class)).thenReturn(config);
        contextHolder.setApplicationContext(context);
    }

    /**
     * 客户端断开后 JSON 写出失败（HttpMessageNotWritableException 包装 AsyncRequestNotUsableException），
     * 应沿 cause 链识别为客户端断开：不按系统错误处理、不触发告警，且不再向已关闭的响应写响应体
     */
    @Test
    void errorHandlerShouldRecognizeClientDisconnectWrappedInJsonWriteFailure() {
        ErrorHandler handler = new ErrorHandler();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/demo");
        MockHttpServletResponse response = new MockHttpServletResponse();

        HttpMessageNotWritableException e = new HttpMessageNotWritableException(
            "Could not write JSON: ServletOutputStream failed to write",
            new AsyncRequestNotUsableException("The response may not be written to once it has been closed",
                new IOException("The response may not be written to once it has been closed")));

        R result = handler.errorHandler(e, request, response);

        assertNull(result);
        assertEquals(200, response.getStatus());
    }

    /**
     * 数据库类异常（java.sql.SQLException）经 catch-all 类名匹配识别：
     * 返回 500 + 通用消息，不向客户端泄露 SQL 细节，日志与告警行为保持
     */
    @Test
    void databaseExceptionShouldReturnGenericMessageWithoutSqlLeak() {
        installContext();
        ErrorHandler handler = new ErrorHandler();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/demo");
        MockHttpServletResponse response = new MockHttpServletResponse();

        SQLException e = new SQLException("select * from secret_table failed");

        R result = handler.errorHandler(e, request, response);

        assertEquals(500, response.getStatus());
        assertEquals(500, result.getCode());
        assertEquals("Internal Server Error", result.getMsg());
    }

    /**
     * 深层包装（第 5 层 cause）的 CommonException 应沿全链找到并按其语义响应
     */
    @Test
    void deeplyWrappedCommonExceptionShouldBeRecognized() {
        installContext();
        ErrorHandler handler = new ErrorHandler();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/demo");
        MockHttpServletResponse response = new MockHttpServletResponse();

        // 深度：e -> l4 -> l3 -> l2 -> ValidationException（第 5 层）
        RuntimeException e = new RuntimeException("l4",
            new RuntimeException("l3",
                new RuntimeException("l2",
                    new ValidationException("数据不存在"))));

        R result = handler.errorHandler(e, request, response);

        // 单参构造 ValidationException 默认码为 ResultCode.ERROR(500)；消息命中即证明全链查找生效
        assertEquals(500, result.getCode());
        assertEquals("数据不存在", result.getMsg());
    }

}
