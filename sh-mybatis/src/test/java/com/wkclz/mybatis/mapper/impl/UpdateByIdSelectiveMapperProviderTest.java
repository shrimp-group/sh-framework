package com.wkclz.mybatis.mapper.impl;

import com.wkclz.core.exception.ValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * UpdateByIdSelectiveMapperProvider 单元测试
 *
 * @author shrimp
 */
@DisplayName("UpdateByIdSelectiveMapperProvider 更新 SQL 生成测试")
class UpdateByIdSelectiveMapperProviderTest {

    @Test
    @DisplayName("entity 为 null 时抛出 ValidationException")
    void testEntityNull() {
        ValidationException exception = assertThrows(ValidationException.class,
            () -> new UpdateByIdSelectiveMapperProvider().updateByIdSelective(null),
            "entity 为 null 时应抛出 ValidationException");
        assertEquals("实体对象不能为空", exception.getMessage(), "异常消息应为 '实体对象不能为空'");
    }

    @Test
    @DisplayName("id 为 null 时抛出 ValidationException")
    void testIdNull() {
        TestEntity entity = new TestEntity();
        entity.setVersion(1);

        ValidationException exception = assertThrows(ValidationException.class,
            () -> new UpdateByIdSelectiveMapperProvider().updateByIdSelective(entity),
            "id 为 null 时应抛出 ValidationException");
        assertEquals("ID不能为空", exception.getMessage(), "异常消息应为 'ID不能为空'");
    }

    @Test
    @DisplayName("version 为 null 时抛出 ValidationException")
    void testVersionNull() {
        TestEntity entity = new TestEntity();
        entity.setId(1L);

        ValidationException exception = assertThrows(ValidationException.class,
            () -> new UpdateByIdSelectiveMapperProvider().updateByIdSelective(entity),
            "version 为 null 时应抛出 ValidationException");
        assertEquals("version不能为空", exception.getMessage(), "异常消息应为 'version不能为空'");
    }

    @Test
    @DisplayName("id 与 version 均非空时生成带乐观锁条件的 SQL，包含非空业务字段")
    void testSqlWithOptimisticLock() throws IllegalAccessException {
        TestEntity entity = new TestEntity();
        entity.setId(1L);
        entity.setVersion(1);
        entity.setName("shrimp");

        String sql = new UpdateByIdSelectiveMapperProvider().updateByIdSelective(entity);

        assertTrue(sql.contains("name = #{name}"), "SET 中应包含非空业务字段");
        assertTrue(sql.contains("version = version + 1"), "SET 中应包含 version 自增");
        assertTrue(sql.contains("deleted = 0"), "WHERE 中应包含逻辑删除条件");
        assertTrue(sql.endsWith("AND version = #{version}"), "SQL 应以乐观锁条件结尾");
    }

    @Test
    @DisplayName("id 与 version 均非空且业务字段为 null 时跳过业务字段")
    void testSqlSkipNullField() throws IllegalAccessException {
        TestEntity entity = new TestEntity();
        entity.setId(1L);
        entity.setVersion(1);

        String sql = new UpdateByIdSelectiveMapperProvider().updateByIdSelective(entity);

        assertFalse(sql.contains("name = #{name}"), "SET 中不应包含 null 业务字段");
        assertTrue(sql.contains("version = version + 1"), "SET 中应包含 version 自增");
        assertTrue(sql.endsWith("AND version = #{version}"), "SQL 应以乐观锁条件结尾");
    }

    @Test
    @DisplayName("updateBy 非空时 SET 中 update_by 至多出现一次")
    void testUpdateByNotDuplicated() throws IllegalAccessException {
        TestEntity entity = new TestEntity();
        entity.setId(1L);
        entity.setVersion(1);
        entity.setName("shrimp");
        entity.setUpdateBy("admin");

        String sql = new UpdateByIdSelectiveMapperProvider().updateByIdSelective(entity);

        int count = countOccurrences(sql, "update_by");
        assertTrue(count <= 1, "update_by 在 SET 中应至多出现一次，实际出现 " + count + " 次: " + sql);
        assertTrue(sql.contains("update_by = #{updateBy}"), "updateBy 非空时应出现在 SET 中");
    }

    private static int countOccurrences(String text, String target) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(target, index)) != -1) {
            count++;
            index += target.length();
        }
        return count;
    }

}
