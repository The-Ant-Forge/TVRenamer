package org.tvrenamer.view;

import java.util.Arrays;
import java.util.Comparator;

/**
 * Computes the row order for sorting the main results table. The cell values
 * are read once by the caller and sorted here in memory, so a sort costs one
 * native read per row instead of one per comparison (Review R5 #27). Kept
 * free of SWT types so it can be unit-tested without a Display.
 */
final class ResultsTableSortOrder {

    private ResultsTableSortOrder() {
        // static helper only
    }

    /**
     * Stable sort of row indices by their values. Rows with equal values keep
     * their current relative order, in both directions, so repeated sorts of
     * unchanged data never shuffle rows.
     *
     * @param values    each row's sort value, in current row order; null is
     *                  treated as empty
     * @param cmp       how to compare two values
     * @param ascending true for A-Z, false for Z-A
     * @return the current indices of the rows, in their sorted order
     */
    static int[] sortedOrder(
        final String[] values,
        final Comparator<? super String> cmp,
        final boolean ascending
    ) {
        final Integer[] order = new Integer[values.length];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        Comparator<Integer> byValue = (a, b) -> cmp.compare(
            valueAt(values, a), valueAt(values, b));
        // Arrays.sort on objects is a stable merge sort; reversing the
        // comparator (not the result) keeps equal rows in place.
        Arrays.sort(order, ascending ? byValue : byValue.reversed());
        final int[] result = new int[order.length];
        for (int i = 0; i < result.length; i++) {
            result[i] = order[i];
        }
        return result;
    }

    /**
     * @param order a result of {@link #sortedOrder}
     * @return true if the rows are already in that order
     */
    static boolean isUnchanged(final int[] order) {
        for (int i = 0; i < order.length; i++) {
            if (order[i] != i) {
                return false;
            }
        }
        return true;
    }

    private static String valueAt(final String[] values, final int index) {
        final String v = values[index];
        return (v == null) ? "" : v;
    }
}
