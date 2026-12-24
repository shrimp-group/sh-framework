package com.wkclz.web.helper;

import com.wkclz.core.exception.SystemException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * ResponseHelper 文件下载测试（MockHttpServletResponse，不依赖真实容器）
 *
 * @author shrimp
 */
@DisplayName("ResponseHelper 文件下载测试")
class ResponseHelperTest {

    @TempDir
    Path tempDir;

    private File createFile(String name, byte[] content) throws IOException {
        File file = tempDir.resolve(name).toFile();
        Files.write(file.toPath(), content);
        return file;
    }

    @Test
    @DisplayName("xlsx 正常下载：标准 MIME + RFC5987 中文文件名 + 长度 + 内容一致")
    void downloadXlsxOk() throws IOException {
        byte[] content = "xlsx-body".getBytes(StandardCharsets.UTF_8);
        File file = createFile("季度报表.xlsx", content);

        MockHttpServletResponse response = new MockHttpServletResponse();
        ResponseHelper.responseExcel(response, file);

        // Mock 容器会将 characterEncoding 追加到 Content-Type，与真实容器一致
        assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet;charset=UTF-8",
            response.getContentType());
        assertEquals("attachment; filename*=UTF-8''%E5%AD%A3%E5%BA%A6%E6%8A%A5%E8%A1%A8.xlsx",
            response.getHeader("Content-Disposition"));
        assertEquals(String.valueOf(content.length), response.getHeader("Content-Length"));
        assertArrayEquals(content, response.getContentAsByteArray());
    }

    @Test
    @DisplayName("xls 扩展名映射 vnd.ms-excel，其他扩展名映射 octet-stream")
    void contentTypeByExtension() throws IOException {
        File xls = createFile("a.xls", "xls".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse xlsResponse = new MockHttpServletResponse();
        ResponseHelper.responseExcel(xlsResponse, xls);
        assertEquals("application/vnd.ms-excel;charset=UTF-8", xlsResponse.getContentType());

        File zip = createFile("b.zip", "zip".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse zipResponse = new MockHttpServletResponse();
        ResponseHelper.responseExcel(zipResponse, zip);
        assertEquals("application/octet-stream;charset=UTF-8", zipResponse.getContentType());
    }

    @Test
    @DisplayName("文件不存在：抛 SystemException 且响应未提交未写出任何内容")
    void fileNotExistThrowsBeforeCommit() {
        File file = tempDir.resolve("missing.xlsx").toFile();

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThrows(SystemException.class, () -> ResponseHelper.responseExcel(response, file));

        assertFalse(response.isCommitted());
        assertEquals(0, response.getContentAsByteArray().length);
    }

    @Test
    @DisplayName("流拷贝失败且响应未提交：抛 SystemException，半截内容不下发")
    void streamFailBeforeCommitThrows() throws IOException {
        File file = createFile("c.xlsx", "body".getBytes(StandardCharsets.UTF_8));

        // getOutputStream 抛 IOException 模拟磁盘/容器写失败
        MockHttpServletResponse response = new MockHttpServletResponse() {
            @Override
            public jakarta.servlet.ServletOutputStream getOutputStream() {
                throw new RuntimeException(new IOException("mock write failure"));
            }
        };

        assertThrows(SystemException.class, () -> ResponseHelper.responseExcel(response, file));
        assertFalse(response.isCommitted());
        assertEquals(0, response.getContentAsByteArray().length);
    }

    @Test
    @DisplayName("流拷贝失败但响应已提交：仅记录日志，不抛异常不二次写响应")
    void streamFailAfterCommitNotThrow() throws IOException {
        File file = createFile("d.xlsx", "body".getBytes(StandardCharsets.UTF_8));

        MockHttpServletResponse response = new MockHttpServletResponse() {
            @Override
            public boolean isCommitted() {
                return true;
            }

            @Override
            public jakarta.servlet.ServletOutputStream getOutputStream() {
                throw new RuntimeException(new IOException("mock client abort"));
            }
        };

        // 已提交场景不抛异常，正常返回
        ResponseHelper.responseExcel(response, file);
    }

}
