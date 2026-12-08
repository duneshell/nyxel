package dev.apex.state;

public final class StateTable {
    private final Object[] props;
    private final Object[][] values;
    private final int[] stride;
    private final int[] size;
    private final Object[] states;

    private StateTable(
            Object[] props, Object[][] values, int[] stride, int[] size, Object[] states) {
        this.props = props;
        this.values = values;
        this.stride = stride;
        this.size = size;
        this.states = states;
    }

    public static StateTable build(
            Object[] props, Object[][] values, Object[] states, int[][] valueIdx, int[] outIndex) {
        int n = props.length;
        int[] stride = new int[n];
        int[] size = new int[n];
        long total = 1;
        for (int p = 0; p < n; p++) {
            size[p] = values[p].length;
            if (size[p] == 0) {
                return null;
            }
            stride[p] = (int) total;
            total *= size[p];
            if (total > 1_000_000L) {
                return null;
            }
        }
        if (total != states.length) {
            return null;
        }
        Object[] placed = new Object[(int) total];
        for (int s = 0; s < states.length; s++) {
            int idx = 0;
            for (int p = 0; p < n; p++) {
                int vi = valueIdx[s][p];
                if (vi < 0 || vi >= size[p]) {
                    return null;
                }
                idx += vi * stride[p];
            }
            if (placed[idx] != null) {
                return null;
            }
            placed[idx] = states[s];
            outIndex[s] = idx;
        }
        return new StateTable(props, values, stride, size, placed);
    }

    public int propIndex(Object prop) {
        for (int i = 0; i < props.length; i++) {
            if (props[i] == prop) {
                return i;
            }
        }
        for (int i = 0; i < props.length; i++) {
            if (props[i].equals(prop)) {
                return i;
            }
        }
        return -1;
    }

    public int valueIndex(int p, Object v) {
        Object[] a = values[p];
        for (int i = 0; i < a.length; i++) {
            if (a[i] == v) {
                return i;
            }
        }
        for (int i = 0; i < a.length; i++) {
            if (a[i].equals(v)) {
                return i;
            }
        }
        return -1;
    }

    public int currentValueIndex(int idx, int p) {
        return (idx / stride[p]) % size[p];
    }

    public Object with(int idx, int p, int vi) {
        return states[idx + (vi - currentValueIndex(idx, p)) * stride[p]];
    }
}
