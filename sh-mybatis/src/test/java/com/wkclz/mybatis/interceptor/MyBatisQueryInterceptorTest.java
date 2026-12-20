package com.wkclz.mybatis.interceptor;

import com.wkclz.core.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.apache.ibatis.binding.MapperMethod;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * MyBatisQueryInterceptor 空字符串过滤测试
 *
 * @author shrimp
 */
@DisplayName("MyBatisQueryInterceptor 空字符串过滤测试")
class MyBatisQueryInterceptorTest {

    private final MyBatisQueryInterceptor interceptor = new MyBatisQueryInterceptor();

    private void processParameter(Object parameter) throws Exception {
        Method method = MyBatisQueryInterceptor.class.getDeclaredMethod("processParameter", Object.class);
        method.setAccessible(true);
        method.invoke(interceptor, parameter);
    }

    @Test
    @DisplayName("ParamMap 多参数：所有空串替换为 null，非空与 null 保持")
    void testParamMapAllEmptyStringsReplaced() throws Exception {
        MapperMethod.ParamMap paramMap = new MapperMethod.ParamMap();
        paramMap.put("emptyA", "");
        paramMap.put("emptyB", "");
        paramMap.put("valueC", "keep");
        paramMap.put("nullD", null);
        paramMap.put("numE", 123);

        processParameter(paramMap);

        assertNull(paramMap.get("emptyA"), "空串应替换为 null");
        assertNull(paramMap.get("emptyB"), "第二个空串也应替换为 null");
        assertEquals("keep", paramMap.get("valueC"), "非空串应保留");
        assertNull(paramMap.get("nullD"), "null 应保持 null");
        assertEquals(123, paramMap.get("numE"), "Number 应保持");
    }

    @Test
    @DisplayName("ParamMap 复杂对象值：内部空串字段被清理")
    void testParamMapNestedObject() throws Exception {
        MapperMethod.ParamMap paramMap = new MapperMethod.ParamMap();
        QueryEntity entity = new QueryEntity();
        entity.setName("");
        entity.setCode("C1");
        paramMap.put("entity", entity);
        paramMap.put("keyword", "");

        processParameter(paramMap);

        assertNull(entity.getName(), "嵌套对象空串字段应被清理");
        assertEquals("C1", entity.getCode(), "嵌套对象非空字段应保留");
        assertNull(paramMap.get("keyword"), "顶层空串应替换为 null");
    }

    @Test
    @DisplayName("ParamMap 嵌套集合值：集合元素对象的空串字段被清理")
    void testParamMapNestedCollection() throws Exception {
        QueryEntity first = new QueryEntity();
        first.setName("");
        QueryEntity second = new QueryEntity();
        second.setName("N2");
        MapperMethod.ParamMap paramMap = new MapperMethod.ParamMap();
        paramMap.put("list", List.of(first, second));

        processParameter(paramMap);

        assertNull(first.getName(), "集合元素空串字段应被清理");
        assertEquals("N2", second.getName(), "集合元素非空字段应保留");
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class QueryEntity extends BaseEntity {

        private String name;

        private String code;

    }

}
