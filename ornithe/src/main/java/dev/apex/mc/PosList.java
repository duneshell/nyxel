package dev.apex.mc;

import java.util.Arrays;

/** Growable (cell index, value) pairs: no cap, unlike the fixed arrays it replaces. Not GL. */
final class PosList<T> {
    private Object[] vals = new Object[64];
    private int[] at = new int[64];
    private int n;

    void add(int cell, T v) {
        if (n == at.length) {
            at = Arrays.copyOf(at, n * 2);
            vals = Arrays.copyOf(vals, n * 2);
        }
        at[n] = cell;
        vals[n++] = v;
    }

    int size() {
        return n;
    }

    int cell(int i) {
        return at[i];
    }

    @SuppressWarnings("unchecked")
    T get(int i) {
        return (T) vals[i];
    }

    void clear() {
        Arrays.fill(vals, 0, n, null);
        n = 0;
    }
}
