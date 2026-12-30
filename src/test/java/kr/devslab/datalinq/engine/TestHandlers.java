/*
 * Copyright 2026 DevsLab Co., Ltd.
 * SPDX-License-Identifier: Apache-2.0
 */
package kr.devslab.datalinq.engine;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

/** Handlers registered for {@link MigrationEngineDbTest} through the test service file. */
public final class TestHandlers {

    private TestHandlers() { }

    /** Two runs meet inside migrate(), then each records the operation it believes it runs. */
    public static class Overlapping extends MigrationHandler {
        static final CyclicBarrier BOTH_RUNNING = new CyclicBarrier(2);

        @Override public String name() {
            return "test-overlapping";
        }

        @Override public void migrate() throws Exception {
            BOTH_RUNNING.await(30, TimeUnit.SECONDS);
            insert("handler_runs", values("op", ctx.operation().id()));
            BOTH_RUNNING.await(30, TimeUnit.SECONDS);
        }
    }

    /** Copies orders whose generated key is not the table's first column. */
    public static class KeyNotFirst extends MigrationHandler {
        @Override public String name() {
            return "test-key-not-first";
        }

        @Override public void migrate() throws Exception {
            long id = insert("orders", values("customer_id", 7, "order_no", "A-1"));
            insert("order_items", values("product", "pen", "order_id", id));
            ctx.log("no key: " + insert("order_items", values("product", "ink", "order_id", id)));
        }
    }

    /** Uses both reading helpers in a row loop and logs how many connections served them. */
    public static class RowLoop extends MigrationHandler {
        @Override public String name() {
            return "test-row-loop";
        }

        @Override public void migrate() throws Exception {
            Set<Object> connections = new HashSet<>();
            for (int i = 0; i < 5; i++) {
                connections.add(queryFrom("src", "SELECT pg_backend_pid() AS pid").get(0).get("pid"));
                connections.add(lookup("src", "SELECT 'pid', pg_backend_pid()").get("pid"));
            }
            ctx.log("connections: " + connections.size());
        }
    }
}
