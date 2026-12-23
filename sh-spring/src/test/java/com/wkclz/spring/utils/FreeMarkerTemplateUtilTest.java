package com.wkclz.spring.utils;

import com.wkclz.core.exception.SystemException;
import freemarker.template.Template;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * FreeMarker 模板工具测试
 *
 * @author shrimp
 */
@DisplayName("FreeMarkerTemplateUtil 测试")
class FreeMarkerTemplateUtilTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("classpath 模板连续获取命中缓存且内容可渲染")
    void classpathTemplateUsable() throws Exception {
        Template first = FreeMarkerTemplateUtil.getTemplate("test.ftl");
        Template second = FreeMarkerTemplateUtil.getTemplate("test.ftl");
        assertNotNull(first);
        // 同一模板二次获取命中 FreeMarker 缓存，为同一实例
        assertEquals(first, second);

        String result = FreeMarkerTemplateUtil.parseString("hello ${name}", Map.of("name", "sh-framework"));
        assertEquals("hello sh-framework", result);
    }

    @Test
    @DisplayName("classpath 模板不存在抛 SystemException")
    void classpathTemplateMissingThrows() {
        assertThrows(SystemException.class, () -> FreeMarkerTemplateUtil.getTemplate("not-exist.ftl"));
    }

    @Test
    @DisplayName("目录模板独立 Configuration，调用后不劫持 classpath 加载")
    void dirTemplateDoesNotHijackClasspath() throws Exception {
        Path dir = tempDir.resolve("tpl");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("dir.ftl"), "dir: ${value}");

        Template dirTpl = FreeMarkerTemplateUtil.getTemplate("dir.ftl", dir.toString());
        assertNotNull(dirTpl);

        // 目录模板调用后，classpath 加载不被劫持
        Template classpathTpl = FreeMarkerTemplateUtil.getTemplate("test.ftl");
        assertNotNull(classpathTpl);
    }

    @Test
    @DisplayName("目录模板不存在抛 SystemException")
    void dirTemplateMissingThrows() {
        Path dir = tempDir.resolve("empty");
        assertThrows(SystemException.class, () -> FreeMarkerTemplateUtil.getTemplate("not-exist.ftl", dir.toString()));
    }

}
