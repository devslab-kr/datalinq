/*
 * Copyright 2026 DevsLab Co., Ltd.
 * SPDX-License-Identifier: Apache-2.0
 */
package kr.devslab.datalinq.engine;

import kr.devslab.datalinq.config.AppConfig;
import kr.devslab.datalinq.core.Operation;
import kr.devslab.datalinq.core.OperationType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link MigrationHandler#insert} with the answers of drivers that {@link MigrationEngineDbTest}
 * does not run against. {@code key} stands for the only column of getGeneratedKeys().
 */
class GeneratedKeyTest {

    @TempDir
    Path dir;

    @Test
    void numericKeyIsReturned() throws Exception {
        assertEquals(42, insert(Types.NUMERIC, 42L));
    }

    @Test
    void nullKeyIsMinusOne() throws Exception {
        assertEquals(-1, insert(Types.NUMERIC, null)); // SQL Server: table without IDENTITY
    }

    @Test
    void nonNumericKeyIsMinusOne() throws Exception {
        assertEquals(-1, insert(Types.ROWID, "AAAR3s")); // Oracle: always the ROWID
    }

    private long insert(int sqlType, Object key) throws Exception {
        long[] result = {0};
        MigrationHandler handler = new MigrationHandler() {
            @Override public String name() {
                return "keys";
            }
            @Override public void migrate() throws Exception {
                result[0] = insert("t", Map.of("name", "a"));
            }
        };
        Operation op = new Operation(1, "01_T", "T", "", OperationType.HANDLER, dir,
                List.of(), "", "", "", "keys", false, "");
        handler.init(new MigrationContext(null, target(sqlType, key), op, false, line -> { },
                AppConfig.load(dir.resolve("application.yml"))));
        handler.migrate();
        return result[0];
    }

    private static Connection target(int sqlType, Object key) {
        ResultSetMetaData md = fake(ResultSetMetaData.class, (p, m, a) -> switch (m.getName()) {
            case "getColumnCount" -> 1;
            case "getColumnType" -> sqlType;
            case "isAutoIncrement" -> false;
            default -> "key";
        });
        ResultSet keys = fake(ResultSet.class, (p, m, a) -> switch (m.getName()) {
            case "next" -> true;
            case "getMetaData" -> md;
            case "wasNull" -> key == null;
            case "getLong" -> {
                if (key instanceof String) {
                    throw new SQLException("Invalid column type: getLong not implemented");
                }
                yield key == null ? 0L : key;
            }
            default -> null;
        });
        PreparedStatement ps = fake(PreparedStatement.class, (p, m, a) -> switch (m.getName()) {
            case "getGeneratedKeys" -> keys;
            case "executeUpdate" -> 1;
            default -> null;
        });
        return fake(Connection.class, (p, m, a) -> ps);
    }

    private static <T> T fake(Class<T> type, InvocationHandler h) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, h));
    }
}
