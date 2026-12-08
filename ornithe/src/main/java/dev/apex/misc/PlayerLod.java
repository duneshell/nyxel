package dev.apex.misc;

public final class PlayerLod {
    private PlayerLod() {}

    private static int frame = 1;

    public static int frame() {
        return frame;
    }

    public static void frameStart() {
        frame++;
        SkinAsync.drain();
        LoadGovernor.frame();
        NpcPose.purge(frame);
        StillCache.frame(frame);
    }
}
