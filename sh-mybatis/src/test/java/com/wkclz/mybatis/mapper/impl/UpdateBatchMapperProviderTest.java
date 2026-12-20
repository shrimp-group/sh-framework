package com.wkclz.mybatis.mapper.impl;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * UpdateBatchMapperProvider 单元测试
 *
 * @author shrimp
 */
@DisplayName("UpdateBatchMapperProvider 更新 SQL 生成测试")
class UpdateBatchMapperProviderTest {

    @Test
    @DisplayName("ids 与 updateBy 均非空时生成 IN 条件且 update_by 至多出现一次")
    void testUpdateByNotDuplicated() throws IllegalAccessException {
        TestEntity entity = new TestEntity();
        entity.setIds(List.of(1L, 2L));
        entity.setName("shrimp");
        entity.setUpdateBy("admin");

        String sql = new UpdateBatchMapperProvider().updateBatch(entity);

        assertTrue(sql.startsWith("UPDATE test_entity SET "), "应生成 UPDATE 语句: " + sql);
        assertTrue(sql.contains("id IN (#{ids[0]}, #{ids[1]})"), "WHERE 中应包含 ids IN 条件: " + sql);
        int count = countOccurrences(sql, "update_by");
        assertTrue(count <= 1, "update_by 在 SET 中应至多出现一次，实际出现 " + count + " 次: " + sql);
        assertTrue(sql.contains("update_by = #{updateBy}"), "updateBy 非空时应出现在 SET 中");
    }

    @Test
    @DisplayName("ids 为 null 时不生成 SQL")
    void testIdsNullReturnsEmpty() throws IllegalAccessException {
        TestEntity entity = new TestEntity();
        entity.setName("shrimp");

        String sql = new UpdateBatchMapperProvider().updateBatch(entity);

        assertTrue(sql.isEmpty(), "ids 为 null 时应返回空 SQL");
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
