/*
 * Copyright 2026 DevsLab Co., Ltd.
 * SPDX-License-Identifier: Apache-2.0
 */
package kr.devslab.datalinq.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OperationScannerTest {

    @Test
    void timestampPrefixesAreScannedAndSortedByNumber(@TempDir Path root) throws Exception {
        for (String folder : List.of("99999999999999999999999_Last", "20261230123045_Orders",
                "202612301200_Customers", "Unnumbered", "02_Second", "1_First")) {
            Files.createDirectory(root.resolve(folder));
        }
        List<Operation> ops = new OperationScanner(root).scan();

        assertEquals(List.of("First", "Second", "Unnumbered", "Customers", "Orders", "Last"),
                ops.stream().map(Operation::displayName).toList());
        assertEquals(List.of(1, 2, 9999, Operation.ORDER_OVERFLOW, Operation.ORDER_OVERFLOW,
                Operation.ORDER_OVERFLOW), ops.stream().map(Operation::order).toList());
    }
}
