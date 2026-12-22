package com.wkclz.web.rest;

import com.wkclz.core.base.R;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 全局异常处理测试：客户端断开连接场景
 */
class ErrorHandlerTest {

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
}
