package dev.apex.gl;

public final class FrameFence {
    private FrameFence() {}

    private static final int ALREADY = 0x911A, SATISFIED = 0x911C;
    private static final int CAP = 256;
    private static final long[] IDS = new long[CAP], SYNCS = new long[CAP];
    private static final long[] SEQS = new long[CAP];

    public interface Signal {
        long pending();

        long done();
    }

    public static volatile Signal signal;
    private static int head, count;
    private static boolean on, polledThisFrame, fencedNow;

    public static boolean fencedNow() {
        return on && fencedNow;
    }

    private static long next = 1L;
    private static long done;
    private static long endLast, endPrev;

    public static boolean on() {
        return on;
    }

    public static long mark() {
        wanted = true;
        return next;
    }

    private static boolean wanted;

    public static boolean passed(long mark) {
        if (mark <= done) {
            return true;
        }
        if (!polledThisFrame && mark <= endLast) {
            polledThisFrame = true;
            poll();
        }
        return mark <= done;
    }

    public static void await(long mark, long timeoutNs) {
        if (mark <= done) {
            return;
        }
        if (mark >= next) {
            emit();
        }
        while (mark > done && count > 0) {
            waitHead(timeoutNs);
        }
        if (mark > done) {
            done = mark;
        }
    }

    public static void awaitPreviousFrame(long timeoutNs) {
        if (endPrev > 0L) {
            await(endPrev, timeoutNs);
        }
    }

    public static void frameEnd() {
        on = true;
        final Signal sig = signal;
        final long sq = sig != null ? sig.pending() : 0L;
        if (sq > 0L) {
            if (count > 0 && IDS[head] <= endLast) {
                poll();
            }
        } else if (count > 0 && !polledThisFrame && (++ticks & 3) == 0) {
            pollOld(endPrev);
        }
        polledThisFrame = false;
        final int before = count;
        if (sq <= 0L && !wanted) {
            fencedNow = false;
            endPrev = endLast;
            return;
        }
        wanted = false;
        if (sq > 0L) {
            emitSoft(sq);
            fencedNow = false;
        } else {
            emit();
            fencedNow = count > before || count == CAP;
        }
        endPrev = endLast;
        endLast = next - 1L;
        if (qN == Q) {
            qHead = (qHead + 1) % Q;
            qN--;
        }
        final int qi = (qHead + qN) % Q;
        QID[qi] = endLast;
        QAT[qi] = System.nanoTime();
        qN++;
    }

    private static final int Q = 128;
    private static final long[] QID = new long[Q], QAT = new long[Q];
    private static int qHead, qN;

    public static void limitQueue(long maxAgeNs, int maxFrames, long timeoutNs) {
        while (qN > 0 && QID[qHead] <= done) {
            qHead = (qHead + 1) % Q;
            qN--;
        }
        if (qN > 0 && passed(QID[qHead])) {
            while (qN > 0 && QID[qHead] <= done) {
                qHead = (qHead + 1) % Q;
                qN--;
            }
        }
        final long now = System.nanoTime();
        while (qN > 0 && (qN > maxFrames || now - QAT[qHead] > maxAgeNs)) {
            await(QID[qHead], timeoutNs);
            qHead = (qHead + 1) % Q;
            qN--;
            while (qN > 0 && QID[qHead] <= done) {
                qHead = (qHead + 1) % Q;
                qN--;
            }
        }
    }

    public static void off() {
        if (!on) {
            return;
        }
        on = false;
        while (count > 0) {
            pop();
        }
        done = next;
        endLast = endPrev = 0L;
        qN = 0;
    }

    private static void emitSoft(long seq) {
        if (count == CAP) {
            waitHead(100_000_000L);
        }
        final int i = (head + count) % CAP;
        IDS[i] = next;
        SYNCS[i] = 0L;
        SEQS[i] = seq;
        count++;
        next++;
    }

    private static void waitHead(long timeoutNs) {
        dev.apex.misc.Hitchless.flushIfPending();
        final long sync = SYNCS[head];
        if (sync != 0L) {
            Sync.await(sync, true, timeoutNs);
        } else {
            final Signal sig = signal;
            final long want = SEQS[head];
            if (sig != null) {
                final long t0 = System.nanoTime(),
                        spin = t0 + 300_000L,
                        until = t0 + Math.min(timeoutNs, 100_000_000L);
                while (sig.done() < want) {
                    final long t = System.nanoTime();
                    if (t >= until) {
                        break;
                    }
                    if (t < spin) {
                        Thread.onSpinWait();
                    } else {
                        java.util.concurrent.locks.LockSupport.parkNanos(20_000L);
                    }
                }
            }
        }
        pop();
    }

    private static void emit() {
        if (count == CAP) {
            waitHead(100_000_000L);
        }
        final long s = Sync.fence();
        if (s == 0L) {
            done = next;
        } else {
            final int i = (head + count) % CAP;
            IDS[i] = next;
            SYNCS[i] = s;
            SEQS[i] = 0L;
            count++;
        }
        next++;
    }

    private static int ticks;

    private static void pollOld(long limit) {
        int k = -1;
        for (int i = 0; i < count && IDS[(head + i) % CAP] <= limit; i++) {
            k = i;
        }
        if (k < 0) {
            return;
        }
        final long s = SYNCS[(head + k) % CAP];
        if (s == 0L) {
            poll();
            return;
        }
        final int r = Sync.await(s, false, 0L);
        if (r != ALREADY && r != SATISFIED) {
            return;
        }
        for (int i = 0; i <= k; i++) {
            pop();
        }
    }

    private static void poll() {
        while (count > 0) {
            if (SYNCS[head] == 0L) {
                final Signal sig = signal;
                if (sig == null || sig.done() >= SEQS[head]) {
                    pop();
                    continue;
                }
                return;
            }
            final int r = Sync.await(SYNCS[head], false, 0L);
            if (r != ALREADY && r != SATISFIED) {
                return;
            }
            pop();
        }
    }

    private static void pop() {
        if (SYNCS[head] != 0L) {
            Sync.delete(SYNCS[head]);
        }
        if (IDS[head] > done) {
            done = IDS[head];
        }
        head = (head + 1) % CAP;
        count--;
    }
}
