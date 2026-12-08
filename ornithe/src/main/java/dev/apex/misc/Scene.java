package dev.apex.misc;

import dev.apex.Apex;
import java.util.ArrayDeque;
import java.util.Random;
import net.minecraft.client.Minecraft;

/**
 * {@code /nyxelscene crowd [n] | particles | clear}: builds the same test scene every time (fixed
 * seed) by sending {@code /summon} and {@code /particle} commands a few per frame; needs cheats.
 * Nothing is queued while idle: one emptiness test per frame.
 */
public final class Scene {
    private Scene() {}

    private static final String[] MOBS = {
        "Villager",
        "Sheep",
        "Cow",
        "Pig",
        "Chicken",
        "Creeper",
        "Spider",
        "Enderman",
        "Wolf",
        "Rabbit",
        "Zombie",
        "Skeleton",
        "ArmorStand",
        "Squid",
        "Bat",
        "LavaSlime"
    };
    private static final ArrayDeque<String> queue = new ArrayDeque<>();
    private static boolean particles;
    private static int tick;

    public static boolean command(String line) {
        final String[] a = line.trim().split("\\s+");
        if (!a[0].equalsIgnoreCase("/nyxelscene")) {
            return false;
        }
        final String what = a.length > 1 ? a[1].toLowerCase() : "";
        if (what.equals("crowd")) {
            final Random rnd = new Random(313);
            int n = 500;
            try {
                n = a.length > 2 ? Math.min(Integer.parseInt(a[2]), 3000) : n;
            } catch (NumberFormatException e) {
                Apex.LOG.info("scene: crowd needs a number");
            }
            for (int i = 0; i < n; i++) {
                final double ang = rnd.nextDouble() * Math.PI * 2.0,
                        r = 3.0 + rnd.nextDouble() * 37.0;
                queue.add(
                        String.format(
                                "/summon %s ~%d ~1 ~%d {NoAI:1}",
                                MOBS[rnd.nextInt(MOBS.length)],
                                (int) (Math.cos(ang) * r),
                                (int) (Math.sin(ang) * r)));
            }
        } else if (what.equals("particles")) {
            particles = !particles;
        } else if (what.equals("clear")) {
            particles = false;
            queue.clear();
            queue.add("/kill @e[type=!Player,r=100]");
        } else {
            Apex.LOG.info("scene: /nyxelscene crowd [n] | particles | clear (needs cheats)");
        }
        return true;
    }

    /** Once per presented frame. */
    public static void frame() {
        if (queue.isEmpty() && !particles) {
            return;
        }
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        for (int i = 0; i < 8 && !queue.isEmpty(); i++) {
            mc.player.sendChat(queue.poll());
        }
        if (particles && (tick++ & 7) == 0) {
            mc.player.sendChat("/particle largesmoke ~ ~1 ~ 8 2 8 0.01 300");
        }
    }
}
