package dev.apex.misc;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.GlStateManager;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import net.minecraft.client.gui.screen.inventory.menu.SurvivalInventoryScreen;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entities;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.world.Difficulty;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.gen.WorldGeneratorType;

public final class EntityWarm {
    private EntityWarm() {}

    private static final int[] IDS = {
        -1, -2, 54, 51, 50, 52, 59, 57, 58, 55, 62, 61, 66, 65, 60, 67, 68, 56, 99, 97, 120, 90, 91,
        92, 93, 94, 95, 96, 98, 100, 101
    };
    private static final long BUDGET_NS = 500_000L;

    private static boolean done;
    private static int frames, next, failures, round;
    private static World world;
    private static final ArrayList<LivingEntity> MADE = new ArrayList<>();

    private static final class WarmPlayer extends RemoteClientPlayerEntity {
        WarmPlayer(World w, UUID id) {
            super(w, new GameProfile(id, "Nyxel"));
        }

        public net.minecraft.client.network.PlayerInfo getInfo() {
            return null;
        }

        public boolean isSpectator() {
            return false;
        }
    }

    public static void draw() {
        if (done) {
            return;
        }
        final Minecraft mc = Minecraft.getInstance();
        if (mc.world != null) {
            finish("the player joined");
            return;
        }
        if (mc.screen == null || ++frames < 150) {
            if (frames > 20) {
                dev.apex.terrain.Gpu.prelinkStep();
                StateWarm.frame();
            }
            return;
        }
        try {
            if (world == null) {
                final WorldSettings ws =
                        new WorldSettings(
                                0L,
                                WorldSettings.GameMode.ADVENTURE,
                                false,
                                false,
                                WorldGeneratorType.DEFAULT);
                world = new ClientWorld(null, ws, 0, Difficulty.NORMAL, mc.profiler);
                MeshWarm.start(world);
            }
        } catch (Throwable t) {
            finish("no private world (" + t + ")");
            return;
        }
        if (next < IDS.length) {
            if (frames % 6 != 0) {
                return;
            }
            final int id = IDS[next++];
            final LivingEntity e;
            try {
                e = make(id);
            } catch (Throwable t) {
                return;
            }
            if (e != null && render(e)) {
                MADE.add(e);
            }
            return;
        }
        if (MADE.isEmpty() || (frames & 1) != 0) {
            if (MADE.isEmpty()) {
                finish("nothing could be drawn");
            }
            return;
        }
        final long start = System.nanoTime();
        int k = 0;
        do {
            final LivingEntity e = MADE.get(round++ % MADE.size());
            if (!render(e)) {
                MADE.remove(e);
                if (MADE.isEmpty()) {
                    return;
                }
            }
            k++;
        } while (System.nanoTime() - start < BUDGET_NS && k < 64);
        if (round > MADE.size() * 400) {
            finish("every kind drawn 400 times");
        }
    }

    private static LivingEntity make(int id) {
        final LivingEntity e;
        if (id < 0) {
            e = new WarmPlayer(world, new UUID(0L, id == -1 ? 0L : 1L));
        } else {
            final Entity x = Entities.create(id, world);
            if (!(x instanceof LivingEntity)) {
                return null;
            }
            e = (LivingEntity) x;
        }
        e.refreshPositionAndAngles(0.5, 64.0, 0.5, 0.0F, 0.0F);
        if (id < 0 || id == 54 || id == 51 || id == 57) {
            e.setEquipmentStack(0, new ItemStack(id == 51 ? Items.BOW : Items.IRON_SWORD));
            if (id != 51) {
                e.setEquipmentStack(1, new ItemStack(Items.DIAMOND_BOOTS));
                e.setEquipmentStack(2, new ItemStack(Items.DIAMOND_LEGGINGS));
                e.setEquipmentStack(3, new ItemStack(Items.DIAMOND_CHESTPLATE));
                e.setEquipmentStack(4, new ItemStack(Items.DIAMOND_HELMET));
            }
        }
        return e;
    }

    private static boolean render(LivingEntity e) {
        final boolean dt = org.lwjgl.opengl.GL11.glIsEnabled(2929),
                fg = org.lwjgl.opengl.GL11.glIsEnabled(2912),
                bl = org.lwjgl.opengl.GL11.glIsEnabled(3042),
                al = org.lwjgl.opengl.GL11.glIsEnabled(3008),
                li = org.lwjgl.opengl.GL11.glIsEnabled(2896),
                cm = org.lwjgl.opengl.GL11.glIsEnabled(2903),
                cu = org.lwjgl.opengl.GL11.glIsEnabled(2884),
                rn = org.lwjgl.opengl.GL11.glIsEnabled(32826);
        try {
            return draw(e);
        } finally {
            if (dt) GlStateManager.enableDepthTest();
            else GlStateManager.disableDepthTest();
            if (fg) GlStateManager.enableFog();
            else GlStateManager.disableFog();
            if (bl) GlStateManager.enableBlend();
            else GlStateManager.disableBlend();
            if (al) GlStateManager.enableAlphaTest();
            else GlStateManager.disableAlphaTest();
            if (li) GlStateManager.enableLighting();
            else GlStateManager.disableLighting();
            if (cm) GlStateManager.enableColorMaterial();
            else GlStateManager.disableColorMaterial();
            if (cu) GlStateManager.enableCull();
            else GlStateManager.disableCull();
            if (rn) GlStateManager.enableRescaleNormal();
            else GlStateManager.disableRescaleNormal();
        }
    }

    private static boolean draw(LivingEntity e) {
        final int depth = MatrixMirror.net;
        Legion.warmPasses = true;
        org.lwjgl.opengl.GL11.glEnable(3089);
        org.lwjgl.opengl.GL11.glScissor(0, 0, 0, 0);
        boolean ok = true;
        try {
            SurvivalInventoryScreen.renderEntity(60, 120, 30, 0.0F, 0.0F, e);
        } catch (Throwable t) {
            ok = false;
            Tableau.abortCapture();
            for (int i = MatrixMirror.net; i > depth; i--) {
                GlStateManager.popMatrix();
            }
            try {
                com.mojang.blaze3d.platform.Lighting.turnOff();
                GlStateManager.disableRescaleNormal();
                GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            } catch (Throwable ignored) {
            }
            Throwable root = t;
            for (int hop = 0;
                    root.getCause() != null && root.getCause() != root && hop < 8;
                    hop++) {
                root = root.getCause();
            }
            if (!(root instanceof NullPointerException) && ++failures >= 3) {
                finish("three renderers failed, the last with " + t);
            }
        } finally {
            org.lwjgl.opengl.GL11.glDisable(3089);
        }
        return ok;
    }

    private static void finish(String why) {
        if (done) {
            return;
        }
        done = true;
        Legion.warmPasses = false;
        MADE.clear();
        world = null;
    }
}
