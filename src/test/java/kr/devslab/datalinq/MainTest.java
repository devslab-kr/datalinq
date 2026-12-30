/*
 * Copyright 2026 DevsLab Co., Ltd.
 * SPDX-License-Identifier: Apache-2.0
 */
package kr.devslab.datalinq;

import kr.devslab.datalinq.core.Operation;
import kr.devslab.datalinq.core.OperationType;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.StringReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The {@code run} command must never execute a destructive operation nobody confirmed. */
class MainTest {

    private final List<Boolean> runs = new ArrayList<>(); // the dry-run flag of every run

    private int run(boolean destructive, String input, String... flags) throws Exception {
        Operation op = new Operation(3, "03_Reset", "Reset", "", OperationType.SCRIPT, Path.of("."),
                List.of(), "", "", "", "", destructive, "");
        List<String> args = new ArrayList<>(List.of("run", "0"));
        args.addAll(List.of(flags));
        return Main.runOne(List.of(op), (o, dry, log) -> { runs.add(dry); return 0; },
                args.toArray(String[]::new),
                input == null ? null : new BufferedReader(new StringReader(input)));
    }

    @Test
    void destructiveExecuteWithoutATerminalIsRefused() throws Exception {
        assertEquals(1, run(true, null, "--execute"));
        assertEquals(List.of(), runs);
    }

    @Test
    void destructiveExecuteRunsOnlyOnAnExplicitYes() throws Exception {
        assertEquals(1, run(true, "", "--execute")); // end of input
        assertEquals(1, run(true, "\n", "--execute"));
        assertEquals(1, run(true, "n\n", "--execute"));
        assertEquals(List.of(), runs);
        assertEquals(0, run(true, "Y\n", "--execute"));
        assertEquals(List.of(false), runs);
    }

    @Test
    void yesFlagConfirmsInAScript() throws Exception {
        assertEquals(0, run(true, null, "--execute", "--yes"));
        assertEquals(List.of(false), runs);
    }

    @Test
    void dryRunAndNonDestructiveRunsDoNotAsk() throws Exception {
        assertEquals(0, run(true, null));
        assertEquals(0, run(true, null, "--yes")); // --yes alone does not turn on execute mode
        assertEquals(0, run(false, null, "--execute"));
        assertEquals(List.of(true, true, false), runs);
    }
}
