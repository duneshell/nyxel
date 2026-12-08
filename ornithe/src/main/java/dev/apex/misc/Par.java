package dev.apex.misc;

public final class Par {
    private Par() {}

    public static final int MIN = Integer.getInteger("nyxel.parMin", 256);

    private static Fork fork;
    private static boolean checked;

    private static Fork fork() {
        if (!checked) {
            checked = true;
            final int helpers =
                    Integer.getInteger(
                            "nyxel.parHelpers",
                            Math.min(3, Runtime.getRuntime().availableProcessors() - 2));
            if (helpers >= 1) {
                fork = new Fork(helpers, "Nyxel-Par");
            }
        }
        return fork;
    }

    public static void range(int n, int minPerPart, Fork.Part body) {
        final Fork f = n >= 2 * minPerPart ? fork() : null;
        try {
            if (f == null || !f.parallelFor(n, minPerPart, body)) {
                body.run(0, 0, n);
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }
}
