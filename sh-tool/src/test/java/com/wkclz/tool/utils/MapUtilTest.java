package com.wkclz.tool.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Map 与对象互转测试
 *
 * @author shrimp
 */
@DisplayName("MapUtil 测试")
class MapUtilTest {

    @Test
    @DisplayName("map2Obj 将 Map 条目正确拷贝到对象属性")
    void map2ObjCopiesProperties() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", "shrimp");
        map.put("age", 18);

        TestUser user = MapUtil.map2Obj(map, TestUser.class);
        assertNotNull(user);
        assertEquals("shrimp", user.getName());
        assertEquals(18, user.getAge());
    }

    @Test
    @DisplayName("map2ObjList 批量转换")
    void map2ObjListConverts() {
        HashMap<String, Object> m1 = new HashMap<>();
        m1.put("name", "u1");
        m1.put("age", 20);
        HashMap<String, Object> m2 = new HashMap<>();
        m2.put("name", "u2");
        m2.put("age", 22);

        List<TestUser> users = MapUtil.map2ObjList(List.of(m1, m2), TestUser.class);
        assertEquals(2, users.size());
        assertEquals("u1", users.get(0).getName());
        assertEquals("u2", users.get(1).getName());
    }

    @Test
    @DisplayName("obj2Map 对象字段转 Map 后可回转对象")
    void obj2MapRoundTrip() {
        TestUser user = new TestUser();
        user.setName("shrimp");
        user.setAge(18);

        LinkedHashMap<String, Object> map = MapUtil.obj2Map(user);
        assertEquals("shrimp", map.get("name"));
        assertEquals(18, map.get("age"));

        TestUser restored = MapUtil.map2Obj(map, TestUser.class);
        assertEquals("shrimp", restored.getName());
        assertEquals(18, restored.getAge());
    }

    /** 测试实体 */
    public static class TestUser {
        private String name;
        private int age;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public int getAge() {
            return age;
        }

        public void setAge(int age) {
            this.age = age;
        }
    }

}
