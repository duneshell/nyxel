package dev.apex.state;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import dev.apex.Apex;
import java.util.Collection;
import net.minecraft.block.state.BlockState;
import net.minecraft.block.state.property.Property;

public final class Compact {
    private Compact() {}

    public static int hits;
    private static boolean broken;
    private static boolean reporter;

    private static void startReporter() {
        if (reporter) {
            return;
        }
        reporter = true;
        Thread t =
                new Thread("Apex-CompactReport") {
                    @Override
                    public void run() {
                        try {
                            Thread.sleep(8000L);
                            Thread.sleep(40000L);
                        } catch (InterruptedException ignored) {
                        }
                    }
                };
        t.setDaemon(true);
        t.start();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void apply(Collection<?> propertyList, ImmutableList<?> stateList) {
        if (broken) {
            return;
        }
        startReporter();
        try {
            int n = propertyList.size();
            int count = stateList.size();
            if (n == 0 || count < 2) {
                return;
            }
            Object[] props = propertyList.toArray();
            Object[][] values = new Object[n][];
            for (int p = 0; p < n; p++) {
                values[p] = ((Property) props[p]).values().toArray();
            }
            Object[] states = stateList.toArray();
            int[][] valueIdx = new int[count][n];
            for (int s = 0; s < count; s++) {
                ImmutableMap<Property, Comparable> m = ((BlockState) states[s]).values();
                for (int p = 0; p < n; p++) {
                    Comparable v = m.get((Property) props[p]);
                    int found = -1;
                    Object[] a = values[p];
                    for (int i = 0; i < a.length && found < 0; i++) {
                        if (a[i] == v || a[i].equals(v)) {
                            found = i;
                        }
                    }
                    valueIdx[s][p] = found;
                }
            }
            int[] index = new int[count];
            StateTable table = StateTable.build(props, values, states, valueIdx, index);
            if (table == null) {
                return;
            }
            for (int s = 0; s < count; s++) {
                if (!(states[s] instanceof Holder)) {
                    detach(states, s);
                    broken = true;
                    Apex.LOG.warn("Compact block states: state class not patched, left as vanilla");
                    return;
                }
                ((Holder) states[s]).apex$attach(table, index[s]);
            }
            int p0 = -1;
            for (int p = 0; p < n; p++) {
                if (values[p].length > 1) {
                    p0 = p;
                    break;
                }
            }
            if (p0 < 0) {
                return;
            }
            int before = hits;
            Object cur = states[0];
            int vi = (valueIdx[0][p0] + 1) % values[p0].length;
            Object expect = table.with(index[0], p0, vi);
            Object got = ((BlockState) cur).set((Property) props[p0], (Comparable) values[p0][vi]);
            if (got != expect || hits == before) {
                detach(states, count);
                broken = hits == before;
                if (broken) {
                    Apex.LOG.warn("Compact block states: lookup hook not active, left as vanilla");
                }
                return;
            }
            for (int s = 0; s < count; s++) {
                ((Holder) states[s]).apex$finish();
            }
        } catch (Throwable t) {
            broken = true;
            Apex.LOG.warn("Compact block states disabled: {}", t.toString());
        }
    }

    private static void detach(Object[] states, int upTo) {
        for (int s = 0; s < upTo && s < states.length; s++) {
            if (states[s] instanceof Holder) {
                ((Holder) states[s]).apex$attach(null, -1);
            }
        }
    }

    public interface Holder {
        void apex$attach(StateTable table, int index);

        void apex$finish();
    }
}
