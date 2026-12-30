/*
 * Copyright 2026 DevsLab Co., Ltd.
 * SPDX-License-Identifier: Apache-2.0
 */
package kr.devslab.datalinq.engine;

import kr.devslab.datalinq.core.Operation;
import kr.devslab.datalinq.core.OperationType;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the virtual-thread batch runner mechanics without touching a database. */
class BatchRunnerTest {

    private static Operation op(String id) {
        return new Operation(0, id, id, "", OperationType.HANDLER, Path.of("."),
                List.of(), "", "", "", "h", false, "");
    }

    private static List<Operation> ops(int n) {
        List<Operation> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            list.add(op("op" + i));
        }
        return list;
    }

    @Test
    void runsAllAndCollectsResults() {
        List<BatchRunner.Result> results = new BatchRunner(4).runAll(ops(20), o -> 7);
        assertEquals(20, results.size());
        assertTrue(results.stream().allMatch(BatchRunner.Result::ok));
        assertTrue(results.stream().allMatch(r -> r.rows() == 7));
    }

    @Test
    void neverExceedsMaxParallel() {
        int max = 3;
        AtomicInteger current = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();

        new BatchRunner(max).runAll(ops(30), o -> {
            int now = current.incrementAndGet();
            peak.accumulateAndGet(now, Math::max);
            try {
                Thread.sleep(20);
            } finally {
                current.decrementAndGet();
            }
            return 1;
        });

        assertTrue(peak.get() <= max, "peak concurrency " + peak.get() + " exceeded " + max);
        assertTrue(peak.get() >= 2, "expected real concurrency, peak was " + peak.get());
    }

    @Test
    void capturesPerOperationFailureWithoutAbortingBatch() {
        List<BatchRunner.Result> results = new BatchRunner(2).runAll(
                List.of(op("ok"), op("boom")),
                o -> {
                    if (o.id().equals("boom")) {
                        throw new RuntimeException("kaboom");
                    }
                    return 1;
                });
        assertTrue(results.stream().anyMatch(r -> r.ok() && r.rows() == 1));
        BatchRunner.Result failed = results.stream().filter(r -> !r.ok()).findFirst().orElseThrow();
        assertEquals("kaboom", failed.error());
    }

    @Test
    void anErrorIsAFailureOfItsOperationAndStopsTheRun() {
        List<Operation> ops = List.of(step(1, "a", false), step(2, "b", false));
        List<BatchRunner.Result> results = new BatchRunner(2).runInOrder(ops, true, o -> {
            throw new NoClassDefFoundError("missing/Driver");
        });
        assertEquals(1, results.size());
        assertEquals(ops.get(0), results.get(0).operation());
        assertTrue(results.get(0).error().contains("missing/Driver"), results.get(0).error());
    }

    @Test
    void inOrderOnlyOverlapsOperationsWithTheSameNumber() {
        List<Operation> ops = List.of(step(1, "a", false), step(1, "b", false),
                step(1, "reset", true), step(2, "c", false),
                step(Operation.ORDER_OVERFLOW, "20260101000000_x", false),
                step(Operation.ORDER_OVERFLOW, "20260102000000_y", false));
        List<String> events = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch bothInStepOne = new CountDownLatch(2);

        List<BatchRunner.Result> results = new BatchRunner(4).runInOrder(ops, true, o -> {
            events.add("start " + o.id());
            if (o.order() == 1 && !o.destructive()) {
                bothInStepOne.countDown();
                assertTrue(bothInStepOne.await(10, TimeUnit.SECONDS), "a and b should overlap");
            } else {
                Thread.sleep(30);
            }
            events.add("end " + o.id());
            return 1;
        });

        assertEquals(ops, results.stream().map(BatchRunner.Result::operation).toList());
        assertTrue(results.stream().allMatch(BatchRunner.Result::ok));
        assertEquals(List.of("start reset", "end reset", "start c", "end c",
                "start 20260101000000_x", "end 20260101000000_x",
                "start 20260102000000_y", "end 20260102000000_y"), events.subList(4, events.size()));
    }

    private static Operation step(int order, String id, boolean destructive) {
        return new Operation(order, id, id, "", OperationType.HANDLER, Path.of("."),
                List.of(), "", "", "", "h", destructive, "");
    }
}
