package com.wkclz.web.helper;

import com.alibaba.fastjson2.JSON;
import com.wkclz.core.base.R;
import com.wkclz.core.exception.SystemException;
import com.wkclz.tool.utils.StringFormat;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

public class ResponseHelper {

    private static final Logger logger = LoggerFactory.getLogger(ResponseHelper.class);

    public static boolean responseError(HttpServletResponse rep, R r) {
        try (PrintWriter writer = rep.getWriter()) {
            r.setRequestTime(null);
            r.setResponseTime(null);
            r.setCostTime(null);
            String string = JSON.toJSONString(r);
            rep.setHeader("Content-Type", "application/json;charset=UTF-8");
            writer.print(string);
            return true;
        } catch (IOException e) {
            logger.error(e.getMessage(), e);
            return false;
        }
    }


    public static void responseExcel(HttpServletResponse response, String file) {
        responseExcel(response, new File(file));
    }
    public static void responseExcel(HttpServletResponse response, File file) {
        if (response == null || file == null) {
            throw SystemException.of("response and file can not be null!");
        }
        if (!file.exists() || !file.isFile()) {
            // 响应尚未提交，可安全交由 ErrorHandler 统一返回 500
            throw SystemException.of("file not exist: {}", file.getPath());
        }

        String fileName = file.getName();

        // 使用 RFC 5987 编码文件名，支持中文
        String encodedFileName = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");

        // 高频操作，仅 debug 记录路径
        logger.debug("the excel file is in {}", file.getPath());

        response.setContentType(resolveContentType(fileName));
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encodedFileName);
        response.setHeader("Content-Length", String.valueOf(file.length()));

        try (
            InputStream in = Files.newInputStream(file.toPath());
            OutputStream fops = response.getOutputStream();
        ) {
            byte[] bytes = new byte[8192];
            int len;
            while ((len = in.read(bytes)) != -1) {
                fops.write(bytes, 0, len);
            }
            fops.flush();
        } catch (Exception e) {
            // 已提交（客户端中途断开等）HTTP 无法回滚，仅记录；未提交则 reset 后上抛，半截内容不下发
            if (response.isCommitted()) {
                logger.error("excel download failed after commit: {}", fileName, e);
                return;
            }
            response.reset();
            throw new SystemException(StringFormat.of("excel download failed: {}", fileName), e);
        }
    }

    /**
     * 按扩展名映射标准 MIME：.xls / .xlsx / 其他通用二进制
     */
    private static String resolveContentType(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".xls")) {
            return "application/vnd.ms-excel";
        }
        if (lower.endsWith(".xlsx")) {
            return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        }
        return "application/octet-stream";
    }

}
