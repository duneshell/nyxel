package dev.apex.misc;

import dev.apex.Apex;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.HashMap;
import java.util.Map;

/**
 * {@code /nyxeljoin}: for 15 s, every 500 ms one log line with the CPU share (of one core) of each
 * thread above 5 % and the ms the JIT compilers worked, to see who uses the CPU in the seconds
 * after joining a world. Driven from the frame hook: no thread of its own, and one boolean test per
 * frame while idle.
 */
public final class JoinProbe {
    private JoinProbe() {}

    private static int left;
    private static long lastT, lastComp;
    private static Map<Long, Long> last;

    public static boolean command(String s) {
        if (!s.equalsIgnoreCase("/nyxeljoin")) {
            return false;
        }
        final ThreadMXBean mx = ManagementFactory.getThreadMXBean();
        if (!mx.isThreadCpuTimeSupported()) {
            Apex.LOG.info("JOIN PROBE: thread cpu time not supported");
        } else {
            last = cpu(mx);
            lastT = System.nanoTime();
            lastComp = ManagementFactory.getCompilationMXBean().getTotalCompilationTime();
            left = 30;
        }
        return true;
    }

    /** Once per presented frame. */
    public static void frame() {
        if (left == 0 || System.nanoTime() - lastT < 500_000_000L) {
            return;
        }
        final ThreadMXBean mx = ManagementFactory.getThreadMXBean();
        final long now = System.nanoTime(),
                c = ManagementFactory.getCompilationMXBean().getTotalCompilationTime();
        final Map<Long, Long> cur = cpu(mx);
        final double dt = now - lastT;
        final StringBuilder sb = new StringBuilder();
        for (final Map.Entry<Long, Long> e : cur.entrySet()) {
            final double share = (e.getValue() - last.getOrDefault(e.getKey(), 0L)) / dt;
            if (share >= 0.05) {
                sb.append(mx.getThreadInfo(e.getKey()).getThreadName())
                        .append(' ')
                        .append(Math.round(share * 100.0))
                        .append("%, ");
            }
        }
        Apex.LOG.info("JOIN PROBE +{} s: {}jit {} ms", (31 - left) * 0.5, sb, c - lastComp);
        lastComp = c;
        last = cur;
        lastT = now;
        left--;
    }

    private static Map<Long, Long> cpu(ThreadMXBean mx) {
        final Map<Long, Long> m = new HashMap<>();
        for (final long id : mx.getAllThreadIds()) {
            final long t = mx.getThreadCpuTime(id);
            if (t >= 0L) {
                m.put(id, t);
            }
        }
        return m;
    }
}
