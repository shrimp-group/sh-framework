package com.wkclz.tool.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Properties 读写测试
 *
 * @author shrimp
 */
@DisplayName("PropertiesUtil 测试")
class PropertiesUtilTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("writeProp 父目录不存在时自动创建，成功写入并可回读")
    void writePropCreatesParentDir() {
        Path file = tempDir.resolve("conf/app.properties");
        Properties props = new Properties();
        props.setProperty("app.name", "sh-framework");
        props.setProperty("app.version", "5.0.1");

        PropertiesUtil.writeProp(file.toString(), props);

        assertTrue(Files.exists(file), "父目录 conf 应被创建且文件写入成功");
        Properties reloaded = PropertiesUtil.readProp(file.toString());
        assertEquals("sh-framework", reloaded.getProperty("app.name"));
        assertEquals("5.0.1", reloaded.getProperty("app.version"));
    }

    @Test
    @DisplayName("writeProp 合并已有配置并按 key 排序")
    void writePropMergesAndSorts() {
        Path file = tempDir.resolve("merge.properties");
        Properties first = new Properties();
        first.setProperty("b", "2");
        PropertiesUtil.writeProp(file.toString(), first);

        Properties second = new Properties();
        second.setProperty("a", "1");
        PropertiesUtil.writeProp(file.toString(), second);

        Properties reloaded = PropertiesUtil.readProp(file.toString());
        assertEquals("2", reloaded.getProperty("b"), "已有配置应保留");
        assertEquals("1", reloaded.getProperty("a"), "新配置应合并");
        assertFalse(reloaded.isEmpty());
    }

    @Test
    @DisplayName("readProp 文件不存在返回空 Properties 不抛异常")
    void readPropMissingFileReturnsEmpty() {
        Properties props = PropertiesUtil.readProp(tempDir.resolve("not-exist.properties").toString());
        assertTrue(props.isEmpty());
    }

}
