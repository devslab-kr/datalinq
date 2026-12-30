/*
 * Copyright 2026 DevsLab Co., Ltd.
 * SPDX-License-Identifier: Apache-2.0
 */
package kr.devslab.datalinq.engine;

import kr.devslab.datalinq.core.Operation;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.BiConsumer;

/**
 * Runs many INDEPENDENT operations concurrently on virtual threads, bounded by a permit
 * count so we never open more target connections than the database can handle. Each
 * operation runs in its own connection + transaction (via {@link MigrationEngine}), so only
 * operations that don't depend on each other should be batched together.
 *
 * <p>Structured without the preview {@code StructuredTaskScope}: the per-task virtual-thread
 * {@link ExecutorService} is used in try-with-resources, so {@link #runAll} returns only
 * after every task has finished. A single failing operation is captured in its
 * {@link Result} - it never aborts the batch.
 *
 * <p>{@link #runAll} ignores folder order. For operations that may build on each other use
 * {@link #runInOrder}, which only overlaps operations that share the same folder number.
 */
public final class BatchRunner {

    /** Per-operation outcome. */
    public record Result(Operation operation, boolean ok, int rows, String error) { }

    /** What to do for one operation (injected so the runner can be tested without a database). */
    @FunctionalInterface
    public interface OperationRunner {
        int run(Operation op) throws Exception;
    }

    private final int maxParallel;

    public BatchRunner(int maxParallel) {
        this.maxParallel = Math.max(1, maxParallel);
    }

    /** Convenience {@link OperationRunner} backed by {@link MigrationEngine}. */
    public static OperationRunner using(MigrationEngine engine, boolean dryRun,
                                        BiConsumer<Operation, String> onLog) {
        return op -> engine.run(op, dryRun, line -> onLog.accept(op, line));
    }

    /** Runs all operations concurrently (bounded by maxParallel); results in submission order. */
    public List<Result> runAll(List<Operation> ops, OperationRunner runner) {
        Semaphore permits = new Semaphore(maxParallel);
        List<Future<Result>> futures = new ArrayList<>();
        try (ExecutorService scope = Executors.newVirtualThreadPerTaskExecutor()) {
            for (Operation op : ops) {
                futures.add(scope.submit(() -> {
                    permits.acquire();
                    try {
                        return new Result(op, true, runner.run(op), null);
                    } catch (Exception e) {
                        return new Result(op, false, 0, String.valueOf(e.getMessage()));
                    } finally {
                        permits.release();
                    }
                }));
            }
        } // executor close() blocks until every task completes (structured join)

        List<Result> results = new ArrayList<>(futures.size());
        for (int i = 0; i < futures.size(); i++) {
            try {
                results.add(futures.get(i).get());
            } catch (Exception e) { // an Error thrown by the operation, e.g. a missing class
                results.add(new Result(ops.get(i), false, 0, String.valueOf(e.getMessage())));
            }
        }
        return results;
    }

    /**
     * Runs already sorted operations step by step in folder order. Operations sharing the same
     * number form one step and run concurrently (bounded by maxParallel); a step starts only after
     * the previous one has finished. A destructive operation is always a step of its own.
     *
     * @param stopOnFailure when true, no further step starts after a step with a failure
     * @return the results of the operations that ran - a prefix of {@code ops}, in the same order
     */
    public List<Result> runInOrder(List<Operation> ops, boolean stopOnFailure, OperationRunner runner) {
        List<Result> results = new ArrayList<>(ops.size());
        int from = 0;
        while (from < ops.size()) {
            int to = from + 1;
            while (to < ops.size() && sameStep(ops.get(from), ops.get(to))) {
                to++;
            }
            List<Result> step = runAll(ops.subList(from, to), runner);
            results.addAll(step);
            if (stopOnFailure && !step.stream().allMatch(Result::ok)) {
                break;
            }
            from = to;
        }
        return results;
    }

    private static boolean sameStep(Operation a, Operation b) {
        return a.order() == b.order()
                && a.order() != Operation.ORDER_OVERFLOW // the real numbers may differ
                && !a.destructive() && !b.destructive();
    }
}
