package dev.apex.terrain;

import java.util.Arrays;

final class Extents {
    private int[] start = new int[64], len = new int[64];
    private int n;
    private int total;

    Extents(int pages) {
        total = pages;
        start[0] = 0;
        len[0] = pages;
        n = 1;
    }

    int free() {
        int f = 0;
        for (int i = 0; i < n; i++) {
            f += len[i];
        }
        return f;
    }

    int runs() {
        return n;
    }

    int largest() {
        int m = 0;
        for (int i = 0; i < n; i++) {
            m = Math.max(m, len[i]);
        }
        return m;
    }

    int alloc(int pages) {
        for (int i = 0; i < n; i++) {
            if (len[i] >= pages) {
                final int s = start[i];
                if (len[i] == pages) {
                    System.arraycopy(start, i + 1, start, i, n - i - 1);
                    System.arraycopy(len, i + 1, len, i, n - i - 1);
                    n--;
                } else {
                    start[i] += pages;
                    len[i] -= pages;
                }
                return s;
            }
        }
        return -1;
    }

    void release(int s, int pages) {
        int i = 0;
        while (i < n && start[i] < s) {
            i++;
        }
        final boolean joinPrev = i > 0 && start[i - 1] + len[i - 1] == s;
        final boolean joinNext = i < n && s + pages == start[i];
        if (joinPrev && joinNext) {
            len[i - 1] += pages + len[i];
            System.arraycopy(start, i + 1, start, i, n - i - 1);
            System.arraycopy(len, i + 1, len, i, n - i - 1);
            n--;
        } else if (joinPrev) {
            len[i - 1] += pages;
        } else if (joinNext) {
            start[i] = s;
            len[i] += pages;
        } else {
            if (n == start.length) {
                start = Arrays.copyOf(start, n * 2);
                len = Arrays.copyOf(len, n * 2);
            }
            System.arraycopy(start, i, start, i + 1, n - i);
            System.arraycopy(len, i, len, i + 1, n - i);
            start[i] = s;
            len[i] = pages;
            n++;
        }
    }

    void grow(int newTotal) {
        release(total, newTotal - total);
        total = newTotal;
    }
}
