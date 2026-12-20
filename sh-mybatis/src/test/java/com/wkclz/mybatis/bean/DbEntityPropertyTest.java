package com.wkclz.mybatis.bean;

import com.wkclz.core.base.BaseEntity;
import com.wkclz.core.exception.SystemException;
import com.wkclz.tool.bean.JavaField;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DbEntityProperty 实体映射测试
 *
 * @author shrimp
 */
@DisplayName("DbEntityProperty 实体映射测试")
class DbEntityPropertyTest {

    @Test
    @DisplayName("多级继承实体：映射类识别为数据库对应实体类，字段包含最子类与中间类字段")
    void testMultiLevelInheritanceUsesDeepestClass() {
        DbEntityProperty property = DbEntityProperty.createInstance(ChildEntity.class);

        assertEquals("middle_entity", property.getTableName(), "表名应取数据库对应实体类（直接继承 BaseEntity 的类）");
        List<String> fieldNames = property.getFields().stream().map(JavaField::getFieldName).toList();
        assertTrue(fieldNames.contains("childField"), "应包含最子类字段 childField: " + fieldNames);
        assertTrue(fieldNames.contains("middleField"), "应包含中间类字段 middleField: " + fieldNames);
        assertTrue(fieldNames.contains("ids"), "应包含 ids 字段: " + fieldNames);
    }

    @Test
    @DisplayName("实体类为 null 时抛出 SystemException")
    void testNullEntityClass() {
        SystemException exception = assertThrows(SystemException.class,
            () -> DbEntityProperty.createInstance(null),
            "entityClass 为 null 时应抛出 SystemException");
        assertEquals("无法进行数据库操作，实体类未找到!", exception.getMessage());
    }

    @Test
    @DisplayName("未继承 BaseEntity 的类 fail-fast 抛出 SystemException")
    void testNonBaseEntityClassFailFast() {
        SystemException exception = assertThrows(SystemException.class,
            () -> DbEntityProperty.createInstance(PlainObject.class),
            "未继承 BaseEntity 的类应 fail-fast 抛出 SystemException");
        assertTrue(exception.getMessage().contains("PlainObject"), "异常消息应包含实体类名");
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class MiddleEntity extends BaseEntity {

        private String middleField;

    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class ChildEntity extends MiddleEntity {

        private String childField;

    }

    public static class PlainObject {

        private String name;

    }

}
