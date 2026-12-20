package com.wkclz.mybatis.mapper;

import com.wkclz.mybatis.mapper.impl.TestEntity;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * insertBatch 主键回填 H2 集成测试
 *
 * @author shrimp
 */
@DisplayName("insertBatch 主键回填 H2 集成测试")
class InsertBatchKeyBackfillTest {

    private static SqlSessionFactory sqlSessionFactory;

    @BeforeAll
    static void setUp() throws Exception {
        UnpooledDataSource dataSource = new UnpooledDataSource("org.h2.Driver",
            "jdbc:h2:mem:insert_batch_test;DB_CLOSE_DELAY=-1;MODE=MySQL", "sa", "");
        Environment environment = new Environment("insert_batch_test", new JdbcTransactionFactory(), dataSource);
        Configuration configuration = new Configuration(environment);
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(TestMapper.class);
        sqlSessionFactory = new SqlSessionFactoryBuilder().build(configuration);

        try (SqlSession session = sqlSessionFactory.openSession(true);
             Connection connection = session.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE test_entity ("
                + "id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "name VARCHAR(255), "
                + "sort INT, "
                + "create_by VARCHAR(64), "
                + "update_by VARCHAR(64), "
                + "remark VARCHAR(255), "
                + "create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP, "
                + "update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP, "
                + "version INT NOT NULL DEFAULT 0, "
                + "deleted BIGINT NOT NULL DEFAULT 0)");
        }
    }

    @Test
    @DisplayName("insertBatch 两个实体后自增主键回填到每个实体")
    void testInsertBatchBackfillsIds() {
        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            TestMapper mapper = session.getMapper(TestMapper.class);

            TestEntity first = new TestEntity();
            first.setName("a");
            first.setSort(1);
            TestEntity second = new TestEntity();
            second.setName("b");
            second.setSort(2);

            int rows = mapper.insertBatch(List.of(first, second));

            assertEquals(2, rows, "应插入 2 行");
            assertNotNull(first.getId(), "第一个实体的 id 应被回填");
            assertNotNull(second.getId(), "第二个实体的 id 应被回填");
            assertNotEquals(first.getId(), second.getId(), "两个实体的回填 id 应互不相同");
        }
    }

    @Test
    @DisplayName("insert 单条后自增主键回填（对照基线）")
    void testInsertBackfillsId() {
        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            TestMapper mapper = session.getMapper(TestMapper.class);

            TestEntity entity = new TestEntity();
            entity.setName("single");

            int rows = mapper.insert(entity);

            assertEquals(1, rows, "应插入 1 行");
            assertNotNull(entity.getId(), "insert 单条的 id 应被回填");
        }
    }

}
