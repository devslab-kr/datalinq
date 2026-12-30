/*
 * Copyright 2026 DevsLab Co., Ltd.
 * SPDX-License-Identifier: Apache-2.0
 */
package kr.devslab.datalinq.engine;

import kr.devslab.datalinq.config.AppConfig;
import kr.devslab.datalinq.core.Operation;
import kr.devslab.datalinq.core.OperationType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code options.batch-size} decides how many rows go into one JDBC batch. */
class BatchSizeTest {

    private static final int ROWS = 5;

    @TempDir
    Path dir;

    private final List<Integer> batches = new ArrayList<>();
    private AppConfig config;

    @BeforeEach
    void setUp() throws Exception {
        Files.writeString(dir.resolve("source.sql"), "SELECT id FROM t");
        config = AppConfig.load(dir.resolve("application.yml"));
        config.setOption("batch-size", 2);
    }

    @Test
    void etlFlushesEveryBatchSizeRows() throws Exception {
        assertEquals(ROWS, new EtlRunner().run(context("t")));
        assertEquals(List.of(2, 2, 1), batches);
    }

    @Test
    void handlerInsertBatchFlushesEveryBatchSizeRows() throws Exception {
        MigrationHandler handler = new MigrationHandler() {
            @Override public String name() {
                return "batch";
            }
            @Override public void migrate() throws Exception {
                assertEquals(ROWS, insertBatch("t", Collections.nCopies(ROWS, Map.of("id", 1))));
            }
        };
        handler.init(context("t"));
        handler.migrate();
        assertEquals(List.of(2, 2, 1), batches);
    }

    @Test
    void missingTableErrorNamesTheRealKey() {
        Exception e = assertThrows(IllegalStateException.class, () -> new EtlRunner().run(context("")));
        assertTrue(e.getMessage().contains("'table=<table>'"), e.getMessage());
    }

    private MigrationContext context(String table) {
        Operation op = new Operation(1, "01_T", "T", "", OperationType.ETL, dir,
                List.of(dir.resolve("source.sql")), "", "", table, "", false, "");
        return new MigrationContext(source(), target(), op, false, line -> { }, config);
    }

    private static Connection source() {
        int[] row = {0};
        ResultSetMetaData md = fake(ResultSetMetaData.class,
                (p, m, a) -> m.getName().equals("getColumnCount") ? (Object) 1 : "id");
        ResultSet rs = fake(ResultSet.class, (p, m, a) -> switch (m.getName()) {
            case "getMetaData" -> md;
            case "next" -> ++row[0] <= ROWS;
            case "getObject" -> row[0];
            default -> null;
        });
        Statement st = fake(Statement.class, (p, m, a) -> m.getName().equals("executeQuery") ? rs : null);
        return fake(Connection.class, (p, m, a) -> st);
    }

    private Connection target() {
        int[] pending = {0};
        PreparedStatement ps = fake(PreparedStatement.class, (p, m, a) -> {
            if (m.getName().equals("addBatch")) {
                pending[0]++;
            } else if (m.getName().equals("executeBatch")) {
                batches.add(pending[0]);
                int[] counts = new int[pending[0]];
                pending[0] = 0;
                return counts;
            }
            return null;
        });
        return fake(Connection.class, (p, m, a) -> ps);
    }

    private static <T> T fake(Class<T> type, InvocationHandler h) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, h));
    }
}
