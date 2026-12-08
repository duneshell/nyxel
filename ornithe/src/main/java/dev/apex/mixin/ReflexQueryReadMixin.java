package dev.apex.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "io.tythee.GpuTimeCollector", remap = false)
public abstract class ReflexQueryReadMixin {
    @Redirect(
            method = {"checkQuery", "startQueryInsert", "endQueryInsert"},
            remap = false,
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/ARBTimerQuery;glQueryCounter(II)V",
                            remap = false))
    private static void nyxel$counterArb(int id, int target) {
        org.lwjgl.opengl.ARBTimerQuery.glQueryCounter(id, target);
        dev.apex.misc.QueryMirror.counted(id);
    }

    @Redirect(
            method = {"checkQuery", "startQueryInsert", "endQueryInsert"},
            remap = false,
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/GL33;glQueryCounter(II)V",
                            remap = false))
    private static void nyxel$counter33(int id, int target) {
        org.lwjgl.opengl.GL33.glQueryCounter(id, target);
        dev.apex.misc.QueryMirror.counted(id);
    }

    @Redirect(
            method = {"checkQuery", "startQueryInsert", "endQueryInsert"},
            remap = false,
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/ARBTimerQuery;glGetQueryObjecti64(II)J",
                            remap = false))
    private static long nyxel$readArb(int id, int pname) {
        final long v = dev.apex.misc.QueryMirror.read(id, pname);
        return v != Long.MIN_VALUE
                ? v
                : org.lwjgl.opengl.ARBTimerQuery.glGetQueryObjecti64(id, pname);
    }

    @Redirect(
            method = {"checkQuery", "startQueryInsert", "endQueryInsert"},
            remap = false,
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/ARBTimerQuery;glGetQueryObjectui64(II)J",
                            remap = false))
    private static long nyxel$readArbU(int id, int pname) {
        final long v = dev.apex.misc.QueryMirror.read(id, pname);
        return v != Long.MIN_VALUE
                ? v
                : org.lwjgl.opengl.ARBTimerQuery.glGetQueryObjectui64(id, pname);
    }

    @Redirect(
            method = {"checkQuery", "startQueryInsert", "endQueryInsert"},
            remap = false,
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/GL33;glGetQueryObjecti64(II)J",
                            remap = false))
    private static long nyxel$read33(int id, int pname) {
        final long v = dev.apex.misc.QueryMirror.read(id, pname);
        return v != Long.MIN_VALUE ? v : org.lwjgl.opengl.GL33.glGetQueryObjecti64(id, pname);
    }

    @Redirect(
            method = {"checkQuery", "startQueryInsert", "endQueryInsert"},
            remap = false,
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/GL33;glGetQueryObjectui64(II)J",
                            remap = false))
    private static long nyxel$read33U(int id, int pname) {
        final long v = dev.apex.misc.QueryMirror.read(id, pname);
        return v != Long.MIN_VALUE ? v : org.lwjgl.opengl.GL33.glGetQueryObjectui64(id, pname);
    }

    @Redirect(
            method = {"checkQuery", "startQueryInsert", "endQueryInsert"},
            remap = false,
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/GL15;glGetQueryObjecti(II)I",
                            remap = false))
    private static int nyxel$read15(int id, int pname) {
        final long v = dev.apex.misc.QueryMirror.read(id, pname);
        return v != Long.MIN_VALUE ? (int) v : org.lwjgl.opengl.GL15.glGetQueryObjecti(id, pname);
    }

    @Redirect(
            method = {"checkQuery", "startQueryInsert", "endQueryInsert"},
            remap = false,
            require = 0,
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lorg/lwjgl/opengl/GL15;glGetQueryObjectui(II)I",
                            remap = false))
    private static int nyxel$read15U(int id, int pname) {
        final long v = dev.apex.misc.QueryMirror.read(id, pname);
        return v != Long.MIN_VALUE ? (int) v : org.lwjgl.opengl.GL15.glGetQueryObjectui(id, pname);
    }
}
