package dev.apex.mc;

import java.util.ArrayList;
import java.util.Arrays;

/** Growable (cell index, value) pairs: no cap, unlike the fixed arrays it replaces. Not GL. */
final class PosList<T> {
    private final ArrayList<T> vals = new ArrayList<>();
    private int[] at = new int[64];

    void add(int cell, T v) {
        if (vals.size() == at.length) {
            at = Arrays.copyOf(at, at.length * 2);
        }
        at[vals.size()] = cell;
        vals.add(v);
    }

    int size() {
        return vals.size();
    }

    int cell(int i) {
        return at[i];
    }

    T get(int i) {
        return vals.get(i);
    }

    void clear() {
        vals.clear();
    }
}
