package com.wkclz.web.rest;

import cn.hutool.core.date.DateUtil;
import cn.hutool.json.JSONUtil;
import com.wkclz.core.base.R;
import com.wkclz.core.exception.CommonException;
import com.wkclz.core.exception.NotFoundException;
import com.wkclz.core.exception.UnauthorizedException;
import com.wkclz.core.exception.UserException;
import com.wkclz.core.exception.ValidationException;
import com.wkclz.spring.config.SpringContextHolder;
import com.wkclz.spring.config.SystemConfig;
import com.wkclz.spring.utils.MailUtil;
import com.wkclz.web.helper.AlarmEmailSuppressor;
import com.wkclz.web.helper.LocalThreadHelper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.sql.SQLSyntaxErrorException;
import java.util.Date;
import java.util.stream.Collectors;

/**
 * 全局异常捕捉处理
 * @author shrimp
 */
@RestControllerAdvice
public class ErrorHandler {

    private static final Logger logger = LoggerFactory.getLogger(ErrorHandler.class);

    // 记录请求信息，方便在异常时获取并提示
    public static final String REQUEST_LOG = "HTTP:REQUEST_LOG";
    public static final String REQUEST_ERROR = "HTTP:REQUEST_ERROR";

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public R httpHttpMediaTypeNotSupportedException(HttpMediaTypeNotSupportedException e, HttpServletRequest request, HttpServletResponse response) {
        HttpStatus status = HttpStatus.UNSUPPORTED_MEDIA_TYPE;
        printErrorLog(request, response, status, e);
        return R.error(status.value(), status.getReasonPhrase());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public R httpRequestMethodHandler(HttpRequestMethodNotSupportedException e, HttpServletRequest request, HttpServletResponse response) {
        HttpStatus status = HttpStatus.METHOD_NOT_ALLOWED;
        printErrorLog(request, response, status, e);
        return R.error(status.value(), status.getReasonPhrase());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public R httpNoResourceFoundException(NoResourceFoundException e, HttpServletRequest request, HttpServletResponse response) {
        HttpStatus status = HttpStatus.NOT_FOUND;
        printErrorLog(request, response, status, e);
        return R.error(status.value(), status.getReasonPhrase());
    }

    @ExceptionHandler(SQLSyntaxErrorException.class)
    public R httpSQLSyntaxErrorException(SQLSyntaxErrorException e, HttpServletRequest request, HttpServletResponse response) {
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        printErrorLog(request, response, status, e);
        return R.error(status.value(), status.getReasonPhrase());
    }

    @ExceptionHandler(ValidationException.class)
    public R validationExceptionHandler(ValidationException e, HttpServletRequest request, HttpServletResponse response) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        printErrorLog(request, response, status, e);
        return R.error(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public R<Void> handleConstraintViolationException(ConstraintViolationException e, HttpServletRequest request, HttpServletResponse response) {
        String message = e.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .collect(Collectors.joining("; "));
        HttpStatus status = HttpStatus.BAD_REQUEST;
        printErrorLog(request, response, status, e);
        return R.error(status.value(), message);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public R methodArgumentNotValidExceptionHandler(MethodArgumentNotValidException e, HttpServletRequest request, HttpServletResponse response) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message = fieldError != null ? fieldError.getDefaultMessage() : "参数校验失败";
        printErrorLog(request, response, status, e);
        return R.error(status.value(), message);
    }

    @ExceptionHandler(BindException.class)
    public R bindExceptionHandler(BindException e, HttpServletRequest request, HttpServletResponse response) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message = fieldError != null ? fieldError.getDefaultMessage() : "参数绑定失败";
        printErrorLog(request, response, status, e);
        return R.error(status.value(), message);
    }

    @ExceptionHandler(UserException.class)
    public R userExceptionHandler(UserException e, HttpServletRequest request, HttpServletResponse response) {
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        printErrorLog(request, response, status, e);
        return R.error(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(UnauthorizedException.class)
    public R unauthorizedExceptionHandler(UnauthorizedException e, HttpServletRequest request, HttpServletResponse response) {
        HttpStatus status = HttpStatus.UNAUTHORIZED;
        printErrorLog(request, response, status, e);
        return R.error(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(NotFoundException.class)
    public R notFoundExceptionHandler(NotFoundException e, HttpServletRequest request, HttpServletResponse response) {
        HttpStatus status = HttpStatus.NOT_FOUND;
        printErrorLog(request, response, status, e);
        return R.error(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(CommonException.class)
    public R sysExceptionHandler(CommonException e, HttpServletRequest request, HttpServletResponse response) {
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        printErrorLog(request, response, status, e);
        return R.error(-1, e.getMessage());
    }

    @ExceptionHandler(value = Exception.class)
    public R errorHandler(Exception e, HttpServletRequest request, HttpServletResponse response) {
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;

        // 客户端断开连接导致响应已关闭（含 JSON 写出失败被包装的场景），
        // 不按系统错误处理、不触发告警，并返回 null 避免再次向已关闭的响应写响应体
        if (isClientDisconnectException(e)) {
            logger.warn("client disconnect: {} {}, {}", request.getMethod(), request.getRequestURI(), e.getMessage());
            return null;
        }

        CommonException commonException = getCommonException(e);
        if (commonException != null) {
            printErrorLog(request, response, status, e);
            return R.error(commonException);
        }

        String message = e.getMessage();
        // 安全考虑：不向客户端暴露完整堆栈信息，仅在日志中记录；数据库类异常统一返回通用消息防 SQL 细节泄露
        if (isDatabaseException(e) || message == null || message.trim().isEmpty() || "null".equals(message)) {
            message = "Internal Server Error";
        }
        printErrorLog(request, response, status, e);
        return R.error(message);
    }

    /**
     * 客户端断开连接（关闭页面/停止 SSE 流式输出等）时 Servlet 容器通知 Spring 异步请求不可用，
     * 属预期行为，不按系统错误记录，避免日志告警噪音。
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public R asyncRequestNotUsableExceptionHandler(AsyncRequestNotUsableException e, HttpServletRequest request) {
        logger.info("客户端连接已断开（异步请求不可用）, request: {} {}, msg: {}",
            request.getMethod(), request.getRequestURI(), e.getMessage());
        return null;
    }


    /**
     * Throwable 找 CommonException，沿完整 cause 链逐层查找
     */
    private static CommonException getCommonException(Throwable throwable) {
        for (Throwable t : ExceptionUtils.getThrowableList(throwable)) {
            if (t instanceof CommonException commonException) {
                return commonException;
            }
        }
        return null;
    }

    /**
     * 是否数据库类异常（沿完整 cause 链逐层判断）。
     * 用类名匹配而非 class 引用，避免对 MySQL 驱动、optional 的 spring-jdbc 硬依赖（换库时 NoClassDefFoundError）。
     */
    private static boolean isDatabaseException(Throwable e) {
        if (e == null) {
            return false;
        }
        for (Throwable t : ExceptionUtils.getThrowableList(e)) {
            String className = t.getClass().getName();
            if (className.startsWith("com.mysql.cj.")
                || className.startsWith("java.sql.")
                || className.startsWith("org.springframework.jdbc.")
                || className.startsWith("org.springframework.dao.")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 是否客户端断开连接导致的预期异常（SSE 流中断、文件下载中断等）。
     * 沿 cause 链逐层判断，覆盖 JSON 写出失败等被包装的场景（如 HttpMessageNotWritableException）。
     * 用类名/消息判断，避免硬依赖具体 Servlet 容器类（如 Tomcat 的 ClientAbortException）。
     */
    private static boolean isClientDisconnectException(Throwable e) {
        if (e == null) {
            return false;
        }
        for (Throwable t : ExceptionUtils.getThrowableList(e)) {
            if (t instanceof AsyncRequestNotUsableException) {
                return true;
            }
            String className = t.getClass().getName();
            if (className.contains("ClientAbortException")) {
                return true;
            }
            String message = String.valueOf(t.getMessage());
            if (message.contains("Broken pipe") || message.contains("Connection reset by peer")) {
                return true;
            }
        }
        return false;
    }

    private static void printErrorLog(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpStatus status,
            Exception e) {

        response.setStatus(status.value());
        String method = request.getMethod();
        String uri = request.getRequestURI();
        String errorMsg = e.getMessage();
        if (errorMsg == null) {
            errorMsg = e.toString();
        }

        // 异常信息通过 MDC (ThreadLocal 返回给 Filter 使用)
        LocalThreadHelper.set(REQUEST_ERROR, errorMsg);

        if (e instanceof UserException) {
            logger.error("biz error: {} {}, {}", method, uri, errorMsg);
            return;
        }

        // 客户端断开连接（SSE 流中断、文件下载中断等）导致的预期异常，不按系统错误记录，也不触发告警邮件
        if (isClientDisconnectException(e)) {
            logger.warn("client disconnect: {} {}, {}", method, uri, errorMsg);
            return;
        }

        logger.error("sys request: {} {}, {}", method, uri, errorMsg, e);

        // 发送邮件告警（风暴抑制：指纹窗口内只发首封；异步发送：虚拟线程 fire-and-forget，不阻塞请求线程）
        SystemConfig bean = SpringContextHolder.getBean(SystemConfig.class);

        if (!bean.isAlarmEmailEnabled()) {
            return;
        }

        AlarmEmailSuppressor suppressor = SpringContextHolder.getBean(AlarmEmailSuppressor.class);
        String fingerprint = bean.getApplicationName() + ":" + e.getClass().getName();
        AlarmEmailSuppressor.Decision decision = suppressor.tryAcquire(fingerprint);
        if (!decision.send()) {
            return;
        }

        String applicationName = bean.getApplicationName();
        String now = DateUtil.format(new Date(), "yyyy-MM-dd HH:mm:ss");
        String subject = String.format("【%s】日志异常警告@%s: %s", applicationName, now, errorMsg);
        String html = buildHtml(errorMsg, now, e, request, bean, decision.prevWindowTotal());

        Thread.startVirtualThread(() -> {
            try {
                MailUtil mu = new MailUtil();
                mu.setEmailHost(bean.getAlarmEmailHost());
                mu.setEmailFrom(bean.getAlarmEmailFrom());
                mu.setEmailPassword(bean.getAlarmEmailPassword());
                mu.setToEmails(bean.getAlarmEmailTo());

                mu.setSubject(subject);
                mu.setContent(html);
                mu.sendEmail();
            } catch (Exception exception) {
                logger.error("发送邮件异常: {}", exception.getMessage(), exception);
            }
        });

    }



    private static String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;")
                   .replace("<", "&lt;")
                   .replace(">", "&gt;")
                   .replace("\"", "&quot;")
                   .replace("'", "&#39;");
    }

    private static String buildHtml(String errorMsg, String now, Exception e, HttpServletRequest request, SystemConfig bean, long prevWindowTotal) {
        String method = request.getMethod();
        String uri = request.getRequestURI();
        String applicationName = bean.getApplicationName();

        // 请求 Filter 拦截器可能记录了请求信息，若存在，则打印出来
        Object requestLog = LocalThreadHelper.get(REQUEST_LOG);

        // 上一窗口聚合次数（<=1 无抑制意义，省略）
        String alarmSummary = prevWindowTotal > 1 ? "<div>窗口期内共 " + prevWindowTotal + " 次</div>" : "";

        String html = """
            <html>
                <body>
                    <div>系统: ${applicationName}</div>
                    <div>时间: ${now}</div>
                    <div>URL: ${url}</div>
                    <div>请求详情: </div>
                    <pre>${requestLog}</pre>
                    <pre>异常摘要: ${errorMsg}</pre>
                    ${alarmSummary}
                    <div>异常内容: </div>
                    <pre>${stackTrace}</pre>
                </body>
            </html>
            """;
        html = html.replace("${applicationName}", escapeHtml(applicationName));
        html = html.replace("${now}", now);
        html = html.replace("${url}", escapeHtml(method + ":" + uri));
        html = html.replace("${requestLog}", requestLog == null ? "无请求详情" : escapeHtml(JSONUtil.toJsonPrettyStr(requestLog)));
        html = html.replace("${errorMsg}", escapeHtml(errorMsg));
        html = html.replace("${alarmSummary}", alarmSummary);
        html = html.replace("${stackTrace}", escapeHtml(e.getMessage()) + "<br />" + escapeHtml(ExceptionUtils.getStackTrace(e)));
        return html;
    }

}



