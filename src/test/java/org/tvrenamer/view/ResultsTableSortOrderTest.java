package org.tvrenamer.view;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Comparator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Row ordering for the main results table sort (Review R5 #27). */
public class ResultsTableSortOrderTest {

    private static final Comparator<String> CMP = String.CASE_INSENSITIVE_ORDER;

    @Test
    @DisplayName("Ascending and descending orders")
    void bothDirections() {
        String[] values = { "b", "c", "a" };
        assertArrayEquals(new int[] { 2, 0, 1 },
            ResultsTableSortOrder.sortedOrder(values, CMP, true));
        assertArrayEquals(new int[] { 1, 0, 2 },
            ResultsTableSortOrder.sortedOrder(values, CMP, false));
    }

    @Test
    @DisplayName("Equal values keep their current order in both directions")
    void stable() {
        String[] values = { "x", "A", "x", "a" };
        assertArrayEquals(new int[] { 1, 3, 0, 2 },
            ResultsTableSortOrder.sortedOrder(values, CMP, true));
        assertArrayEquals(new int[] { 0, 2, 1, 3 },
            ResultsTableSortOrder.sortedOrder(values, CMP, false));
    }

    @Test
    @DisplayName("Already sorted rows are detected, so the rebuild is skipped")
    void unchanged() {
        String[] sorted = { "Harbor Lights", "night ferry", "Opening Night" };
        assertTrue(ResultsTableSortOrder.isUnchanged(
            ResultsTableSortOrder.sortedOrder(sorted, CMP, true)));
        assertFalse(ResultsTableSortOrder.isUnchanged(
            ResultsTableSortOrder.sortedOrder(sorted, CMP, false)));
        assertTrue(ResultsTableSortOrder.isUnchanged(
            ResultsTableSortOrder.sortedOrder(new String[0], CMP, true)));
    }

    @Test
    @DisplayName("Null values sort as empty")
    void nulls() {
        String[] values = { "b", null, "a" };
        assertArrayEquals(new int[] { 1, 2, 0 },
            ResultsTableSortOrder.sortedOrder(values, CMP, true));
    }
}
